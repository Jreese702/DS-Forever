"""THE CORPSE IS NEVER LEFT WITHOUT ITS ACCEPT (WowCompanionInteract/Dialogs.lua d36; the user, 2026-12-02 on test 1554: "I just got back
to my body and the pop up to accept a res is missing"), off-device: Dialogs.lua alone under the stub game of test_quest_start.py, with the
client's pop-up pool modelled after Blizzard_StaticPopup (staticpopup.lua: a free frame of StaticPopup1..4, Show / Hide; the gamepad
handler's alpha, staticpopupgamepad.lua: 1 focused, 0.5 unfocused, 1 on close, UpdateVisiblePopups on open and close) and the real
definitions (gamedialogdefs.lua: DEATH = Release Spirit / Death Recap, unfocused, its OnButton1 RepopMe; RECOVER_CORPSE = Accept only,
unfocused, StartDelay = GetCorpseRecoveryDelay, OnAccept = RetrieveCorpse).

    python tools/test_res_popup.py

The report's sequence, exactly: DEATH in StaticPopup1 (mirrored, dimmed while the app signs), released with the controller's A (the
dialogs' capture: a binding click on WowCompanionDlgA, aimed at the game's Release Spirit), the ghost's corpse run, then:
  A. the game's RECOVER_CORPSE in the SAME frame: mirrored at once (the dialogs take the controller: it is unfocused), dimmed only while
     the app signs; with no sign it is back on the top screen after GRACE (never invisible with nobody showing it); ours never added;
  B. CORPSE_IN_RANGE and NO game pop-up (that evening's case): after D.CORPSE.wait the document carries our RECOVER_CORPSE with Accept;
     A is a binding click of our own button; the Trade cell is our Accept (disarmed as the trade's secure click); either calls the game's
     RetrieveCorpse once; grey while GetCorpseRecoveryDelay() > 0 (pressing does nothing); the game's own pop-up showing later wins (ours
     leaves, the Trade cell is the trade's again); out of range / unghost: ours leaves;
  C. the corpse probe: one "cap" per range entry with the event, the game's show / hide calls for RECOVER_CORPSE, the pop-ups shown.
A static check: no add-on file calls StaticPopup_Show itself. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

import lupa

from test_quest_start import STUB, SRC, ROOT

GAME = r'''
-- timers that keep their time (the stub's run at the next FLUSH whatever their delay)
C_Timer.After = function(t, fn) GAME.timers[#GAME.timers + 1] = { at = GAME.t + (t or 0), fn = fn } end
function FLUSH()
    for _ = 1, 6 do
        local q, keep = GAME.timers, {}
        GAME.timers = {}
        for _, e in ipairs(q) do if e.at <= GAME.t + 1e-9 then e.fn() else keep[#keep + 1] = e end end
        for _, e in ipairs(GAME.timers) do keep[#keep + 1] = e end
        GAME.timers = keep
    end
end
local MT = getmetatable(UIParent).__index
MT.SetAlpha = function(self, a) self.alpha = a end
MT.GetAlpha = function(self) return self.alpha or 1 end
MT.IsVisible = function(self) return self.shown ~= false end
MT.SetScript = function(self, k, fn) self.scripts[k] = fn end
-- the secure post-hook: the game's function first, then ours
function hooksecurefunc(a, b, c)
    local tbl, name, fn = _G, a, b
    if type(a) == "table" then tbl, name, fn = a, b, c end
    local orig = tbl[name]
    tbl[name] = function(...) local r = { orig(...) }; fn(...); return table.unpack(r) end
end
RECOVER_CORPSE, RECOVER_CORPSE_TIMER, ACCEPT, SECONDS, MINUTES = "Resurrect now?", "You must wait %d %s to resurrect.", "Accept", "seconds", "minutes"
GAME.dead, GAME.ghost, GAME.delay, GAME.retrieved, GAME.repop = false, false, 0, 0, 0
function UnitIsDeadOrGhost() return GAME.dead or GAME.ghost end
function UnitIsGhost() return GAME.ghost end
function GetCorpseRecoveryDelay() return GAME.delay end
function RetrieveCorpse() GAME.retrieved = GAME.retrieved + 1 end
function RepopMe() GAME.repop = GAME.repop + 1 end
DEFS = { DEATH = { b = { "Release Spirit", nil, nil, "Death Recap" }, accept = function() RepopMe() end },
         RECOVER_CORPSE = { b = { "Accept" }, accept = function() RetrieveCorpse() end } }
POP = {}
GamepadPopupHandler = { visible = {} }
local function upd(d) if d.shown then d.alpha = d.gamepadFocused and 1 or 0.5 else d.alpha = 1 end end
function GamepadPopupHandler:UpdateVisiblePopups() for _, p in ipairs(self.visible) do upd(p) end end
for i = 1, 4 do
    local f = CreateFrame("Frame", "StaticPopup" .. i); f.shown = false; f.alpha = 1
    f.Text = { GetText = function() return f.shown and (f.which == "DEATH" and "You have died." or RECOVER_CORPSE) or nil end }
    f.btns, f.gamepadIcons = {}, {}
    for k = 1, 4 do
        local b = CreateFrame("Button", "StaticPopup" .. i .. "Button" .. k); b.shown = false; b.dlg = f; b.k = k
        b.IsEnabled = function() return not (k == 1 and f.which == "RECOVER_CORPSE" and GAME.delay > 0) end
        f.btns[k] = b
    end
    f.GetButton = function(self, k) return self.btns[k] end
    POP[i] = f
end
local function close(f)
    if not f.shown then return end
    f.shown = false
    for k = 1, 4 do f.btns[k].shown = false end
    for n, p in ipairs(GamepadPopupHandler.visible) do if p == f then upd(p); table.remove(GamepadPopupHandler.visible, n); break end end
    GamepadPopupHandler:UpdateVisiblePopups()            -- OnPopupClosed
end
function StaticPopup_Show(which)
    local f
    for i = 1, 4 do if not POP[i].shown then f = POP[i]; break end end
    if not f then return nil end
    f.which, f.gamepadFocused = which, false           -- both are skipGamepadAutoFocus
    for k = 1, 4 do local l = DEFS[which].b[k]; f.btns[k].shown = l ~= nil; f.btns[k].GetText = function() return l end end
    f.shown = true
    table.insert(GamepadPopupHandler.visible, f)
    GamepadPopupHandler:UpdateVisiblePopups()            -- OnPopupOpened
    return f
end
function StaticPopup_Hide(which) for i = 1, 4 do if POP[i].shown and POP[i].which == which then close(POP[i]) end end end
function StaticPopup_Visible(which) for i = 1, 4 do if POP[i].shown and POP[i].which == which then return "StaticPopup" .. i, POP[i] end end end
-- the game's own button pressed (StaticPopup_OnClick: OnAccept, then hide)
function GAMECLICK(b) if b and b.dlg and b.shown and b:IsEnabled() then DEFS[b.dlg.which].accept(); close(b.dlg) end end
-- a secure "click" button of ours (type click -> its clickbutton is clicked), then FLUSH
function SECURE(name) local b = _G[name]; if b and b.attr.type == "click" then GAMECLICK(b.attr.clickbutton) end; FLUSH() end
-- the dialogs' capture: A = a binding click of spec.a (a secure one clicks its clickbutton; a plain one runs its OnClick)
function PRESSA()
    local n = CAP.spec and CAP.spec.a
    if not n then return false end
    local b = _G[n]
    if b.template == "SecureActionButtonTemplate" then
        if b.attr.type == "click" then GAMECLICK(b.attr.clickbutton) end
    elseif b.scripts.OnClick then b.scripts.OnClick(b, "LeftButton", true) end
    FLUSH()
    return true
end
-- a finger on a cell of the idlg row: its secure action (a click on its clickbutton while type = click), then the row's onClick
function CELL(col)
    local b = ROW.cells[col]
    if b.attr.type == "click" then GAMECLICK(b.attr.clickbutton) end
    ROW.onClick(col); FLUSH()
end
function LAST(typ) for i = #SENT, 1, -1 do if SENT[i].type == typ then return SENT[i] end end end
function DOC() return LAST("dialogs") end
function FIND(doc, which, ours)
    for _, d in ipairs(doc and doc.list or {}) do if d.which == which and (ours == nil or (d.ours == true) == ours) then return d end end
end
function TICK(s) local e = GAME.t + s - 1e-9; while GAME.t < e do GAME.t = GAME.t + 0.25; FLUSH() end end
-- the heartbeat's forced document (WC.snapshot hook) is not in this stub: a look stands in for it
function LOOK() WowCompanion.dialogs.look(); FLUSH() end
'''

TEST = r'''
local out = {}
local function chk(n, c) out[#out + 1] = (c and "PASS " or "FAIL ") .. n end
FIRE("PLAYER_LOGIN"); FIRE("PLAYER_ENTERING_WORLD", true, false)
_G.TradeFrameTradeButton = CreateFrame("Button", "TradeFrameTradeButton")
FIRE("PLAYER_LOGIN")                                   -- tradeAim: the Trade cell aimed at the game's Trade button
local TRADE = 31                                       -- POOL * CELLS + 7
chk("the Trade cell is the trade's secure click", ROW.cells[TRADE].attr.type == "click" and ROW.cells[TRADE].attr.clickbutton == TradeFrameTradeButton)

-- ======== the report's sequence: DEATH in StaticPopup1, the app shows it, released with the controller's A
GAME.dead = true; FIRE("PLAYER_DEAD")
StaticPopup_Show("DEATH"); FLUSH()
WowCompanion.dialogs.alive(); FLUSH()
local d = FIND(DOC(), "DEATH")
chk("DEATH: mirrored and dimmed while the app shows it", d ~= nil and d.hid == true and POP[1].alpha == 0)
chk("DEATH: the dialogs hold the controller (unfocused), A aimed at Release Spirit",
    CAP.holder == "dialogs" and CAP.spec.a == "WowCompanionDlgA" and _G.WowCompanionDlgA.attr.clickbutton == POP[1].btns[1])
TICK(2); WowCompanion.dialogs.alive(); FLUSH()
PRESSA()
GAME.dead, GAME.ghost = false, true; FIRE("PLAYER_ALIVE")
chk("released: RepopMe ran once, DEATH gone from the document, StaticPopup1 back at alpha 1",
    GAME.repop == 1 and FIND(DOC(), "DEATH") == nil and POP[1].shown == false and POP[1].alpha == 1)
chk("released: the controller let go", CAP.holder == nil)
TICK(90)                                               -- the corpse run (the app's last sign is long past LIFE)

-- ======== A. the game shows RECOVER_CORPSE in the same frame
StaticPopup_Show("RECOVER_CORPSE"); FIRE("CORPSE_IN_RANGE")      -- the game's frame hears the event first (its show), then ours
local r = FIND(DOC(), "RECOVER_CORPSE", false)
chk("A. the game's RECOVER_CORPSE (StaticPopup1, where DEATH was) is in the document at once", r ~= nil and r.i == 1)
chk("A. the dialogs take the controller for it (unfocused), A aimed at the game's Accept",
    CAP.holder == "dialogs" and CAP.spec.a == "WowCompanionDlgA" and _G.WowCompanionDlgA.attr.clickbutton == POP[1].btns[1])
chk("A. dimmed only for its first GRACE (the app's word awaited)", r and r.hid == true and POP[1].alpha == 0)
TICK(2)
chk("A. NO word from the app: back on the top screen after GRACE, not dimmed", POP[1].alpha > 0 and not (FIND(DOC(), "RECOVER_CORPSE", false) or {}).hid)
chk("A. the game's own pop-up shows: ours never added", FIND(DOC(), "RECOVER_CORPSE", true) == nil and ROW.cells[TRADE].attr.type == "click")
WowCompanion.dialogs.alive(); FLUSH()
chk("A. with the app's word: dimmed again (the bottom screen shows it)", POP[1].alpha == 0)
TICK(10)
chk("A. the app's word stops: back on top within LIFE", POP[1].alpha > 0)
WowCompanion.dialogs.alive(); FLUSH()
PRESSA()
chk("A. A accepts it: the game's RetrieveCorpse once, the pop-up gone", GAME.retrieved == 1 and POP[1].shown == false and POP[1].alpha == 1)
GAME.ghost = false; FIRE("PLAYER_UNGHOST")
chk("A. alive: the document is empty, the controller let go", #DOC().list == 0 and CAP.holder == nil)

-- ======== B. dead again; the game shows NO pop-up when the corpse comes in range (that evening)
GAME.retrieved = 0
GAME.dead = true; FIRE("PLAYER_DEAD"); StaticPopup_Show("DEATH"); FLUSH(); WowCompanion.dialogs.alive(); FLUSH()
PRESSA(); GAME.dead, GAME.ghost = false, true; FIRE("PLAYER_ALIVE"); TICK(60)
GAME.delay = 5
FIRE("CORPSE_IN_RANGE")
chk("B. before D.CORPSE.wait: nothing of ours yet (the game's own may still come)", FIND(DOC(), "RECOVER_CORPSE") == nil)
TICK(1.25)
local o = FIND(DOC(), "RECOVER_CORPSE", true)
chk("B. no game pop-up: OUR RECOVER_CORPSE is in the document", o ~= nil and o.i == 7 and o.top == nil)
chk("B. the game's words, its timer while the delay runs; Accept grey, the delay sent",
    o and o.text == "You must wait 5 seconds to resurrect." and o.delay == 5 and #o.buttons == 1 and o.buttons[1].label == "Accept" and o.buttons[1].on == false)
chk("B. its cell is the Trade cell, disarmed as the trade's secure click", o and o.cells and o.cells.b1 == TRADE and ROW.cells[TRADE].attr.type == nil)
chk("B. the dialogs take the controller: A = a binding click of OUR button, no B",
    CAP.holder == "dialogs" and CAP.spec.a == "WowCompanionCorpseA" and CAP.spec.back == nil and _G.WowCompanionCorpseA.template == nil)
PRESSA(); CELL(TRADE)
chk("B. while the delay runs, A and the finger do nothing", GAME.retrieved == 0)
GAME.delay = 0; TICK(0.5)
o = FIND(DOC(), "RECOVER_CORPSE", true)
chk("B. the delay over: Resurrect now?, Accept on", o and o.text == "Resurrect now?" and o.delay == nil and o.buttons[1].on == true)
PRESSA()
chk("B. A: the game's RetrieveCorpse, once", GAME.retrieved == 1)
PRESSA()
chk("B. a second A within a second: nothing more", GAME.retrieved == 1)
TICK(1.5); CELL(TRADE)
chk("B. the finger on the Trade cell: RetrieveCorpse (the trade's own click disarmed: no Trade pressed)", GAME.retrieved == 2)
local acks = 0
for _, s in ipairs(SENT) do if s.type == "dialogack" and s.which == "RECOVER_CORPSE" and s.i == 7 then acks = acks + 1 end end
chk("B. each Accept answered (dialogack, via a / cell)", acks == 2)
-- the game's own pop-up comes after all: it wins
StaticPopup_Show("RECOVER_CORPSE"); FLUSH()
chk("B. the game's pop-up shows: ours leaves in that look, the game's is listed",
    FIND(DOC(), "RECOVER_CORPSE", true) == nil and FIND(DOC(), "RECOVER_CORPSE", false) ~= nil)
chk("B. the Trade cell is the trade's secure click again", ROW.cells[TRADE].attr.type == "click" and ROW.cells[TRADE].attr.clickbutton == TradeFrameTradeButton)
chk("B. A is aimed at the game's Accept again", CAP.spec and CAP.spec.a == "WowCompanionDlgA")
StaticPopup_Hide("RECOVER_CORPSE"); FLUSH(); TICK(0.5)
chk("B. the game hides its own (its Accept, before the unghost): no flash of ours", FIND(DOC(), "RECOVER_CORPSE") == nil)
TICK(0.75)
chk("B. still in range and still a ghost D.CORPSE.wait later: ours is back", FIND(DOC(), "RECOVER_CORPSE", true) ~= nil)
FIRE("CORPSE_OUT_OF_RANGE"); TICK(0.5)
chk("B. out of range: ours leaves, the Trade cell is the trade's again", FIND(DOC(), "RECOVER_CORPSE") == nil and ROW.cells[TRADE].attr.type == "click")
FIRE("CORPSE_IN_RANGE"); TICK(1.25)
chk("B. in range again: ours again", FIND(DOC(), "RECOVER_CORPSE", true) ~= nil)
GAME.ghost = false; FIRE("PLAYER_UNGHOST"); TICK(0.5)
chk("B. unghosted: ours leaves, the controller let go", FIND(DOC(), "RECOVER_CORPSE") == nil and CAP.holder == nil and ROW.cells[TRADE].attr.type == "click")
-- the companion not in charge of the dialogs: nothing of ours (the app draws no dialogs then)
GAME.ghost = true; WowCompanion.dialogs.setMode(false); FIRE("CORPSE_IN_RANGE"); TICK(1.5)
chk("B. D.mode off: nothing of ours", FIND(DOC(), "RECOVER_CORPSE") == nil)
TICK(1); WowCompanion.dialogs.setMode(true); FIRE("CORPSE_OUT_OF_RANGE"); GAME.ghost = false; FIRE("PLAYER_UNGHOST")

-- ======== C. the corpse probe
local probes = {}
for _, s in ipairs(SENT) do if s.type == "cap" and s.probe == "corpse" then probes[#probes + 1] = s.corpse end end
chk("C. one probe per range entry (A, B x2, mode off)", #probes == 4)
local p1 = probes[1]
chk("C. A's probe: the event, the game showed it once, the game's pop-up listed (its which only)",
    p1 and p1.ev == 1 and p1.shows == 1 and p1.game == true and p1.pops[1] and p1.pops[1].which == "RECOVER_CORPSE" and p1.ours == false)
local p2 = probes[2]
chk("C. B's probe: no show by the game, none shown, ours offered", p2 and p2.shows == 0 and p2.game == false and #p2.pops == 0 and p2.ours == true)

-- ======== D. d37 (the user, 2026-12-09: "the reserect prompt is defaulting with the - to use controller thing and I hate it I want it to try
-- to be a first"): a room holds the controller (a ghost reading the map), a player's res offer comes. A capture of v20 or later: an
-- ordinary take behind a room is QUEUED (the box would show the game's "focus the UI" key); an OVERLAY take is granted at once (the room
-- suspended). The res offer takes as an overlay; a party invite still queues; the death / res pop-up comes first among the unfocused.
DEFS.RESURRECT = { b = { "Accept", "Decline" }, accept = function() GAME.rez = (GAME.rez or 0) + 1 end }
DEFS.PARTY_INVITE = { b = { "Accept", "Decline" }, accept = function() GAME.joined = true end }
local CAPV, take0 = WowCompanion.capture.version, WowCompanion.capture.take
WowCompanion.capture.version = 24
WowCompanion.capture.take = function(id, spec)
    if CAP.holder and CAP.holder ~= id and not spec.overlay then CAP.queued = id; return true, "queued" end
    if spec.overlay and CAP.holder and CAP.holder ~= id then CAP.under = CAP.holder end
    CAP.takes = CAP.takes + 1; CAP.spec = spec; CAP.holder = id; return true, nil
end
local rel0 = WowCompanion.capture.release
WowCompanion.capture.release = function(id) if CAP.holder == id then CAP.holder = CAP.under; CAP.spec = nil; CAP.under = nil end end
CAP.holder, CAP.spec, CAP.under, CAP.queued = "map", nil, nil, nil
GAME.dead, GAME.ghost = false, true
StaticPopup_Show("PARTY_INVITE"); FLUSH()
local pi = FIND(DOC(), "PARTY_INVITE")
chk("D. a party invite behind the room: queued as before (its box: not focused, the game's focus key)", CAP.holder == "map"
    and CAP.queued == "dialogs" and pi and pi.focus ~= true)
StaticPopup_Hide("PARTY_INVITE"); FLUSH(); CAP.queued = nil
WowCompanion.dialogs.setMode(false); FLUSH(); WowCompanion.dialogs.setMode(true); FLUSH()
StaticPopup_Show("PARTY_INVITE"); StaticPopup_Show("RESURRECT"); FLUSH()
local rz = FIND(DOC(), "RESURRECT")
chk("D. the res offer: taken over the room at once (an overlay), the room kept under it", CAP.holder == "dialogs" and CAP.under == "map"
    and CAP.spec and CAP.spec.overlay == true)
chk("D. ... before the party invite listed first: A aimed at the res offer's Accept (its first button)", rz and
    _G.WowCompanionDlgA.attr.clickbutton == POP[rz.i].btns[1] and CAP.spec.a == "WowCompanionDlgA" and CAP.spec.back == "WowCompanionDlgB")
chk("D. its box: focused, A on Accept, B on Decline, no focus key", rz and rz.focus == true and rz.fkey == nil
    and rz.buttons[1].key == "PAD1" and rz.buttons[2].key == "PAD2")
chk("D. nothing pressed by itself", (GAME.rez or 0) == 0 and GAME.joined ~= true)
PRESSA()
chk("D. one A: the res offer's Accept once, the pop-up gone", GAME.rez == 1 and FIND(DOC(), "RESURRECT") == nil)
local pi2 = FIND(DOC(), "PARTY_INVITE")
chk("D. the party invite left: the dialogs hold on for it (no overlay), A aimed at ITS Accept, the room still under", pi2
    and CAP.holder == "dialogs" and CAP.spec.overlay == nil and _G.WowCompanionDlgA.attr.clickbutton == POP[pi2.i].btns[1] and CAP.under == "map")
StaticPopup_Hide("PARTY_INVITE"); FLUSH()
chk("D. all gone: the room resumes", CAP.holder == "map")
-- in a fight nothing changes (no binding may change there): the box keeps the game's focus key
CAP.holder = nil
GAME.combat = true
StaticPopup_Show("RESURRECT"); FLUSH()
rz = FIND(DOC(), "RESURRECT")
chk("D. in a fight: no take (as before)", CAP.holder == nil and rz and rz.focus ~= true)
StaticPopup_Hide("RESURRECT"); GAME.combat = false; FLUSH()
WowCompanion.capture.version, WowCompanion.capture.take, WowCompanion.capture.release = CAPV, take0, rel0

-- the invariant over all of it: no pop-up frame of the game left at alpha 0 while hidden, none dimmed without the app's word
local bad = false
for i = 1, 4 do if (not POP[i].shown) and POP[i].alpha == 0 then bad = true end end
chk("no game pop-up frame left at alpha 0", not bad)
return table.concat(out, "\n")
'''


def run(test):
    L = lupa.LuaRuntime()
    L.execute(STUB)
    L.execute(GAME)
    L.execute(open(SRC, encoding='utf-8').read())
    return str(L.execute(test))


def static_checks():
    out = []
    addons = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'companion', 'addons')
    bad = []
    for dp, _, fs in os.walk(addons):
        for fn in fs:
            if not fn.endswith('.lua'):
                continue
            for n, line in enumerate(open(os.path.join(dp, fn), encoding='utf-8', errors='replace'), 1):
                code = line.split('--', 1)[0]
                if re.search(r'(?<![\w.:"])StaticPopup_Show\s*\(', code):
                    bad.append('%s:%d' % (fn, n))
    out.append(('PASS ' if not bad else 'FAIL ') + 'no add-on code shows a game pop-up itself (StaticPopup_Show)' + (' (%s)' % ', '.join(bad) if bad else ''))
    src = open(SRC, encoding='utf-8').read()
    ok = 'local DV = "d37"' in src and 'I just got back to my body and the pop up to accept a res is missing' in src         and 'I want it to try to be a first' in src
    out.append(('PASS ' if ok else 'FAIL ') + 'Dialogs d37 (d36 kept), its notes quote the user')
    return "\n".join(out)


def main():
    res = run(TEST) + "\n" + static_checks()
    print(res)
    fails = res.count("FAIL ")
    print("failed: %d" % fails)
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())

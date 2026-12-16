"""THE ROLLS HOLD, review of Dialogs d40 and d41 (Dialogs d42, Interact i198 / capture v26), off-device under test_loot_rolls.py's stub game
(the same harness as test_roll_cursor_hold.py). The user's picks (2026-12-16): loot rolls must never fire by accident; "Keep A/B/X while
rolls wait": while any roll is open out of a fight, DS Forever keeps A, B and X; A reopens the big window, B does nothing.

    python -B tools/test_roll_hold_review.py

The checks:
  1. A ROOM COMES FIRST: a room's take (Bags from the app) while the rolls hold - on the pill and on the big window - is granted at once
     (capture v25 spec.yield: the rolls hold is told lost("taken")); the rolls hold queues behind the room, the room's sink has all eight
     keys (A / B / X never reach the game's roll frame, which stays dimmed), and the rolls hold is back when the room lets go;
     a room that LEAVES B to the game (Character's pass = { "PAD2" }): the game's roll frame is back on the top screen meanwhile;
     a yielding take never displaces another waiter (a second room queued behind the first stays queued).
  2. A ROLL'S BIND CONFIRM, focused or not, is never a pop-up target: the rolls hold keeps A / B (no binding of A to the game's Okay), no
     ConfirmLootRoll from a press of ours.
  3. THE GAME'S ROLL FRAME after the lease: dimmed while the rolls hold; the app silent past the lease: the hold let go AND the frame back
     (alpha 1) in the same document; the app's next sign: held and dimmed again.
  4. A STREAM (Desktop route): the app's ONE `stay` for the drawn set holds the lease for that set with no periodic tap; a new set of
     rolls starts its own lease (held at once), and without a `stay` for it lets go after the lease; a real mouse move (WC.pad.humanAt)
     ends the stay's hold (back to the timed lease: let go at once when the app's last sign is older); a later `stay` holds again.
  5. A POP-UP THAT IS NOT THE TARGET (no buttons; or the game has focused it) never drops the rolls hold (X stays ours); a pop-up that
     IS the target holds A / B on its own buttons and keeps X from the game while rolls are open; gone: the rolls hold again.
  6. HOME'S BAR CURSOR (i198): the rolls hold queues behind the bar and never pushes it aside, poll after poll (no flap).
  7. d42: doc.rpad.held (and who = "rolls") only while the rolls hold IS the capture's holder: a room pushing it aside, the pause wheel's
     overlay over it and a fight's start each send a document at once that says not held; back, held again.
  1l-1o (d42 / capture v26): while a roll is open out of a fight no room's pass leaves A / B / X to the game: Character's B is a click on
     its own close, its "game asks" A / B and Professions' early B the room's sink; the roll frame stays dimmed; the rolls gone, the pass
     is the room's again.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_roll_cursor_hold as hold  # noqa: E402  (the stub game, Chat + Interact + Dialogs)

TEST = r'''
local out = {}
local function chk(n, c) out[#out + 1] = (c and "PASS " or "FAIL ") .. n end
local ACT = __ACT
WowCompanion.dialogs.setMode(true)
BINDS = {}
function SetOverrideBindingClick(owner, prio, key, button, mouse) BINDS[key] = tostring(button) .. ":" .. tostring(mouse); return true end
function SetOverrideBinding(owner, prio, key, cmd) BINDS[key] = cmd and tostring(cmd) or nil; return true end
function ClearOverrideBindings(owner) BINDS = {}; return true end
local function holder() local st = WowCompanion.capture.state(); return st and st.holder end
local function ours(k) local b = BINDS[k]; return b ~= nil and tostring(b):find("WowCompanionInteractPad", 1, true) ~= nil end
local function keys()
    local o = {}
    for _, k in ipairs({ "PAD1", "PAD2", "PAD3", "PAD4", "PADDLEFT", "PADDRIGHT", "PADDUP", "PADDDOWN" }) do if ours(k) then o[#o + 1] = k end end
    return table.concat(o, ",")
end
local function LOOK() WowCompanion.dialogs.rollsHide(true); FLUSH(); return DOC() end
local gf = CreateFrame("Frame", "GamepadGroupLootRollFrame")
gf.shown, gf.alpha = true, 1
WowCompanion.dialogs.rollsHide(true)

-- 1. A ROOM COMES FIRST
START({ id = 11, name = "Ironwood Staff", q = 2 })
local d = FRESH()
ACT.rollpad("off"); FLUSH(); d = FRESH()
chk("1a. the rolls hold on the pill (holder " .. tostring(holder()) .. ", keys " .. keys() .. ", frame alpha " .. tostring(gf.alpha) .. ")",
    holder() == "dialogs" and d.rpad.held == true and keys() == "PAD1,PAD2,PAD3" and gf.alpha == 0)
local roomPress = {}
local okR, why = WowCompanion.capture.take("bags", { press = function(k) roomPress[#roomPress + 1] = k end })
chk("1b. Bags opened from the app while rolls wait minimised: granted at once (ok " .. tostring(okR) .. ", why " .. tostring(why)
    .. ", holder " .. tostring(holder()) .. ")", okR == true and why == nil and holder() == "bags")
chk("1c. the room has all eight keys (" .. keys() .. ")", keys() == "PAD1,PAD2,PAD3,PAD4,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN")
GAME.t = GAME.t + 1; ACT.rollpad("off"); FLUSH(); d = FRESH()
chk("1d. a document later: the room still holds, the rolls hold queued behind it (holder " .. tostring(holder()) .. ", held "
    .. tostring(d.rpad.held) .. ")", holder() == "bags" and d.rpad.held == false)
chk("1e. the room's sink keeps A / B / X from the game's roll frame: it stays dimmed (alpha " .. tostring(gf.alpha) .. ")", gf.alpha == 0)
local c0 = #GAME.calls
pcall(function() WowCompanion.capture.press("PAD1") end)
pcall(function() WowCompanion.capture.press("PAD3") end)
chk("1f. A / X in the room roll nothing", #GAME.calls == c0)
WowCompanion.capture.release("bags")
GAME.t = GAME.t + 1; d = FRESH()
chk("1g. the room let go: the rolls hold is back (holder " .. tostring(holder()) .. ", keys " .. keys() .. ")",
    holder() == "dialogs" and d.rpad.held == true and keys() == "PAD1,PAD2,PAD3")
-- the big window too
ACT.rollpad("on"); FLUSH(); d = FRESH()
chk("1h. the big window held (keys " .. keys() .. ")", keys() == "PAD1,PAD2,PAD3,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN")
okR, why = WowCompanion.capture.take("bags", { press = function() end })
d = FRESH()
chk("1i. Bags over the big window: granted at once (" .. tostring(holder()) .. ")", okR == true and why == nil and holder() == "bags")
-- a yielding waiter never displaces another
local lostWhy
local okV, whyV = WowCompanion.capture.take("vendor", { press = function() end, lost = function(w) lostWhy = w end })
d = FRESH(); GAME.t = GAME.t + 0.5; d = FRESH()
chk("1j. a second room queued behind the first stays queued (its take " .. tostring(whyV) .. ", lost " .. tostring(lostWhy) .. ")",
    okV == true and whyV == "queued" and lostWhy == nil)
WowCompanion.capture.release("vendor")
WowCompanion.capture.release("bags")
d = FRESH()
chk("1k. both rooms gone: the rolls hold again (" .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true)
-- d42 / capture v26: a room that leaves B to the game (Character's window: pass = { "PAD2" }, leave = its close button) keeps no key of
-- A / B / X from us while a roll is open: B is a click on the room's own close (B still closes Character, in the game's own code), A / X
-- the room's sink; the game's roll frame stays dimmed
local cw = CreateFrame("Frame", "CharacterFrame"); cw.shown = true
local cb = CreateFrame("Button", "CharacterFrameCloseButton", cw); cb.shown = true
local okC = WowCompanion.capture.take("character", { press = function() end, pass = { "PAD2" }, leave = "CharacterFrameCloseButton", window = true })
GAME.t = GAME.t + 0.5; d = FRESH()
local stC = WowCompanion.capture.state()
chk("1l. Character (passes B) while a roll is open: B is a click on its own close, not the game's (B " .. tostring(BINDS.PAD2) .. ")",
    okC == true and holder() == "character" and BINDS.PAD2 == "CharacterFrameCloseButton:LeftButton")
chk("1l. A / X the room's sink, nothing left to the game (state().pass " .. tostring(stC and stC.pass) .. ", keys " .. keys() .. ")",
    ours("PAD1") and ours("PAD3") and stC.pass == nil)
chk("1l. the roll frame stays dimmed under it (alpha " .. tostring(gf.alpha) .. ")", gf.alpha == 0)
-- Character's "game asks" (its own question over the room: A / B passed to the game)
WowCompanion.capture.pass("character", { "PAD1", "PAD2" })
d = FRESH()
chk("1l. Character's game asks (A / B passed) while a roll is open: A and B the room's sink, X too (A " .. tostring(BINDS.PAD1) .. ", B "
    .. tostring(BINDS.PAD2) .. ")", ours("PAD1") and ours("PAD2") and ours("PAD3") and gf.alpha == 0)
WowCompanion.capture.pass("character", { "PAD2" })
WowCompanion.capture.release("character")
cw.shown = false
d = FRESH()
chk("1m. that room gone: held and dimmed again (" .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")",
    holder() == "dialogs" and gf.alpha == 0)
-- Professions before its close button loads: B passed, no leave - the room's sink while a roll is open
WowCompanion.capture.take("professions", { press = function() end, pass = { "PAD2" } })
GAME.t = GAME.t + 0.5; d = FRESH()
chk("1n. Professions (B passed, no close button yet) while a roll is open: B the room's sink (" .. tostring(BINDS.PAD2) .. "), dimmed",
    holder() == "professions" and ours("PAD2") and ours("PAD1") and ours("PAD3") and gf.alpha == 0)
DROP(11); LOOK()
chk("1o. the rolls gone: the room's pass is what it asked for, B the game's again (B " .. tostring(BINDS.PAD2) .. ")",
    holder() == "professions" and BINDS.PAD2 == nil and ours("PAD1"))
WowCompanion.capture.release("professions"); LOOK()

-- 2. A ROLL'S BIND CONFIRM, focused or not
GAME.t = GAME.t + 10
GAME.bopAsks = true
for _, focus in ipairs({ true, false }) do
    START({ id = 21, name = "Epic Sword", q = 4, bop = true })
    d = FRESH()
    POPUPS[1].gamepadFocused = focus
    ACT.roll(21, "need"); FLUSH(); GAME.t = GAME.t + 0.1; d = FRESH()
    local conf
    for _, x in ipairs(d.list or {}) do if x.which == "CONFIRM_LOOT_ROLL" then conf = x end end
    chk("2. focus " .. tostring(focus) .. ": the confirm rides its roll, the rolls hold keeps A / B (held " .. tostring(d.rpad and d.rpad.held)
        .. ", A " .. tostring(BINDS.PAD1) .. ", B " .. tostring(BINDS.PAD2) .. ")",
        conf ~= nil and d.rpad and d.rpad.held == true and ours("PAD1") and ours("PAD2") and ours("PAD3"))
    local n0 = #GAME.confirms
    pcall(function() WowCompanion.capture.press("PAD1") end)
    chk("2. focus " .. tostring(focus) .. ": A rolls / confirms nothing by itself", #GAME.confirms == n0)
    HIDECONFIRM(); DROP(21); GAME.t = GAME.t + 1; LOOK()
end
POPUPS[1].gamepadFocused = true

-- 3. THE GAME'S ROLL FRAME AFTER THE LEASE
GAME.t = GAME.t + 10
START({ id = 31, name = "Cloak", q = 2 })
d = FRESH()
chk("3a. held, the frame dimmed (alpha " .. tostring(gf.alpha) .. ")", holder() == "dialogs" and gf.alpha == 0)
GAME.t = GAME.t + 4; d = LOOK()
chk("3b. the app silent past the lease: let go AND the frame back at once (holder " .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")",
    holder() == nil and gf.alpha == 1 and d.rpad.held == false)
ACT.rollpad("on"); FLUSH(); d = LOOK()
chk("3c. the app's next sign: held and dimmed again (" .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")",
    holder() == "dialogs" and gf.alpha == 0)
DROP(31); LOOK()

-- 4. A STREAM: the one `stay` per drawn set holds the lease for that set
GAME.t = GAME.t + 10
WowCompanion.pad.humanAt = GAME.t - 100
START({ id = 41, name = "Boots", q = 2 })
WowCompanion.dialogs.stay(); FLUSH()
GAME.t = GAME.t + 10; d = LOOK()
chk("4a. 10 s after the stream's one `stay`, no other tap: still held, dimmed (" .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")",
    holder() == "dialogs" and d.rpad.held == true and gf.alpha == 0)
START({ id = 42, name = "Belt", q = 2 })
d = LOOK()
chk("4b. a new roll joins: a new set, its own lease - held at once", holder() == "dialogs" and d.rpad.held == true)
GAME.t = GAME.t + 4; d = LOOK()
chk("4c. no `stay` for the new set within the lease: let go, the frame back (" .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")",
    holder() == nil and gf.alpha == 1)
WowCompanion.dialogs.stay(); FLUSH()
GAME.t = GAME.t + 10; d = LOOK()
chk("4d. the app's `stay` for the new set: held again and kept with no tap (" .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true)
WowCompanion.pad.humanAt = GAME.t
GAME.t = GAME.t + 0.5; d = LOOK()
chk("4e. a real mouse moves (the PC's own player): the stay's hold ends, the app's last sign 10 s old - let go at once, the frame back ("
    .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")", holder() == nil and gf.alpha == 1)
WowCompanion.dialogs.stay(); FLUSH()
GAME.t = GAME.t + 2; d = LOOK()
chk("4f. a later `stay` (a real mouse moved BEFORE it): held again", holder() == "dialogs")
DROP(41); DROP(42); LOOK()

-- 5. A POP-UP THAT IS NOT THE TARGET never drops the hold
GAME.t = GAME.t + 10
START({ id = 51, name = "Ring", q = 2 })
d = FRESH()
local f = POPUPS[2]
f.shown, f.which, f.words, f.gamepadFocused = true, "SOME_TIMER", "Something happens in 10 s.", false
d = FRESH()
chk("5a. an unfocused pop-up without buttons: the rolls hold stays, X ours (held " .. tostring(d.rpad.held) .. ", keys " .. keys() .. ")",
    d.rpad.held == true and holder() == "dialogs" and ours("PAD3"))
f.which, f.words, f.gamepadFocused = "PARTY_INVITE", "X invites you to a group.", true
f.btns[1].shown, f.btns[1].text = true, "Accept"
f.btns[2].shown, f.btns[2].text = true, "Decline"
d = FRESH()
chk("5b. a pop-up the game has focused: the rolls hold stays, X ours (held " .. tostring(d.rpad.held) .. ")", d.rpad.held == true and ours("PAD3"))
f.gamepadFocused = false
d = FRESH()
chk("5c. the same pop-up unfocused (the target): its A / B, X still kept from the game's roll frame, the frame dimmed (A "
    .. tostring(BINDS.PAD1) .. ", X " .. tostring(BINDS.PAD3) .. ", alpha " .. tostring(gf.alpha) .. ")",
    d.rpad.held == false and tostring(BINDS.PAD1):find("WowCompanionDlgA", 1, true) ~= nil and ours("PAD3") and gf.alpha == 0)
f.shown = false; f.btns[1].shown = false; f.btns[2].shown = false
GAME.t = GAME.t + 1; d = FRESH()
chk("5d. the pop-up gone: the rolls hold again (" .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true)
DROP(51); LOOK()
chk("5e. the last roll gone: nobody holds, the frame back", holder() == nil and gf.alpha == 1)
f.shown, f.which, f.words = true, "PARTY_INVITE", "X invites you to a group."
f.btns[1].shown, f.btns[2].shown = true, true
d = FRESH()
chk("5f. no rolls: a pop-up's X is the game's again (" .. tostring(BINDS.PAD3) .. ")", not ours("PAD3"))
f.shown = false; f.btns[1].shown = false; f.btns[2].shown = false; FRESH()

-- 6. HOME'S BAR CURSOR (i198): the rolls hold queues behind the bar, it never pushes the bar aside (no flap at every poll)
GAME.t = GAME.t + 10
START({ id = 61, name = "Gloves", q = 2 })
d = FRESH()
chk("6a. held (" .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true)
local barLost = 0
local okB = WowCompanion.capture.take("pad:bar", { press = function() end, lost = function() barLost = barLost + 1 end })
d = FRESH()
chk("6b. the bar opened over the rolls hold: the bar holds (" .. tostring(holder()) .. ")", okB == true and holder() == "pad:bar")
for _ = 1, 4 do GAME.t = GAME.t + 0.3; d = FRESH() end
chk("6c. four Dialogs polls later: the bar still holds, never told lost (holder " .. tostring(holder()) .. ", lost " .. barLost
    .. ", held " .. tostring(d.rpad.held) .. ")", holder() == "pad:bar" and barLost == 0 and d.rpad.held == false and d.rpad.who == nil)
WowCompanion.capture.release("pad:bar")
d = FRESH()
chk("6d. the bar picked / closed: the rolls hold is back (" .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true)

-- 7. `held` ONLY WHILE THE ROLLS HOLD IS THE HOLDER (d42), and a document at once when it is not
-- a room pushes it aside
local n0 = #SENT
WowCompanion.capture.take("bags", { press = function() end })
FLUSH(); d = DOC()
chk("7a. a room pushed the rolls hold aside: a dialogs document at once says not held (held " .. tostring(d.rpad.held) .. ", who "
    .. tostring(d.rpad.who) .. ")", #SENT > n0 and d.rpad.held == false and d.rpad.who == nil and holder() == "bags")
WowCompanion.capture.release("bags")
d = FRESH()
chk("7b. the room gone: held, who = rolls", holder() == "dialogs" and d.rpad.held == true and d.rpad.who == "rolls")
-- the pause wheel over it (an overlay: the rolls hold suspended, told nothing)
local okW = WowCompanion.capture.take("radial", { press = function() end, overlay = true })
FLUSH(); d = DOC()
local stW = WowCompanion.capture.state()
chk("7c. the pause wheel over the rolls hold: not held for the app (holder " .. tostring(stW.holder) .. ", under " .. tostring(stW.under)
    .. ", held " .. tostring(d.rpad.held) .. ", who " .. tostring(d.rpad.who) .. ")",
    okW == true and stW.holder == "radial" and stW.under == "dialogs" and d.rpad.held == false and d.rpad.who == nil)
WowCompanion.capture.release("radial")
FLUSH(); d = DOC()
chk("7d. the wheel closed: the rolls hold resumes, held again at once (" .. tostring(holder()) .. ", held " .. tostring(d.rpad.held) .. ")",
    holder() == "dialogs" and d.rpad.held == true and d.rpad.who == "rolls")
-- a fight's start
n0 = #SENT
GAME.combat = true; FIRE("PLAYER_REGEN_DISABLED")
d = DOC()
chk("7e. a fight's start: the rolls hold let go and a document at once says not held (holder " .. tostring(holder()) .. ", held "
    .. tostring(d.rpad and d.rpad.held) .. ")", #SENT > n0 and holder() ~= "dialogs" and (d.rpad == nil or d.rpad.held == false))
GAME.combat = false; FIRE("PLAYER_REGEN_ENABLED")
d = FRESH()
chk("7f. the fight over: held again", holder() == "dialogs" and d.rpad.held == true and d.rpad.who == "rolls")
DROP(61); LOOK()
chk("7g. the last roll gone: nobody holds", holder() == nil)
return table.concat(out, "\n")
'''


def main():
    lines = hold.run(TEST)
    print("\n".join(lines))
    fails = sum(1 for x in lines if x.startswith("FAIL "))
    print("failed: %d" % fails)
    sys.exit(1 if fails else 0)


if __name__ == '__main__':
    main()

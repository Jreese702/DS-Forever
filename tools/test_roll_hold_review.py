"""THE ROLLS HOLD, review of Dialogs d40 (Dialogs d41, Interact i197 / capture v25), off-device under test_loot_rolls.py's stub game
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
-- a room that leaves B to the game (Character): the game's roll frame is back on top while it holds
WowCompanion.capture.take("character", { press = function() end, pass = { "PAD2" } })
GAME.t = GAME.t + 0.5; d = FRESH()
chk("1l. a room that passes B to the game: the roll frame on the top screen meanwhile (holder " .. tostring(holder()) .. ", alpha "
    .. tostring(gf.alpha) .. ")", holder() == "character" and gf.alpha == 1)
WowCompanion.capture.release("character")
d = FRESH()
chk("1m. that room gone: held and dimmed again (" .. tostring(holder()) .. ", alpha " .. tostring(gf.alpha) .. ")",
    holder() == "dialogs" and gf.alpha == 0)
DROP(11); LOOK()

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

"""THE ROLLS HOLD (the roll cursor; the user, 2026-12-16: "maybe instead of loot buttons we minimize it with B and then tap it to make it
big and then we add a cursor with greed on default, and then make the player choose which one with the D-pad?"; their pick "Same cursor
everywhere", and the follow-up pick "Keep A/B/X while rolls wait"), off-device: Interact.lua (i196) and Dialogs.lua (d40) under
test_loot_rolls.py's stub game.

    python -B tools/test_roll_cursor_hold.py

The checks:
  * the dialogs document of a roll carries doc.rpad = { on, off, full, held } - Interact's two iact cells `rollpad on` / `rollpad off`,
    asked AFTER `stay` (no column above moves);
  * d40 (review of d39): out of a fight the hold is taken BY ITSELF the moment rolls are listed - no `rollpad` tap first - and only A, B
    and X are sunk plus the D-pad while the app's big window shows (`rollpad on`); `rollpad off` (the pill) gives the D-pad back and
    KEEPS A / B / X; Y always the game's; nothing of the game's is called;
  * a press while it holds rolls nothing (the app's cursor answers it through the roll cells);
  * the LEASE: no sign of the app for ~3 s lets go (keys back to the game); the next sign takes it again while rolls are open;
  * a fight's start lets go at once (noFight); the fight over, the hold is back by itself; the last roll ending lets go;
  * NOT an overlay: behind a holding room the take is queued and the room keeps its keys (it is never suspended);
  * a pop-up of ours mirrored as the box comes first (its A / B), the rolls hold after it;
  * PadMap's PM.PROMPTS is UNCHANGED: a roll frame still only suspends Party mode, and the "dialogs" holder is still a prompt holder (the
    rolls hold is that holder) - the pad is taken from the roll frame by the capture, never by ending Party mode.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

import lupa

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_loot_rolls as base  # noqa: E402  (the same stub game)

ADDONS = base.ADDONS

TEST = r'''
local out = {}
local function chk(n, c) out[#out + 1] = (c and "PASS " or "FAIL ") .. n end
local ACT, ON = __ACT, __ON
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
-- a document WITHOUT a sign of life of the app's (FRESH taps `alive`): the add-on's own look
local function LOOK() WowCompanion.dialogs.rollsHide(true); FLUSH(); return DOC() end

-- 1. a roll out of a fight: held AT ONCE, no tap of the app's
local calls0 = #GAME.calls
START({ id = 11, name = "Ironwood Staff", q = 2 })
local d = LOOK()
local rp = d and d.rpad
chk("d39: doc.rpad on a roll's document (on " .. tostring(rp and rp.on) .. ", off " .. tostring(rp and rp.off) .. ")",
    rp ~= nil and type(rp.on) == "number" and type(rp.off) == "number" and rp.on ~= rp.off)
chk("i196: the two cells come after `stay` on iact (stay " .. tostring(CELLS["iact:stay"]) .. ", on " .. tostring(CELLS["iact:rollpad on"])
    .. ", off " .. tostring(CELLS["iact:rollpad off"]) .. ")",
    CELLS["iact:stay"] ~= nil and CELLS["iact:rollpad on"] == CELLS["iact:stay"] + 1 and CELLS["iact:rollpad off"] == CELLS["iact:stay"] + 2)
chk("d40: held the moment rolls are listed, no `rollpad on` tap (holder " .. tostring(holder()) .. ", held " .. tostring(rp and rp.held)
    .. ", full " .. tostring(rp and rp.full) .. ")", holder() == "dialogs" and rp and rp.held == true and rp.full == true)
chk("d40: the big window's keys: A, B, X and the D-pad ours, Y the game's (" .. keys() .. ")",
    keys() == "PAD1,PAD2,PAD3,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN" and not ours("PAD4"))
chk("d40: holding rolled nothing", #GAME.calls == calls0)
pcall(function() WowCompanion.capture.press("PAD1") end)
pcall(function() WowCompanion.capture.press("PAD2") end)
chk("d39: A / B while the rolls hold: no RollOnLoot of ours", #GAME.calls == calls0)

-- 2. the pill (`rollpad off`): A / B / X kept, the D-pad back to the game; `rollpad on` takes the D-pad again
ACT.rollpad("off"); FLUSH()
d = LOOK()
chk("d40: the pill: still held (A / B / X), full false (held " .. tostring(d.rpad.held) .. ", full " .. tostring(d.rpad.full) .. ")",
    holder() == "dialogs" and d.rpad.held == true and d.rpad.full == false)
chk("d40: the pill's keys: A, B, X ours, the D-pad and Y the game's (" .. keys() .. ")", keys() == "PAD1,PAD2,PAD3")
ACT.rollpad("on"); FLUSH()
d = LOOK()
chk("d40: the big window again: the D-pad ours again (" .. keys() .. ")", keys() == "PAD1,PAD2,PAD3,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN" and d.rpad.full == true)
-- the app answers by its cell: ACT.roll still works (the cursor's A)
ACT.roll(11, "greed")
chk("the cursor's A = the roll cell: RollOnLoot(11, 2)", #GAME.calls == calls0 + 1 and GAME.calls[#GAME.calls].ty == 2)

-- 3. the last roll ending lets go; the next set is held at once again
DROP(11)
LOOK()
chk("d39: no rolls: the hold let go (holder " .. tostring(holder()) .. ", keys " .. keys() .. ")", holder() == nil and keys() == "")
GAME.t = GAME.t + 10
START({ id = 12, name = "Silk Gloves", q = 2 })
d = LOOK()
chk("d40: a new set: held at once, the big window's keys (holder " .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true
    and d.rpad.full == true)

-- 4. THE LEASE: no sign of the app for ~3 s lets go; a sign takes it again
GAME.t = GAME.t + 2
d = LOOK()
chk("d40: 2 s without a sign: still held", holder() == "dialogs" and d.rpad.held == true)
GAME.t = GAME.t + 1.5
d = LOOK()
chk("d40: 3.5 s without a sign: let go, the keys the game's (holder " .. tostring(holder()) .. ", keys " .. keys() .. ")",
    holder() == nil and keys() == "" and d.rpad.held == false)
ACT.rollpad("on"); FLUSH()
d = LOOK()
chk("d40: the app's refresh: held again (holder " .. tostring(holder()) .. ")", holder() == "dialogs" and d.rpad.held == true)
GAME.t = GAME.t + 2.5; ACT.rollpad("on"); FLUSH()
GAME.t = GAME.t + 2.5; d = LOOK()
chk("d40: refreshed under the lease: still held", holder() == "dialogs" and d.rpad.held == true)
GAME.t = GAME.t + 4; d = LOOK()
chk("d40: `alive` keeps the lease too (FRESH)", (function() FRESH(); return holder() == "dialogs" end)())

-- 5. a fight: let go at its start, nothing taken in it, back by itself at its end
ACT.rollpad("off"); FLUSH(); LOOK()
FIRE("PLAYER_REGEN_DISABLED"); GAME.combat = true
d = LOOK()
chk("d40: a fight's start lets go at once (holder " .. tostring(holder()) .. ", keys " .. keys() .. ", held " .. tostring(d.rpad and d.rpad.held) .. ")",
    holder() == nil and keys() == "" and d.rpad and d.rpad.held == false)
ACT.rollpad("off"); FLUSH(); d = LOOK()
chk("d40: in the fight: never taken, the word is the big window (the panel grows at the fight's end)", holder() == nil and d.rpad.full == true)
GAME.t = GAME.t + 20
GAME.combat = false; FIRE("PLAYER_REGEN_ENABLED")
d = LOOK()
chk("d40: the fight over: held again by itself, big-window keys, though the app said nothing for 20 s (holder " .. tostring(holder())
    .. ", keys " .. keys() .. ")", holder() == "dialogs" and d.rpad.held == true and keys() == "PAD1,PAD2,PAD3,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN")

-- 6. a pop-up of ours mirrored as the box comes first: no rolls hold under it
local f = POPUPS[2]
f.shown, f.which, f.words, f.gamepadFocused = true, "PARTY_INVITE", "X invites you to a group.", false
f.btns[1].shown, f.btns[1].text = true, "Accept"
f.btns[2].shown, f.btns[2].text = true, "Decline"
d = FRESH()
chk("d39: an unfocused pop-up mirrored: its A / B hold, not the rolls (held " .. tostring(d.rpad and d.rpad.held) .. ")",
    d.rpad and d.rpad.held == false)
f.shown = false; f.btns[1].shown = false; f.btns[2].shown = false
GAME.t = GAME.t + 1
d = FRESH()
chk("d39: the pop-up gone: the rolls hold (held " .. tostring(d.rpad and d.rpad.held) .. ", holder " .. tostring(holder()) .. ")",
    d.rpad and d.rpad.held == true and holder() == "dialogs")
DROP(12); LOOK()

-- 7. NOT an overlay: behind a holding room the take is queued, the room keeps the controller (never suspended)
local roomPress = 0
local okR = WowCompanion.capture.take("bags", { press = function() roomPress = roomPress + 1 end })
chk("a room holds (" .. tostring(holder()) .. ")", okR and holder() == "bags")
GAME.t = GAME.t + 10
START({ id = 13, name = "Linen Cloth", q = 1 })
d = FRESH()
local st = WowCompanion.capture.state()
chk("d40: rolls behind a holding room: queued, the room still holds, not suspended (holder " .. tostring(st and st.holder) .. ", held "
    .. tostring(d.rpad and d.rpad.held) .. ")", st and st.holder == "bags" and d.rpad and d.rpad.held == false)
chk("d40: the room keeps all eight keys meanwhile (" .. keys() .. ")", keys() == "PAD1,PAD2,PAD3,PAD4,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN")
WowCompanion.capture.release("bags")
d = FRESH()
chk("d40: the room let go: the queued rolls hold is granted (holder " .. tostring(holder()) .. ", keys " .. keys() .. ")",
    holder() == "dialogs" and d.rpad.held == true and keys() == "PAD1,PAD2,PAD3,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN")
DROP(13); LOOK()
chk("the last roll gone: nobody holds", holder() == nil)

-- 8. the app's tap is never acked (a no-action tap, as alive)
chk("i196: rollpad is in the no-ack list", __ROLLPAD_NOACK == true)
chk("i196: a bad word is refused", ACT.rollpad("maybe") == false)
return table.concat(out, "\n")
'''


def run(test):
    """the stub game with Chat, Interact, Dialogs loaded; [test] = the Lua checks ("PASS ..." / "FAIL ..." lines); returns the lines"""
    chat = open(os.path.join(ADDONS, 'WowCompanion', 'Chat.lua'), encoding='utf-8').read()
    inter = open(os.path.join(ADDONS, 'WowCompanionInteract', 'Interact.lua'), encoding='utf-8').read()
    noack = 'w[1] == "rollpad"' in inter
    inter = inter.replace("local ADDON = ...", "local ADDON = 'x'", 1)
    inter += "\n_G.__N = N; _G.__ACT = ACT; _G.__ON = ON; _G.__LOOT = LOOT\n"
    dlg = open(os.path.join(ADDONS, 'WowCompanionInteract', 'Dialogs.lua'), encoding='utf-8').read()
    padmap = open(os.path.join(ADDONS, 'WowCompanionSpells', 'PadMap.lua'), encoding='utf-8').read()
    L = lupa.LuaRuntime()
    L.execute(base.STUB)
    L.execute(chat.replace("local ADDON = ...", "local ADDON = 'WowCompanion'", 1))
    L.execute(inter)
    L.execute(dlg)
    L.execute("__ROLLPAD_NOACK = %s" % ("true" if noack else "false"))
    res = str(L.execute(test))
    # PadMap: the roll frames stay prompts (suspend Party mode) and "dialogs" stays a prompt holder - the rolls hold is that holder
    lines = res.split("\n")
    prompts_ok = ('PM.PROMPTS = { GamepadGroupLootRollFrame = true, GroupLootFrame1 = true, GroupLootFrame2 = true, GroupLootFrame3 = true,'
                  in padmap and 'PM.PROMPT_HOLDERS = { dialogs = true }' in padmap)
    lines.append(("PASS " if prompts_ok else "FAIL ") + "PadMap: the roll frames are still PM.PROMPTS and \"dialogs\" a prompt holder "
                 "(the rolls hold only suspends Party mode)")
    return lines


def main():
    lines = run(TEST)
    print("\n".join(lines))
    fails = sum(1 for x in lines if x.startswith("FAIL "))
    print("failed: %d" % fails)
    sys.exit(1 if fails else 0)


if __name__ == '__main__':
    main()

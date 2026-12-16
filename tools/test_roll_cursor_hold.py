"""THE ROLLS HOLD (the roll cursor; the user, 2026-12-16: "maybe instead of loot buttons we minimize it with B and then tap it to make it
big and then we add a cursor with greed on default, and then make the player choose which one with the D-pad?"; their pick "Same cursor
everywhere": out of fights too the app takes the pad from the game's own roll frame), off-device: Interact.lua (i196) and Dialogs.lua (d39)
under test_loot_rolls.py's stub game.

    python -B tools/test_roll_cursor_hold.py

The checks:
  * the dialogs document of a roll carries doc.rpad = { on, off, want, held } - Interact's two iact cells `rollpad on` / `rollpad off`,
    asked AFTER `stay` (no column above moves);
  * the app's `rollpad on` (ACT.rollpad) out of a fight: the dialogs capture holds for the rolls, with NO a / back / pass (every one of
    the eight keys is the sink's: the game's roll frame gets no A / B / X / D-pad), held = true; nothing of the game's is called;
  * a press while it holds rolls nothing (the app's cursor answers it through the roll cells);
  * `rollpad off` (the pill, the fight's small panel) lets it go; so do the last roll ending (the want is forgotten: the next set waits
    for the app's own word) and a fight (no take in combat);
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

-- 1. a roll: the document carries the rolls hold's cells, nothing wanted, nothing held
START({ id = 11, name = "Ironwood Staff", q = 2 })
local d = FRESH()
local rp = d and d.rpad
chk("d39: doc.rpad on a roll's document (on " .. tostring(rp and rp.on) .. ", off " .. tostring(rp and rp.off) .. ")",
    rp ~= nil and type(rp.on) == "number" and type(rp.off) == "number" and rp.on ~= rp.off)
chk("i196: the two cells come after `stay` on iact (stay " .. tostring(CELLS["iact:stay"]) .. ", on " .. tostring(CELLS["iact:rollpad on"])
    .. ", off " .. tostring(CELLS["iact:rollpad off"]) .. ")",
    CELLS["iact:stay"] ~= nil and CELLS["iact:rollpad on"] == CELLS["iact:stay"] + 1 and CELLS["iact:rollpad off"] == CELLS["iact:stay"] + 2)
chk("nothing asked: want false, held false, no holder (" .. tostring(holder()) .. ")", rp and rp.want == false and rp.held == false and holder() == nil)

-- 2. the app's full window out of a fight: `rollpad on`
local calls0 = #GAME.calls
local ok = ACT.rollpad("on")
FLUSH()
d = FRESH()
chk("i196: ACT.rollpad on answers true", ok == true)
chk("d39: the dialogs capture holds for the rolls (holder " .. tostring(holder()) .. ", want " .. tostring(d.rpad and d.rpad.want)
    .. ", held " .. tostring(d.rpad and d.rpad.held) .. ")", holder() == "dialogs" and d.rpad and d.rpad.want == true and d.rpad.held == true)
local game = {}
for _, k in ipairs({ "PAD1", "PAD2", "PAD3", "PAD4", "PADDLEFT", "PADDRIGHT", "PADDUP", "PADDDOWN" }) do
    local b = BINDS[k]
    if b == nil or not tostring(b):find("WowCompanionInteractPad", 1, true) then game[#game + 1] = k .. "=" .. tostring(b) end
end
chk("d39: all eight keys bound to our sink, none left to the game or clicking a button of the game's (" .. table.concat(game, ", ") .. ")", #game == 0)
chk("d39: holding rolled nothing", #GAME.calls == calls0)
-- a press of A / B while it holds: the guest's press is nothing (the app's cursor answers through the cells)
pcall(function() WowCompanion.capture.press("PAD1") end)
pcall(function() WowCompanion.capture.press("PAD2") end)
chk("d39: A / B while the rolls hold: no RollOnLoot of ours", #GAME.calls == calls0)
-- the app answers by its cell: ACT.roll still works (the cursor's A)
ACT.roll(11, "greed")
chk("the cursor's A = the roll cell: RollOnLoot(11, 2)", #GAME.calls == calls0 + 1 and GAME.calls[#GAME.calls].ty == 2)

-- 3. the next set of rolls waits for the app's own word: the last roll ending forgets the want and lets go
DROP(11)
FRESH()
chk("d39: no rolls: the hold let go (holder " .. tostring(holder()) .. ")", holder() == nil)
START({ id = 12, name = "Silk Gloves", q = 2 })
d = FRESH()
chk("d39: a new set: not held until the app asks again (want " .. tostring(d.rpad and d.rpad.want) .. ", holder " .. tostring(holder()) .. ")",
    d.rpad and d.rpad.want == false and holder() == nil)

-- 4. `rollpad off` (the pill / the fight's small panel) lets go
ACT.rollpad("on"); FLUSH(); FRESH()
chk("on again: held", holder() == "dialogs")
ACT.rollpad("off"); FLUSH()
d = FRESH()
chk("d39: off: let go, want false (holder " .. tostring(holder()) .. ")", holder() == nil and d.rpad.want == false and d.rpad.held == false)

-- 5. a fight: never taken in combat
GAME.combat = true
ACT.rollpad("on"); FLUSH()
d = FRESH()
chk("d39: in combat: wanted but never taken (held " .. tostring(d.rpad and d.rpad.held) .. ", holder " .. tostring(holder()) .. ")",
    d.rpad and d.rpad.want == true and d.rpad.held == false and holder() == nil)
GAME.combat = false
d = FRESH()
chk("d39: the fight over, still wanted: taken", holder() == "dialogs" and d.rpad.held == true)
ACT.rollpad("off"); FLUSH(); FRESH()

-- 6. a pop-up of ours mirrored as the box comes first: no rolls hold under it
local f = POPUPS[2]
f.shown, f.which, f.words, f.gamepadFocused = true, "PARTY_INVITE", "X invites you to a group.", false
f.btns[1].shown, f.btns[1].text = true, "Accept"
f.btns[2].shown, f.btns[2].text = true, "Decline"
ACT.rollpad("on"); FLUSH()
d = FRESH()
chk("d39: an unfocused pop-up mirrored: its A / B hold, not the rolls (held " .. tostring(d.rpad and d.rpad.held) .. ")",
    d.rpad and d.rpad.held == false)
f.shown = false; f.btns[1].shown = false; f.btns[2].shown = false
GAME.t = GAME.t + 1
d = FRESH()
chk("d39: the pop-up gone: the rolls hold (held " .. tostring(d.rpad and d.rpad.held) .. ", holder " .. tostring(holder()) .. ")",
    d.rpad and d.rpad.held == true and holder() == "dialogs")
ACT.rollpad("off"); FLUSH(); FRESH()
DROP(12)

-- 7. the app's tap is never acked (a no-action tap, as alive)
chk("i196: rollpad is in the no-ack list", __ROLLPAD_NOACK == true)
chk("i196: a bad word is refused", ACT.rollpad("maybe") == false)
return table.concat(out, "\n")
'''


def main():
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
    res = str(L.execute(TEST))
    # PadMap: the roll frames stay prompts (suspend Party mode) and "dialogs" stays a prompt holder - the rolls hold is that holder
    lines = res.split("\n")
    prompts_ok = ('PM.PROMPTS = { GamepadGroupLootRollFrame = true, GroupLootFrame1 = true, GroupLootFrame2 = true, GroupLootFrame3 = true,'
                  in padmap and 'PM.PROMPT_HOLDERS = { dialogs = true }' in padmap)
    lines.append(("PASS " if prompts_ok else "FAIL ") + "PadMap: the roll frames are still PM.PROMPTS and \"dialogs\" a prompt holder "
                 "(the rolls hold only suspends Party mode)")
    print("\n".join(lines))
    fails = sum(1 for x in lines if x.startswith("FAIL "))
    print("failed: %d" % fails)
    sys.exit(1 if fails else 0)


if __name__ == '__main__':
    main()

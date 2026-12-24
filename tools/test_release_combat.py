"""A RELEASE IN THE FIGHT WAITS FOR ITS END (Interact i202; issue 734, the owner's pick 12-20 "Add it to 1688 (Recommended)": "when a game
pop-up closes mid-fight, Interact.lua's release path clears our controller bindings during combat, which the game blocks ... wait until
combat ends, the way other paths already do"), off-device: Interact.lua and Dialogs.lua under test_loot_rolls.py's stub game.

    python -B tools/test_release_combat.py

The checks:
  * a hold let go IN the combat lockdown (a guest's release, as Dialogs' when the game's pop-up it held closes mid-fight) calls no
    ClearOverrideBindings: the release is pending, the app learns it at once (doc.rel), the capture says nobody holds, a press on our
    still-bound keys does nothing, and the documents that follow (N.sync asks again each time) never clear it either;
  * PLAYER_REGEN_ENABLED clears it ONCE, the keys the game's again; one "relpend" probe at the deferral and one at the clear;
  * review of i202: the pending release leaves N.holding false at once (only N.relPend says the keys are still bound), so the rest
    of the fight is entered as before: a take while it is pending gets its pending ENTER (refused "combat" with no router armed,
    never queued behind a hold nobody has), the ENTER holds, and after the fight its keys are bound again after the clear, intact;
  * the lockdown over before PLAYER_REGEN_ENABLED is heard: a take clears the pending release first, then binds; the late
    PLAYER_REGEN_ENABLED clears nothing more;
  * PLAYER_REGEN_ENABLED with nothing pending does nothing; a release out of the fight is unchanged (cleared at once, no probe);
  * a noFight take (Dialogs' rolls hold) in the moment between PLAYER_REGEN_DISABLED and the lockdown is refused "combat", so it is
    never let go in the lockdown; bounded to N.FIGHT_START_S, ended by PLAYER_REGEN_ENABLED;
  * Dialogs.lua calls no SetOverrideBinding* / ClearOverrideBindings of its own (its take goes through the capture, gated there).
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

import lupa

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import test_loot_rolls as base  # noqa: E402  (the same stub game)

ADDONS = base.ADDONS

TEST = r'''
local out = {}
local function chk(n, c) out[#out + 1] = (c and "PASS " or "FAIL ") .. n end
local N = __N
BINDS, CLEARS, BLOCKED = {}, 0, 0
function SetOverrideBindingClick(owner, prio, key, button, mouse) BINDS[key] = tostring(button) .. ":" .. tostring(mouse); return true end
function SetOverrideBinding(owner, prio, key, cmd) BINDS[key] = cmd and tostring(cmd) or nil; return true end
function ClearOverrideBindings(owner)
    if GAME.combat then BLOCKED = BLOCKED + 1 end      -- what the game refuses (ADDON_ACTION_BLOCKED)
    if owner == _G.WowCompanionInteractPadOwner then CLEARS = CLEARS + 1; BINDS = {} end
    return true
end
local function holder() local st = WowCompanion.capture.state(); return st and st.holder end
local function ours(k) local b = BINDS[k]; return b ~= nil and tostring(b):find("WowCompanionInteractPad", 1, true) ~= nil end
local function keys()
    local o = {}
    for _, k in ipairs({ "PAD1", "PAD2", "PAD3", "PAD4", "PADDLEFT", "PADDRIGHT", "PADDUP", "PADDDOWN" }) do if ours(k) then o[#o + 1] = k end end
    return table.concat(o, ",")
end
local ALL = "PAD1,PAD2,PAD3,PAD4,PADDLEFT,PADDRIGHT,PADDUP,PADDDOWN"
local function idoc() FLUSH(); for i = #SENT, 1, -1 do local d = SENT[i]; if type(d) == "table" and d.type == "interact" then return d end end end
local function probes(ev)
    local o = {}
    for _, d in ipairs(SENT) do if type(d) == "table" and d.type == "cap" and d.probe == "relpend" and (ev == nil or d.ev == ev) then o[#o + 1] = d end end
    return o
end
local presses = 0
local function spec() return { press = function() presses = presses + 1 end } end

chk("i202: Interact is i202 or later (i203)", WowCompanion.capture and __IV == "i207")

-- 1. out of a fight: unchanged (cleared at once, no probe)
local ok = WowCompanion.capture.take("dialogs", spec())
FLUSH()
chk("1. a guest holds out of a fight (holder " .. tostring(holder()) .. ", keys " .. keys() .. ")", ok and holder() == "dialogs" and keys() == ALL)
WowCompanion.capture.release("dialogs")
local d = idoc()
chk("1. released out of a fight: cleared at once, once (clears " .. CLEARS .. ", keys '" .. keys() .. "')",
    CLEARS == 1 and keys() == "" and N.holding == false and N.relPend == nil and holder() == nil)
chk("1. no relpend probe, no doc.relp", #probes() == 0 and d and d.relp == nil)
FIRE("PLAYER_REGEN_ENABLED")
chk("1. PLAYER_REGEN_ENABLED with nothing pending: nothing cleared (clears " .. CLEARS .. ")", CLEARS == 1 and #probes() == 0)

-- 2. a hold let go IN the lockdown (the 734 case: the pop-up Dialogs held closes mid-fight): pending, nothing cleared
CLEARS = 0
WowCompanion.capture.take("dialogs", spec())
FLUSH()
chk("2. a guest holds (keys " .. keys() .. ")", holder() == "dialogs" and keys() == ALL)
GAME.combat = true                     -- the lockdown with the hold still on (not via PLAYER_REGEN_DISABLED: its own path lets go first)
local relBefore = N.relN
WowCompanion.capture.release("dialogs", "closed")
d = idoc()
chk("2. released in the lockdown: NO ClearOverrideBindings call (clears " .. CLEARS .. ", blocked " .. tostring(BLOCKED) .. ")",
    CLEARS == 0 and BLOCKED == 0)
chk("2. pending: N.relPend set, the keys still bound, N.holding false (" .. keys() .. ")", N.relPend ~= nil and N.holding == false and keys() == ALL)
chk("2. the app learns the release now (doc.rel by " .. tostring(d and d.rel and d.rel.by) .. ", who " .. tostring(d and d.rel and d.rel.who) .. ")",
    N.relN == relBefore + 1 and d and d.rel and d.rel.by == "closed" and d.rel.who == "dialogs")
chk("2. the capture says nobody holds (holder " .. tostring(holder()) .. ", doc.holder " .. tostring(d and d.holder) .. ")",
    holder() == nil and d and d.holder == nil)
chk("2. doc.relp says one waiting (n " .. tostring(d and d.relp and d.relp.n) .. ", on " .. tostring(d and d.relp and d.relp.on) .. ")",
    d and d.relp and d.relp.n == 1 and d.relp.done == 0 and d.relp.on == true)
local pd = probes("defer")
chk("2. one relpend probe for the deferral (" .. #pd .. ", by " .. tostring(pd[1] and pd[1].by) .. ", who " .. tostring(pd[1] and pd[1].who) .. ")",
    #pd == 1 and pd[1].v == "i207" and pd[1].by == "closed" and pd[1].who == "dialogs" and #probes("done") == 0)
presses = 0
__padPress("PAD1", true, "bind"); __padPress("PAD1", false, "bind")
chk("2. a press on our still-bound key does nothing (presses " .. presses .. ")", presses == 0)
-- more documents and releases in the fight: never cleared, never deferred twice
N.release("closed"); N.release(nil); idoc(); idoc()
chk("2. more documents / releases in the fight: still nothing cleared, one deferral (clears " .. CLEARS .. ", defers " .. #probes("defer") .. ")",
    CLEARS == 0 and #probes("defer") == 1 and N.relPend ~= nil)

-- 3. the fight ends: cleared ONCE
GAME.t = GAME.t + 4
GAME.combat = false
FIRE("PLAYER_REGEN_ENABLED")
d = idoc()
local pdn = probes("done")
chk("3. PLAYER_REGEN_ENABLED: cleared once (clears " .. CLEARS .. ", keys '" .. keys() .. "')", CLEARS == 1 and keys() == "")
chk("3. let go: N.holding false, nothing pending", N.holding == false and N.relPend == nil and holder() == nil)
chk("3. one relpend probe for the clear (" .. #pdn .. ", src " .. tostring(pdn[1] and pdn[1].src) .. ", ms " .. tostring(pdn[1] and pdn[1].ms) .. ")",
    #pdn == 1 and pdn[1].src == "regen" and pdn[1].cleared == true and pdn[1].ms == 4000 and pdn[1].n == 1)
chk("3. doc.relp: one deferred, one done, none waiting", d and d.relp and d.relp.n == 1 and d.relp.done == 1 and d.relp.on == nil)
chk("3. the app is not told a second time (rel n unchanged)", N.relN == relBefore + 1)
FIRE("PLAYER_REGEN_ENABLED"); idoc()
chk("3. a second PLAYER_REGEN_ENABLED: nothing more (clears " .. CLEARS .. ")", CLEARS == 1 and #probes("done") == 1)

-- 4. a take while the release is pending (review of i202): the fight's ENTER route is open as before (N.holding false), never a queue
--    behind a hold nobody has; the ENTER's hold wins after the fight - its keys bound AFTER the clear, intact
CLEARS = 0
WowCompanion.capture.take("dialogs", spec())
FLUSH()
GAME.combat = true
WowCompanion.capture.release("dialogs", "closed")
idoc()
chk("4. pending again (clears " .. CLEARS .. ")", CLEARS == 0 and N.relPend ~= nil and N.holding == false)
local okA, whyA = WowCompanion.capture.take("bags", spec())
idoc()
chk("4. no router armed: a take in the fight is refused 'combat' as before i202, not queued (" .. tostring(okA) .. " " .. tostring(whyA)
    .. ", wait " .. tostring(N.wait) .. ")", okA == false and whyA == "combat" and N.wait == nil and CLEARS == 0)
N.ra = { btns = {}, row = 1, col = 1, erow = 1, ecol = 2 }      -- a router armed before the fight (the stub has no secure frames)
local okB, whyB = WowCompanion.capture.take("bags", spec())
local d4 = idoc()
chk("4. router armed: the take's ENTER is asked at once (" .. tostring(okB) .. " " .. tostring(whyB) .. ", doc.enter for "
    .. tostring(d4 and d4.enter and d4.enter["for"]) .. ")", okB == true and whyB == "pending" and d4 and d4.enter and d4.enter["for"] == "bags")
N.fightEntered()
chk("4. the ENTER lands: bags holds in the fight (holder " .. tostring(holder()) .. ", fight " .. tostring(N.fight) .. ", clears " .. CLEARS .. ")",
    holder() == "bags" and N.fight == "router" and N.holding == true and CLEARS == 0 and N.relPend ~= nil)
presses = 0
__padPress("PAD1", true, "bind"); __padPress("PAD1", false, "bind")
chk("4. the fight's holder hears a press on the still-bound key (presses " .. presses .. ")", presses == 1)
GAME.t = GAME.t + 2
GAME.combat = false
FIRE("PLAYER_REGEN_ENABLED")
idoc(); idoc()
chk("4. the fight over: the pending release cleared once, the ENTER's hold kept (holder " .. tostring(holder()) .. ", clears "
    .. CLEARS .. ")", CLEARS == 1 and holder() == "bags" and N.holding == true and N.relPend == nil and N.fight == nil)
chk("4. the new hold's keys intact after the fight's end (" .. keys() .. ")", keys() == ALL)
presses = 0
__padPress("PAD1", true, "bind"); __padPress("PAD1", false, "bind")
chk("4. the new holder hears its press (presses " .. presses .. ")", presses == 1)
FIRE("PLAYER_REGEN_ENABLED"); idoc()
chk("4. another PLAYER_REGEN_ENABLED: the new hold untouched (clears " .. CLEARS .. ", keys " .. keys() .. ")", CLEARS == 1 and keys() == ALL)
WowCompanion.capture.release("bags")
idoc()
chk("4. its release out of the fight: cleared at once as ever (clears " .. CLEARS .. ")", CLEARS == 2 and keys() == "" and holder() == nil)
N.ra = nil

-- 5. the lockdown over before PLAYER_REGEN_ENABLED is heard: a take finishes the pending release first, then binds
CLEARS = 0
WowCompanion.capture.take("dialogs", spec())
FLUSH()
GAME.combat = true
WowCompanion.capture.release("dialogs", "closed")
GAME.combat = false                    -- the lockdown is over; the event not yet here
local okC = WowCompanion.capture.take("bags", spec())
chk("5. a take out of the lockdown: the pending release cleared first, then the take holds (" .. tostring(okC) .. ", holder "
    .. tostring(holder()) .. ", clears " .. CLEARS .. ", keys " .. keys() .. ")", okC == true and holder() == "bags" and CLEARS == 1 and keys() == ALL)
local last = probes("done"); last = last[#last]
chk("5. its probe says the take ran it (src " .. tostring(last and last.src) .. ")", last and last.src == "take")
FIRE("PLAYER_REGEN_ENABLED"); idoc()
chk("5. the late PLAYER_REGEN_ENABLED clears nothing (clears " .. CLEARS .. ", keys " .. keys() .. ")", CLEARS == 1 and keys() == ALL and holder() == "bags")
WowCompanion.capture.release("bags"); idoc()

-- 6. the fight's start: a noFight take between PLAYER_REGEN_DISABLED and the lockdown is refused (Dialogs' rolls hold re-took there and
--    was then let go IN the lockdown); a take without noFight is not; PLAYER_REGEN_ENABLED ends it; bounded by N.FIGHT_START_S
CLEARS = 0
for _, f in ipairs(FRAMES) do if f.events.PLAYER_REGEN_DISABLED and f.scripts.OnEvent then f.scripts.OnEvent(f, "PLAYER_REGEN_DISABLED") end end
local okD, whyD = WowCompanion.capture.take("dialogs", { press = function() end, noFight = true })
chk("6. a noFight take right after PLAYER_REGEN_DISABLED: refused (" .. tostring(okD) .. " " .. tostring(whyD) .. ", holder " .. tostring(holder())
    .. ", keys '" .. keys() .. "')", okD == false and whyD == "combat" and holder() == nil and keys() == "")
GAME.combat = true; FLUSH(); idoc()
chk("6. so nothing to let go in the lockdown (clears " .. CLEARS .. ", pending " .. tostring(N.relPend) .. ")", CLEARS == 0 and N.relPend == nil)
GAME.combat = false; FIRE("PLAYER_REGEN_ENABLED")
okD = WowCompanion.capture.take("dialogs", { press = function() end, noFight = true })
chk("6. the fight over: the noFight take holds again (" .. tostring(okD) .. ", holder " .. tostring(holder()) .. ")", okD == true and holder() == "dialogs")
WowCompanion.capture.release("dialogs"); idoc()
for _, f in ipairs(FRAMES) do if f.events.PLAYER_REGEN_DISABLED and f.scripts.OnEvent then f.scripts.OnEvent(f, "PLAYER_REGEN_DISABLED") end end
GAME.t = GAME.t + 2                    -- no lockdown, no PLAYER_REGEN_ENABLED: the refusal does not outlive N.FIGHT_START_S
okD = WowCompanion.capture.take("dialogs", { press = function() end, noFight = true })
chk("6. bounded: 2 s later with no fight seen the noFight take holds (" .. tostring(okD) .. ")", okD == true and holder() == "dialogs")
WowCompanion.capture.release("dialogs"); FIRE("PLAYER_REGEN_ENABLED"); idoc()

chk("no ClearOverrideBindings ever reached the game in the lockdown (blocked " .. tostring(BLOCKED) .. ")", BLOCKED == 0)
return table.concat(out, "\n")
'''


def run(test):
    """the stub game with Chat, Interact, Dialogs loaded; [test] = the Lua checks; returns the lines"""
    chat = open(os.path.join(ADDONS, 'WowCompanion', 'Chat.lua'), encoding='utf-8').read()
    inter = open(os.path.join(ADDONS, 'WowCompanionInteract', 'Interact.lua'), encoding='utf-8').read()
    inter = inter.replace("local ADDON = ...", "local ADDON = 'x'", 1)
    inter += "\n_G.__N = N; _G.__ACT = ACT; _G.__padPress = padPress; _G.__IV = IV\n"
    dlg = open(os.path.join(ADDONS, 'WowCompanionInteract', 'Dialogs.lua'), encoding='utf-8').read()
    L = lupa.LuaRuntime()
    L.execute(base.STUB)
    L.execute(chat.replace("local ADDON = ...", "local ADDON = 'WowCompanion'", 1))
    L.execute(inter)
    L.execute(dlg)
    lines = str(L.execute(test)).split("\n")
    # Dialogs' take goes through the capture (gated in the lockdown there): no binding call of its own, comments aside
    code = "\n".join(ln.split("--", 1)[0] for ln in dlg.split("\n"))
    own = re.search(r'\b(SetOverrideBinding\w*|ClearOverrideBindings)\s*\(', code)
    lines.append(("PASS " if own is None else "FAIL ") + "Dialogs.lua binds nothing itself (its take is the capture's, gated in the lockdown)"
                 + ("" if own is None else ": " + own.group(0)))
    return lines


def main():
    lines = run(TEST)
    print("\n".join(lines))
    fails = sum(1 for x in lines if x.startswith("FAIL "))
    print("failed: %d" % fails)
    sys.exit(1 if fails else 0)


if __name__ == '__main__':
    main()

"""COOLDOWNS ON THE TRIGGER LAYERS AND THE TAP-TO-CAST BAR (GitHub issues 602 "Please make the ZL/ZR actions show cooldowns" and 630
"Please add the cooldown timers on L2/R2 bars and tactile bar!"; WowCompanion/ActionBar.lua tcd1 / nbar34 / cb17), off-device.

    python tools/test_trigger_cooldowns.py

A  tcd1, the `trigcd` document (the REAL Safety.lua + ActionBar.lua under tools/test_nintendo_bar.py's stub game; in a fight the
   cooldown times are STRICT secrets: a compare, index or arithmetic on one raises and is counted):
   a1 out of a fight: a ZR bar slot cooling (Earth Shock, slot 25) -> rt1 with its plain length and what is left, not estimated;
   a2 in a fight (the times secret): a cast that lands starts its LEARNED length (estimated); a new one read inside
      SPELL_UPDATE_COOLDOWN takes the learned length too; nothing raised;
   a3 the GCD in a fight on the trigger places (g, the learned GCD length) - read only inside SPELL_UPDATE_COOLDOWN;
   a4 a trigger layer's In-combat spell (the fight layer's Flame Shock on ZL's 3): its own cooldown, length from PadMap's learned table
      (WowCompanionSpellsDB.faceCd, read only), never the slot under it;
   a5 a pet action on a trigger layer (the possess bar over ZL): the pet bar's plain cooldown; in a fight (secret) the pet's own cast
      landing starts its learned length;
   a6 cost: twenty SPELL_UPDATE_COOLDOWNs in one moment resolve the 24 places ONCE (the list is cached);
   a7 no trace: no SetCVar / SetBinding / macro, nothing of Blizzard's called but reads, hudS untouched by it (no cooldown seconds in a key)
   a8 tcd2 THE BARE LAYER'S OWN SLOTS (issue 720: the bare D-pad with the DS toolbar off had only the 50 % dim in a fight): a slot there
      cooling -> n1 with the learned length in a fight, its GCD marked g, read the same way (nothing raised); none while the toolbar holds
      the D-pad, none for a place a fight spell covers (facecd's) or the game's fixed faces; a form's bar over that layer: its faces too
   a9 tcd2 A SPELL ONLY EVER CAST IN A FIGHT (Revenge, Overpower) has its length in the FIRST fight: every place's tooltip read before it -
      a few a look, by a timer of its own out of fights, each spell once, none in the fight (before: no length, so no sweep on them).
      The rules about when a count ends, and the In combat spells of every layer and form: tools/test_fight_cooldowns.py
B  nbar34, the top screen's trigger buttons:
   b1 no duration-object API on the client: a ZR button cooling in a fight takes tcd1's estimate on its own swipe (plain numbers only,
      route "est", not the dim), never a secret handed to SetCooldown;
   b2 a pet action takes its spell's duration object (route "dur"; it had no sweep at all);
   b3 an action slot whose action object is missing takes its spell's (route "dur", not the dim)
C  cb17, the tap-to-cast bar (the REAL TapPad + the cast-bar block under tools/wowstub.py): `castcd` for a player's macro (the spell it
   casts), a mount (its summon spell) and a pet's spell (the pet bar's plain read; in a fight its landing on the pet) as for a spell.
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_nintendo_bar as NBT          # noqa: E402
from wowstub import ADDONS, boot as wboot, docs  # noqa: E402

FAILS = []
PASSES = [0]


def chk(name, ok, got=''):
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        PASSES[0] += 1
    else:
        FAILS.append(name)


# ---------------------------------------------------------------- A / B: the stub game's extras
PRE = r'''
-- the GCD on every spell / action not cooling of its own (GCD_ON); secret times in a fight, as the real client
GCD_ON = false
local function gcdOver(t)
    if GCD_ON and not t.isActive then
        t.isActive, t.isOnGCD = true, true
        if COMBAT then t.startTime, t.duration = SECRET(), SECRET() else t.startTime, t.duration = NOW, 1.5 end
    end
    return t
end
local sc, ac = C_Spell.GetSpellCooldown, C_ActionBar.GetActionCooldown
C_Spell.GetSpellCooldown = function(id) return gcdOver(sc(id)) end
C_ActionBar.GetActionCooldown = function(s) return gcdOver(ac(s)) end
-- the pet bar (the possess bar's slots 121-128 are pet actions): Bite and friends; their cooldowns plain out of a fight only
PETCD = {}
function GetPetActionInfo(s) if s >= 121 and s <= 128 then return "Bite", 132278, false, false, true, true, 17253 + (s - 121), true, true end end
function GetPetActionCooldown(s)
    local c = PETCD[s]
    if not c then return 0, 0, 1 end
    if COMBAT then return SECRET(), SECRET(), 1 end
    return c[1], c[2], 1
end
function GetPetActionSlotUsable() return true end
SPELLS[17253] = { n = "Bite", i = 132278 }
RESOLVES = 0
'''


def fire(L, ev, *args):
    G = L.globals()
    for f in list(G.EVENTS[ev].values()) if G.EVENTS[ev] else []:
        h = f.onOnEvent
        if h is not None:
            h(f, ev, *args)


def trig(G):
    d = NBT.sent(G, "trigcd")
    return d[-1] if d else None


def kv(d, key):
    k = (d or {}).get("k") or {}
    return k.get(key)


def part_a():
    L = NBT.boot(pre=PRE)
    G = L.globals()
    WC = G.WowCompanion
    G.ROWS["uisw"](None, 35)                                             # the Nintendo bar on (the top-screen checks use it)
    # a1 out of a fight: Earth Shock (slot 25 = ZR's D-pad left) cooling 90 + 20, now 100
    fire(L, "SPELL_UPDATE_COOLDOWN")
    d = trig(G)
    e = kv(d, "rt1")
    chk("a1 out of a fight: `trigcd` has ZR's place 1 (Earth Shock, slot 25) with its plain length 20 s, 10 s left, not estimated",
        e is not None and abs(e["d"] - 20) < 1e-6 and abs(e["l"] - 10) < 1e-6 and not e.get("e") and not e.get("g"), d)
    chk("a1 the document's tag tcd2, and a layer without a cooldown has no place in it", d is not None and d.get("v") == "tcd2"
        and kv(d, "lt1") is None and kv(d, "rt2") is None, d and d.get("k"))
    # a2 a fight: the times secret
    G.COMBAT = True
    G.NOW = 111                                                         # the first one ran out at 110
    fire(L, "SPELL_UPDATE_COOLDOWN")
    e = kv(trig(G), "rt1")
    chk("a2 in a fight, a new cooldown read inside SPELL_UPDATE_COOLDOWN: the learned 20 s, estimated, from now",
        e is not None and abs(e["d"] - 20) < 1e-6 and e.get("e") is True and abs(e["l"] - 20) < 1e-6, trig(G))
    G.NOW = 140
    G.ACT[25].cd = False
    fire(L, "SPELL_UPDATE_COOLDOWN")
    chk("a2 ran out / not active: gone", kv(trig(G), "rt1") is None, trig(G))
    fire(L, "UNIT_SPELLCAST_SUCCEEDED", "player", "guid", 8042)
    e = kv(trig(G), "rt1")
    chk("a2 a cast of Earth Shock that lands starts its learned 20 s (estimated)", e is not None and e.get("e") is True
        and abs(e["d"] - 20) < 1e-6, trig(G))
    fire(L, "SPELL_UPDATE_COOLDOWN")
    chk("a2 ... and a 'not active' read a moment after the cast does not wipe it", kv(trig(G), "rt1") is not None, trig(G))
    chk("a2 no secret compared or computed (nothing raised), no error", G.RAISED == 0 and WC.hudErrors == 0, (G.RAISED, WC.hudLastError))
    # a3 the GCD in a fight
    G.GCD_ON = True
    G.NOW = 141
    fire(L, "SPELL_UPDATE_COOLDOWN")
    e = kv(trig(G), "lt1")
    chk("a3 the GCD in a fight on ZL's place 1 (Healing Wave): g, the GCD's length (1.5 s learned / default), estimated",
        e is not None and e.get("g") is True and abs(e["d"] - 1.5) < 1e-6, trig(G))
    G.GCD_ON = False
    G.NOW = 143
    fire(L, "SPELL_UPDATE_COOLDOWN")
    chk("a3 the GCD over: gone", kv(trig(G), "lt1") is None, trig(G))
    # a3b a fight edge is no trusted read (isOnGCD untrusted there): no new cooldown starts from it
    G.GCD_ON = True
    fire(L, "PLAYER_REGEN_DISABLED")
    chk("a3 a fight edge does not start one (isOnGCD is trusted only inside SPELL_UPDATE_COOLDOWN)", kv(trig(G), "lt1") is None, trig(G))
    G.GCD_ON = False
    # a4 ZL's In-combat spell (PadMap: Flame Shock over Rockbiter on ZL's 3), its length from PadMap's learned table
    G.WowCompanionSpellsDB = L.table_from({"faceCd": L.table_from({"Flame Shock": 12})})
    G.SPELLS[8050].cd = True
    WC.trigCd.list = None
    fire(L, "SPELL_UPDATE_COOLDOWN")
    e = kv(trig(G), "lt3")
    chk("a4 ZL's In-combat spell (Flame Shock): its own cooldown, 12 s from PadMap's learned table, estimated",
        e is not None and abs(e["d"] - 12) < 1e-6 and e.get("e") is True, trig(G))
    chk("a4 the place is the spell the press casts (8050), not the slot under it", WC.trigCd.list["lt3"].id == 8050
        and WC.trigCd.list["lt3"].k == "spell", WC.trigCd.list["lt3"].k)
    # b1 / b0: the top bar with the duration route here: Earth Shock's ZR button keeps "dur"
    G.RT = True
    WC.nbar.tick(0.06)
    s = NBT.shown(L)
    chk("b0 with the duration API: ZR's buttons keep the duration-object route (dur)", s[0]["route"] == "dur", [x["route"] for x in s])
    G.RT = False
    # a6 the cost
    G.NOW = 150
    WC.trigCd.list = None
    L.execute("local r = WowCompanion.nbar.resolve; WowCompanion.nbar.resolve = function(...) RESOLVES = RESOLVES + 1; return r(...) end")
    for _ in range(20):
        fire(L, "SPELL_UPDATE_COOLDOWN")
    chk("a6 twenty SPELL_UPDATE_COOLDOWNs in one moment: the 24 trigger places resolved once (24 looks, not 480)",
        G.RESOLVES == 24, G.RESOLVES)
    # a7 no trace
    chk("a7 no SetCVar / SetBinding / macro / override binding", len(G.SPY) == 0, list(G.SPY.values()))
    chk("a7 nothing of Blizzard's called but reads and SetAlpha", sorted(set(G.BLIZ.values())) == [], sorted(set(G.BLIZ.values())))
    hs = [x for x in NBT.sent(G, "full")]
    chk("a7 hudS carries no trigcd (its own document; no cooldown seconds in a key that drives anything secure)",
        all("trigcd" not in str(x) for x in hs))
    chk("a7 nothing raised in all of it", G.RAISED == 0 and WC.hudErrors == 0, (G.RAISED, WC.hudLastError))


def part_bare():
    # a8: a warrior's bare D-pad, the DS toolbar off (dpadState on = false): Revenge on Left (slot 1) cooling, an In combat spell on Up
    pre = PRE + """
DPAD_ON = false
SPELLS[6572] = { n = "Revenge", i = 132353 }
ACT[1] = { k = "spell", id = 6572, icon = 132353, cd = true, usable = false }
"""
    L = NBT.boot(pre=pre)
    G = L.globals()
    WC = G.WowCompanion
    fire(L, "SPELL_UPDATE_COOLDOWN")
    e = kv(trig(G), "n1")
    chk("a8 the bare D-pad's Left (Revenge, slot 1), out of a fight: n1, its plain 20 s, 10 left", e is not None
        and abs(e["d"] - 20) < 1e-6 and abs(e["l"] - 10) < 1e-6 and not e.get("e") and not e.get("g"), trig(G))
    G.COMBAT, G.NOW = True, 111                                         # (the first one ran out at 110)
    fire(L, "SPELL_UPDATE_COOLDOWN")
    e = kv(trig(G), "n1")
    chk("a8 in a fight, its times secret: the learned 20 s, estimated, from now", e is not None and abs(e["d"] - 20) < 1e-6
        and e.get("e") is True and abs(e["l"] - 20) < 1e-6 and not e.get("g"), trig(G))
    G.ACT[1].cd = False
    G.GCD_ON, G.NOW = True, 140
    fire(L, "SPELL_UPDATE_COOLDOWN")
    k = (trig(G) or {}).get("k") or {}
    chk("a8 the GCD alone: marked g", k.get("n1") is not None and k["n1"].get("g") is True, k)
    chk("a8 Up's In combat spell (PadMap: Lightning Bolt) is `facecd`'s, the fixed faces have none: only n1, n3, n4 of the bare layer",
        sorted(x for x in k if x.startswith("n")) == ["n1", "n3", "n4"], sorted(k))
    chk("a8 nothing raised, no error, no trace", G.RAISED == 0 and WC.hudErrors == 0 and len(G.SPY) == 0, (G.RAISED, WC.hudLastError))
    G.DPAD_ON = True                                                    # the toolbar holds the D-pad: its slots are neither drawn nor fired
    G.NOW = 141
    WC.trigCd.list = None
    fire(L, "SPELL_UPDATE_COOLDOWN")
    k = (trig(G) or {}).get("k") or {}
    chk("a8 the DS toolbar on: no bare place, the trigger layers' as before", not [x for x in k if x.startswith("n")] and "lt1" in k, sorted(k))
    # a form's bar over the bare layer (pages 2 / 3's Top): its eight buttons are real slots, the faces too
    L2 = NBT.boot(pre=pre + "OVERRIDE.stanceBar = 'topBar'\nACT[78].cd = true\n")
    fire(L2, "SPELL_UPDATE_COOLDOWN")
    k = (trig(L2.globals()) or {}).get("k") or {}
    chk("a8 a form's bar over the bare layer: its face's own slot (78 on Y) too", "n6" in k and abs(k["n6"]["d"] - 20) < 1e-6 and "n1" not in k, sorted(k))


def part_first_fight():
    # a9: Revenge on the bare D-pad's Left (slot 1) and on ZR's Up (slot 26), never cast out of a fight. Its tooltip says "5 sec cooldown";
    # in a fight a tooltip is a secret (a read of one would raise)
    pre = PRE + """
DPAD_ON = false
SPELLS[6572] = { n = "Revenge", i = 132353 }
ACT[1] = { k = "spell", id = 6572, icon = 132353, usable = false }
ACT[26] = { k = "spell", id = 6572, icon = 132353, usable = false }
SPELL_RECAST_TIME_SEC, SPELL_RECAST_TIME_MIN = "%.3g sec cooldown", "%.3g min cooldown"
ASKED, ASKED_N = {}, 0
C_TooltipInfo = { GetSpellByID = function(id)
    ASKED[id], ASKED_N = (ASKED[id] or 0) + 1, ASKED_N + 1
    if COMBAT or TIPHID then return { lines = { { leftText = "?" }, { leftText = SECRET() } } } end
    if TIPNEW then return { lines = { { leftText = "?" } } } end
    return { lines = { { leftText = SPELLS[id] and SPELLS[id].n or "?" },
                       { leftText = "Instant", rightText = id == 6572 and "5 sec cooldown" or nil } } }
end }
"""
    L = NBT.boot(pre=pre)
    G = L.globals()
    WC = G.WowCompanion
    most, was = 0, G.ASKED_N
    for i in range(12):                                                 # the looks before the first fight (every cooldown event)
        G.NOW = 100 + i
        fire(L, "SPELL_UPDATE_COOLDOWN")
        most, was = max(most, G.ASKED_N - was), G.ASKED_N
    asked = dict(G.ASKED)
    chk("a9 out of a fight: every place's tooltip read, each spell once, at most 4 a look", asked.get(6572) == 1
        and set(asked.values()) == {1} and len(asked) >= 5 and 1 <= most <= 4, (most, asked))
    # the first fight: the GCD first, its own cooldown a moment later (as the game says them)
    fire(L, "PLAYER_REGEN_DISABLED")
    n = G.ASKED_N
    G.COMBAT, G.GCD_ON, G.NOW = True, True, 120
    fire(L, "SPELL_UPDATE_COOLDOWN")
    G.ACT[1].cd, G.ACT[26].cd, G.NOW = True, True, 120.2
    fire(L, "SPELL_UPDATE_COOLDOWN")
    d = trig(G)
    ok = lambda e: e is not None and abs(e["d"] - 5) < 1e-6 and abs(e["l"] - 4.8) < 1e-6 and e.get("e") is True and not e.get("g")
    chk("a9 its first cooldown, in the first fight: the tooltip's 5 s on the bare D-pad's own slot, counted from the GCD's start", ok(kv(d, "n1")),
        kv(d, "n1"))
    chk("a9 ... and on ZR's own slot", ok(kv(d, "rt2")), kv(d, "rt2"))
    G.NOW = 126
    G.ACT[1].cd, G.ACT[26].cd = False, False
    fire(L, "SPELL_UPDATE_COOLDOWN")
    fire(L, "UNIT_SPELLCAST_SUCCEEDED", "player", "guid", 6572)
    chk("a9 the next cast landing starts it too", kv(trig(G), "n1") is not None and abs(kv(trig(G), "n1")["d"] - 5) < 1e-6, trig(G))
    chk("a9 no tooltip asked for in the fight, nothing raised, no error, no trace", G.ASKED_N == n and G.RAISED == 0 and WC.hudErrors == 0
        and len(G.SPY) == 0, (G.ASKED_N - n, G.RAISED, WC.hudLastError))
    # no cooldown event before the first fight: a timer reads them, at most 4 each time, and none is left for the fight's first frame
    L2 = NBT.boot(pre=pre)
    G2 = L2.globals()

    def timers(lua, g):
        fns = list(g.TIMERS.values())
        lua.execute("TIMERS = {}")
        for f in fns:
            f()
    fire(L2, "PLAYER_ENTERING_WORLD")
    most, was = G2.ASKED_N, G2.ASKED_N
    for i in range(12):
        timers(L2, G2)
        most, was = max(most, G2.ASKED_N - was), G2.ASKED_N
    chk("a9 with no cooldown event at all: read by a timer, at most 4 at a time", G2.ASKED[6572] == 1 and 1 <= most <= 4, (most, dict(G2.ASKED)))
    n2 = G2.ASKED_N
    fire(L2, "PLAYER_REGEN_DISABLED")
    chk("a9 nothing is left for the fight's first frame", G2.ASKED_N == n2, G2.ASKED_N - n2)
    G2.COMBAT, G2.NOW = True, 120
    G2.ACT[1].cd = True
    fire(L2, "SPELL_UPDATE_COOLDOWN")
    chk("a9 ... and the first fight has its length", kv(trig(G2), "n1") is not None
        and abs(kv(trig(G2), "n1")["d"] - 5) < 1e-6, trig(G2))
    # a talent learned: asked again (out of a fight only)
    fire(L2, "SPELLS_CHANGED")
    G2.COMBAT, G2.ACT[1].cd = False, False
    for i in range(24):
        G2.NOW = 200 + i
        if i == 12:
            chk("a9 the spells changed in a fight: nothing asked again", G2.ASKED[6572] == 1, G2.ASKED[6572])
            fire(L2, "SPELLS_CHANGED")
        timers(L2, G2)
    chk("a9 ... out of one: its length asked for again, once", G2.ASKED[6572] == 2, G2.ASKED[6572])
    # a tooltip not loaded yet (its name alone) or not readable just now is no "it has none": asked again after 30 s
    for flag in ("TIPNEW", "TIPHID"):
        L3 = NBT.boot(pre=pre + flag + " = true\n")
        G3 = L3.globals()
        for i in range(12):
            G3.NOW = 100 + i
            fire(L3, "SPELL_UPDATE_COOLDOWN")
        first = G3.ASKED[6572]
        G3[flag] = None
        for i in range(12):
            G3.NOW = 140 + i
            fire(L3, "SPELL_UPDATE_COOLDOWN")
        chk("a9 a tooltip %s: asked again after 30 s, its 5 s then" % ("not loaded yet" if flag == "TIPNEW" else "not readable now"),
            first == 1 and G3.ASKED[6572] == 2 and G3.WowCompanion.trigCd.tips[6572] == 5 and G3.RAISED == 0,
            (first, G3.ASKED[6572], G3.WowCompanion.trigCd.tips[6572], G3.RAISED))


def part_pet():
    L = NBT.boot(pre=PRE + "\nOVERRIDE.possessBar = 'leftBar'\nPETCD[121] = { 95, 10 }\nSPELLS[17253].cd = true\n")
    G = L.globals()
    WC = G.WowCompanion
    G.ROWS["uisw"](None, 35)
    fire(L, "PET_BAR_UPDATE_COOLDOWN")
    e = kv(trig(G), "lt1")
    chk("a5 a pet action on ZL (the possess bar over it): the pet bar's plain cooldown, 10 s, 5 left", e is not None
        and abs(e["d"] - 10) < 1e-6 and abs(e["l"] - 5) < 1e-6 and not e.get("e"), trig(G))
    G.LT = True
    WC.nbar.tick(0.06)
    s = NBT.shown(L)
    chk("b2 the top bar: the pet action takes its spell's duration object (Bite, 17253; it had no sweep)",
        s[0]["route"] == "dur" and s[0]["dur"] is not None and s[0]["dur"]["id"] == 17253, (s[0]["route"], s[0]["dur"]))
    G.LT = False
    G.COMBAT = True
    G.NOW = 120
    fire(L, "SPELL_UPDATE_COOLDOWN")
    chk("a5 in a fight (the pet's times secret, the old one run out): nothing guessed", kv(trig(G), "lt1") is None, trig(G))
    fire(L, "UNIT_SPELLCAST_SUCCEEDED", "pet", "guid", 17253)
    e = kv(trig(G), "lt1")
    chk("a5 the pet's own Bite landing starts its learned 10 s (estimated)", e is not None and e.get("e") is True
        and abs(e["d"] - 10) < 1e-6, trig(G))
    fire(L, "UNIT_SPELLCAST_SUCCEEDED", "player", "guid", 17253)
    chk("a5 nothing raised", G.RAISED == 0 and WC.hudErrors == 0, (G.RAISED, WC.hudLastError))


def part_top():
    # b1 no duration route on this client: the estimate
    L = NBT.boot(dur=False, pre=PRE)
    G = L.globals()
    WC = G.WowCompanion
    G.ROWS["uisw"](None, 35)
    fire(L, "SPELL_UPDATE_COOLDOWN")                                    # learned out of the fight: 20 s
    G.COMBAT = True
    G.NOW = 111
    fire(L, "SPELL_UPDATE_COOLDOWN")
    G.RT = True
    WC.nbar.tick(0.06)
    s = NBT.shown(L)
    b = L.eval("WowCompanion.nbar.f.btn[1]")
    chk("b1 no duration API, in a fight: ZR's Earth Shock takes tcd1's estimate on its own swipe (route est, not the dim)",
        s[0]["route"] == "est" and s[0]["dim"] is False, (s[0]["route"], s[0]["dim"]))
    chk("b1 ... our plain numbers on SetCooldown (the estimate's start), never a secret", b.cd.cdStart == 111
        and (G.SECRETSET or 0) == 0 and G.RAISED == 0, (b.cd.cdStart, G.SECRETSET, G.RAISED))
    chk("b1 a ZR button not cooling: no estimate, no dim", s[1]["route"] == "dim" and s[1]["dim"] is False, (s[1]["route"], s[1]["dim"]))
    n0 = b.cd.cdStart
    L.execute("SETS = 0; local f = WowCompanion.nbar.f.btn[1].cd; local o = f.SetCooldown; f.SetCooldown = function(...) SETS = SETS + 1; return o(...) end")
    for _ in range(5):
        WC.nbar.refresh()
    chk("b1 set once per estimate (the 0.2 s redraws do not set it again)", G.SETS == 0 and b.cd.cdStart == n0, G.SETS)
    G.RT = False
    WC.nbar.tick(0.06)
    s = NBT.shown(L)
    chk("b1 the bare layer is unchanged (its own route, no tcd1 place)", s[0]["route"] in ("dim", None), s[0]["route"])
    # b3 the action object missing, the spell's there
    L2 = NBT.boot(pre=PRE + "\nC_ActionBar.GetActionCooldownDuration = nil\n")
    G2 = L2.globals()
    G2.ROWS["uisw"](None, 35)
    G2.RT = True
    G2.COMBAT = True
    G2.WowCompanion.nbar.tick(0.06)
    s = NBT.shown(L2)
    chk("b3 no action duration object: a spell slot takes its spell's (route dur, the spell's object)",
        s[0]["route"] == "dur" and s[0]["dur"] is not None and s[0]["dur"]["dur"] == "spell" and s[0]["dur"]["id"] == 8042,
        (s[0]["route"], s[0]["dur"]))


# ---------------------------------------------------------------- C: the tap-to-cast bar
AB = open(os.path.join(ADDONS, "WowCompanion", "ActionBar.lua"), encoding="utf-8").read()
BLOCK = re.search(r'-- CASTBAR-BEGIN[^\n]*\n(.*?)-- CASTBAR-END', AB, re.S).group(1)
CPRE = r'''
CD = {}
C_Spell.GetSpellCooldown = function(id) return CD[id] or { isActive = false, isOnGCD = false } end
function GetMacroIndexByName(n) if n == "Boom" then return 5 end return 0 end
function GetMacroSpell(i) if i == 5 then return 8042 end return nil end
C_MountJournal = { GetMountInfoByID = function(id) if id == 7 then return "Brown Horse", 458, 132261 end end }
PETCD = nil
function GetPetActionInfo(s) if s == 4 then return "Bite", 132278, false, false, true, true, 17253 end return nil end
function GetPetActionCooldown(s)
    if s ~= 4 or not PETCD then return 0, 0, 1 end
    if COMBAT then return SECRETV, SECRETV, 1 end
    return PETCD[1], PETCD[2], 1
end
WowCompanionSpellsDB = { castBar = { ["Korvash-Realm"] = { [1] = { k = "macro", n = "Boom" }, [2] = { k = "mount", id = 7 },
                                                            [3] = { k = "spell", id = 17253 }, [4] = { k = "spell", id = 403 },
                                                            [5] = { k = "command", key = "DSMAP" } } } }
'''


def part_c():
    L = wboot(["safety", "tappad"], pre=CPRE)
    L.execute('WowCompanion.spellsPetName = function(id) if id == 17253 then return "Bite" end end')
    load = L.eval('function(src) local f, e = loadstring("local WC = _G.WowCompanion\\n" .. src, "@ActionBar.lua#castbar"); '
                  'if not f then error(e) end; return f end')
    load(BLOCK)()
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); WowCompanion.pad.layout(); runTimers(NOW + 5)')

    def last():
        d = docs(L, 0, "castcd")
        return d[-1] if d else {}

    L.execute('CD[8042] = { isActive = true, isOnGCD = false, duration = 6, startTime = NOW }; '
              'CD[458] = { isActive = true, isOnGCD = true, duration = 1.5, startTime = NOW }; PETCD = { NOW, 10 }; '
              'fire("SPELL_UPDATE_COOLDOWN")')
    k = last().get("k") or {}
    chk("c1 a player's macro on the bar: the spell it casts now (Earth Shock), 6 s", "1" in k and abs(k["1"]["d"] - 6) < 1e-6, k)
    chk("c2 a mount: its summon spell's GCD", "2" in k and k["2"].get("g") is True, k)
    chk("c3 a pet's spell: the pet bar's plain cooldown, 10 s", "3" in k and abs(k["3"]["d"] - 10) < 1e-6 and not k["3"].get("e"), k)
    chk("c4 a spell with nothing running and a command: no entry", "4" not in k and "5" not in k, k)
    L.execute('NOW = NOW + 11; CD = {}; PETCD = nil; fire("SPELL_UPDATE_COOLDOWN")')
    chk("c5 all run out: nothing", not last().get("k"), last())
    L.execute('COMBAT = true; PETCD = { NOW, 10 }; fire("PET_BAR_UPDATE_COOLDOWN")')
    chk("c6 in a fight the pet's times are secret: nothing guessed", "3" not in (last().get("k") or {}), last())
    L.execute('fire("UNIT_SPELLCAST_SUCCEEDED", "pet", "guid", 17253)')
    k = last().get("k") or {}
    chk("c6 the pet's Bite landing: its learned 10 s, estimated", "3" in k and k["3"].get("e") is True and abs(k["3"]["d"] - 10) < 1e-6, k)
    chk("c7 no error, no secret compared, no trace", len(L.eval('ERRS')) == 0 and len(L.eval('SPY')) == 0,
        (list(L.eval('ERRS').values()), list(L.eval('SPY').values())))
    chk("c8 the cast bar's tag cb18 (cb17 noted)", 'local CBV = "cb24"' in BLOCK and "cb17 EVERY KIND" in BLOCK)


def render_top(out):
    """--shots DIR: the top screen's ZR row in a fight on a client without duration objects (a schematic, as test_nintendo_bar's
    renders): Earth Shock on tcd1's estimate (the swipe's share left), the others at rest"""
    from PIL import Image, ImageDraw
    L = NBT.boot(dur=False, pre=PRE)
    G = L.globals()
    WC = G.WowCompanion
    G.ROWS["uisw"](None, 35)
    fire(L, "SPELL_UPDATE_COOLDOWN")
    G.COMBAT, G.NOW = True, 111
    fire(L, "SPELL_UPDATE_COOLDOWN")
    G.NOW, G.RT = 119, True
    WC.nbar.tick(0.06)
    f = WC.nbar.f
    B = 46
    img = Image.new("RGB", (620, 200), (34, 44, 38))
    d = ImageDraw.Draw(img)
    d.text((10, 8), "top screen, ZR held in a fight, no duration objects: Earth Shock on the estimate (8 of 20 s gone)", fill=(255, 230, 160))
    for p in range(1, 9):
        b = f.btn[p]
        sh = WC.nbar.shown[p]
        x0 = 20 + (p - 1) * 72
        y0 = 70
        d.rectangle([x0, y0, x0 + B, y0 + B], fill=(10, 10, 10), outline=(150, 120, 60), width=2)
        if b.icon.shown:
            seed = hash(str(sh.icon)) & 0xffffff
            d.rectangle([x0 + 3, y0 + 3, x0 + B - 3, y0 + B - 3], fill=((seed >> 16) % 150 + 60, (seed >> 8) % 150 + 60, seed % 150 + 60))
        if sh.route == "est":
            c = WC.trigCd.cur["rt%d" % p]
            left = (c.t0 + c.d - G.NOW) / c.d
            d.pieslice([x0 + 3, y0 + 3, x0 + B - 3, y0 + B - 3], -90 + 360 * (1 - left), 270, fill=(0, 0, 0))
            d.text((x0 + 12, y0 + 16), "%d" % round(c.t0 + c.d - G.NOW), fill=(255, 255, 255))
        if b.dim.shown:
            d.rectangle([x0 + 3, y0 + 3, x0 + B - 3, y0 + B - 3], fill=(20, 20, 20))
        d.text((x0, y0 + B + 6), str(sh.route), fill=(220, 220, 220))
    os.makedirs(out, exist_ok=True)
    img.save(os.path.join(out, "top_zr_estimate.png"))


def main():
    if "--shots" in sys.argv:
        render_top(sys.argv[sys.argv.index("--shots") + 1])
    for part in (part_a, part_bare, part_first_fight, part_pet, part_top, part_c):
        try:
            part()
        except Exception as ex:                                         # (an add-on without tcd1 / cb17 has no WC.trigCd to look at)
            chk("%s ran to its end" % part.__name__, False, repr(ex)[:160])
    print("%d passed, %d failed" % (PASSES[0], len(FAILS)))
    sys.exit(1 if FAILS else 0)


if __name__ == "__main__":
    main()

"""THE PC AFTER A STREAM (Safety dr2), the REAL add-on files under tools/wowstub.py's STRICT game.

A player streamed WoW from the PC, ended the stream and played on at the PC without a /reload: vendor, mail and room windows stayed
invisible, the buttons stayed ours. Now the add-ons hear that the handheld has gone (DS Forever Desktop's click, "pnav" 38, 37, 17) or
miss Desktop's word (38, 37, 16, every few minutes) for WC.drive.LEASE_S, and give the game back.

  A. the goodbye: every window seen, every binding let go, the hidden game frames back, no room holds or takes again; answered on the wire;
     nothing of this character's kept set is forgotten;
  B. what the PC's player opens afterwards is seen - an NPC window, a loot window in a fight, a room's window;
  C. awake again: the app's one restore tap: the same bindings, the switches back, windows dark - twice over;
  D. in a fight it waits for the end and breaks no lockdown; the handheld back meanwhile = no goodbye;
  E. a broken connection with a dead Desktop: the lease, not before its time, never in a fight; the restore tap wakes them all the same;
  F. no false alarm: an hour of quiet play with Desktop's word, an hour on the handheld itself (nobody says it), a word lost now and
     then, a standstill of half an hour, a press a moment ago;
  G. half a word (17 alone, or 38 long before) says nothing; a plain PC session's goodbye is answered and changes nothing;
  H. idle, the add-ons send no more than before the hello (the router's look sent the padmap again and again).

    python -B tools/test_stream_goodbye.py
"""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
# the world, the nine rooms and the app's own taps for them: test_room_first_open_world.py's, up to its first case
_src = open(os.path.join(HERE, "test_room_first_open_world.py"), encoding="utf-8").read()
exec(compile(_src[_src.index('"""\n', 10) + 4:_src.index("bad = {}\n")], "rooms", "exec"))
from wowstub import nsent   # noqa: E402

for k, f in (("actionbar", "ActionBar.lua"), ("trail", "Trail.lua"), ("chat", "Chat.lua")):       # (the HUD's hide, the nameplates)
    F[k] = os.path.join(ADDONS, "WowCompanion", f)
    SRC[k] = open(F[k], encoding="utf-8").read()
    ADDON_OF[k] = "WowCompanion"
FILES = ("safety", "tappad", "actionbar", "trail", "chat") + FILES[2:]

GAMEFR = ("PlayerFrame", "TargetFrame", "PartyFrame", "BuffFrame", "MainStatusTrackingBarContainer", "MinimapCluster", "GamepadMainActionBarFrame")
# (the game's cast bar has its alpha from the game's own next cast: Hub's cbApply)
FRAMES = "\n".join('mkwin("%s", true)' % f for f in GAMEFR + ("PlayerCastingBarFrame",))
TIME = r"""
-- [secs] of play: the timers, and the tickers a real client runs (the lease's 30 s one last); [each](t) before every half minute
function play(secs, each)
    local n = math.floor(secs / 30 + 0.5)
    for i = 1, n do
        if each then each(i * 30) end
        advance(30); tick(0.1); tick(0.5); tick(1); tick(30)
    end
end
"""


def binds(L):
    s = L.eval('(function() local t = {} for k, v in pairs(BIND) do t[#t + 1] = k .. "=" .. v end table.sort(t); return table.concat(t, "\\n") end)()')
    return dict(x.split("=", 1) for x in s.split("\n") if x)


def alpha(L, f):
    return L.eval('function(n) return _G[n]._alpha or 1 end')(f)


def idle(L):
    return L.eval('WowCompanion.driven') is False


def word(L, col, wait=0.05):
    tap(L, "pnav", 38, 0.12)
    tap(L, "pnav", 37, 0.12)
    return tap(L, "pnav", col, wait)


def bye(L):
    word(L, 17)
    L.execute('advance(3); tick(0.1); tick(1); advance(0.5)')


def session(room=None):
    """the app here: the hello, the mode, the frames it hides, all by its own taps; [room] open"""
    L = ready(room, more=FRAMES)
    L.execute(TIME)
    for col in (1, 3, 11):                                                # the player, target and party frames hidden ("uisw")
        tap(L, "uisw", col, 0.2)
    tap(L, "ui", 33, 0.2)                                                 # the game's cast bar hidden
    tap(L, "ui", 1 + 2 + 8 + 16, 0.2)                                       # the minimap, the HUD, the chat, the game's windows
    L.execute('advance(3); tick(0.1); tick(1); advance(1)')
    return L


HID = ("PlayerFrame", "TargetFrame", "PartyFrame", "BuffFrame", "MainStatusTrackingBarContainer")

# ---------------------------------------------------------------- A / B / C
L = session()
ref = binds(L)
check(len(ref) > 10, "A: the session holds bindings", sorted(ref))
check([f for f in HID if alpha(L, f) != 0] == [], "A: the app's switches hide the game's frames", [(f, alpha(L, f)) for f in HID])
L.execute(OVER["gossip"][0] + '; advance(1)')
check(L.eval('drawn')("GossipFrame") == "dark" and holder(L) == "npc", "A: an NPC window is dark and ours", (L.eval('drawn')("GossipFrame"), holder(L)))
kept = L.eval('(function() local n = 0; for _, c in pairs(WowCompanionDB.hubSw) do for _ in pairs(c) do n = n + 1 end end return n end)()')
n0 = nsent(L)
bye(L)
check(idle(L) and L.eval('WowCompanion.gone') is True, "A: idle after the goodbye")
d = [x for x in docs(L, n0, "drive")]
check(len(d) == 1 and d[0]["on"] is False and d[0]["bye"] == 1 and d[0]["via"] == "desktop" and "pad" in d[0], "A: said once on the wire", d)
check(L.eval('drawn')("GossipFrame") == "DRAWN" and holder(L) is None, "A: the NPC window is seen, nobody holds", (L.eval('drawn')("GossipFrame"), holder(L)))
check(binds(L) == {}, "A: every binding let go", sorted(binds(L)))
check([f for f in GAMEFR if alpha(L, f) == 0] == [], "A: every game frame is seen", [(f, alpha(L, f)) for f in GAMEFR])
check(L.eval('(function() local n = 0; for _, c in pairs(WowCompanionDB.hubSw) do for _ in pairs(c) do n = n + 1 end end return n end)()') == kept
      and proof(L) == KEPT, "A: the kept switches and the kept proof stay", proof(L))
h = last(L, "hub")["hub"]
check(h["rst"]["n"] == 0 and not h["sw"]["set"] and not h["cb"]["hidden"] and len(h["els"]) == 4
      and not any(e["hidden"] for e in h["els"]), "A: the hub document reads as at a load", (h["rst"], h["sw"]["set"], h["els"]))
L.execute('play(300)')
check(binds(L) == {} and holder(L) is None and [f for f in GAMEFR if alpha(L, f) == 0] == [], "A: ... and five minutes later", (sorted(binds(L)), holder(L)))
L.execute(OVER["gossip"][1] + '; advance(1); ' + OVER["gossip"][0] + '; advance(2); tick(1)')
check(L.eval('drawn')("GossipFrame") == "DRAWN" and holder(L) is None, "B: the next NPC window is seen")
L.execute(OVER["gossip"][1] + '; advance(1); fire("PLAYER_REGEN_DISABLED"); COMBAT = true; ' + OVER["loot"][0] + '; advance(1); tick(1)')
check(L.eval('drawn')("LootFrame") == "DRAWN", "B: a loot window in a fight is seen")
check(binds(L) == {}, "B: a fight binds nothing", sorted(binds(L)))
L.execute(OVER["loot"][1] + '; COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(3); tick(1)')
check(binds(L) == {}, "B: nor does its end", sorted(binds(L)))
L.execute('CharacterMicroButton:Click(); advance(2); tick(1)') if L.eval('CharacterMicroButton.Click ~= nil') else None
L.execute('CharacterFrame:Show(); advance(2); tick(1)')
check(L.eval('drawn')("CharacterFrame") == "DRAWN" and holder(L) is None, "B: a room's window is seen, no room takes it")
L.execute('CharacterFrame:Hide(); advance(1)')
for turn in (1, 2):
    check(tap(L, "ui", 34, 0.1) is True, "C%d: the restore cell is there" % turn)
    L.execute('advance(5); tick(0.1); tick(1); advance(1)')
    b = binds(L)
    check(not idle(L) and b == ref, "C%d: awake, the same bindings" % turn, {"missing": sorted(set(ref) - set(b)), "extra": sorted(set(b) - set(ref))})
    check([f for f in HID if alpha(L, f) != 0] == [], "C%d: the character's switches are back" % turn, [(f, alpha(L, f)) for f in HID])
    L.execute(OVER["gossip"][0] + '; advance(1)')
    check(L.eval('drawn')("GossipFrame") == "dark" and holder(L) == "npc", "C%d: an NPC window is dark again" % turn, holder(L))
    L.execute(OVER["gossip"][1] + '; advance(1)')
    check(opened(L, "character") == "dark" and holder(L) is not None, "C%d: so is a room's" % turn, holder(L))
    bye(L)
    check(L.eval('drawn')("CharacterFrame") == "DRAWN" and holder(L) is None and binds(L) == {}, "C%d: the next goodbye, a room open: seen" % turn, (holder(L), sorted(binds(L))))
    L.execute('CharacterFrame:Hide(); advance(1)')
check(clean(L) == {}, "A - C: no lockdown breach, no Lua error", clean(L))

# every room, open and holding as the handheld goes
left = {}
for room in sorted(WIN):
    L = session(room)
    held = holder(L)
    bye(L)
    L.execute('play(60)')
    if held is None or look(L, room) == "dark" or holder(L) is not None or binds(L) != {} or clean(L):
        left[room] = (held, look(L, room), holder(L), sorted(binds(L)), clean(L))
check(left == {}, "A: each of the nine rooms: its window seen, the controller the game's, nobody takes again", left)

# ---------------------------------------------------------------- D. a fight
L = session()
ref = binds(L)
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(1)')
n0 = nsent(L)
bye(L)
d = docs(L, n0, "drive")
check(not idle(L) and len(d) == 1 and d[0]["bye"] == 1 and d[0]["wait"] is True, "D: a fight: heard, and it waits", d)
L.execute('play(120); COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(3); tick(0.1); tick(1)')
check(idle(L) and binds(L) == {}, "D: the fight's end gives the game back", sorted(binds(L)))
check(clean(L) == {}, "D: no lockdown breach", clean(L))
for how, col in (("the restore tap", None), ("Desktop's word", 16)):
    L = session()
    L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(1)')
    bye(L)
    word(L, col) if col else tap(L, "ui", 34)
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(5); tick(1)')
    check(not idle(L) and binds(L) == ref, "D: %s meanwhile: no goodbye" % how, sorted(set(ref) - set(binds(L))))

# ---------------------------------------------------------------- E. the lease
L = session()
word(L, 16)
L.execute('play(19 * 60)')
check(not idle(L), "E: 19 minutes without Desktop's word: still here")
L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; play(5 * 60)')
check(clean(L) == {} and not idle(L), "E: never in a fight", clean(L))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(3); play(60)')
check(idle(L) and L.eval('WowCompanion.drive.via') == "lease" and binds(L) == {}, "E: then the game is given back", L.eval('WowCompanion.drive.via'))
tap(L, "ui", 34)
L.execute('advance(5); tick(1); play(3600)')
check(not idle(L) and binds(L) == ref, "E: the app's restore wakes them; an old lease is not still running")

# ---------------------------------------------------------------- F. no false alarm
L = session()
word(L, 16)
L.globals().say = lambda t: word(L, 16) if int(t) % 240 == 0 else None
L.execute('play(3600, say)')
check(not idle(L) and binds(L) == ref, "F: an hour of quiet play with Desktop's word")
L.globals().say = lambda t: word(L, 16) if int(t) % 960 == 0 else None
L.execute('play(3600, say)')
check(not idle(L), "F: three words of four lost")
word(L, 16)
L.execute('NOW = NOW + 1800; advance(1); tick(30); advance(30); tick(30)')
check(not idle(L), "F: the game stood still for half an hour")
L.execute('play(18 * 60)')
L.execute('for _ = 1, 10 do advance(30); hwTap("qpick", 0); advance(5); tick(30) end')
check(not idle(L), "F: a press of ours a moment ago keeps it")
# a player who is away: Desktop's click would keep them from the game's own AFK, so Desktop is told and the lease waits
L = session()
word(L, 16)
n0 = nsent(L)
L.execute('AWAY = true; UnitIsAFK = function() return AWAY end; play(3600)')
d = docs(L, n0, "drive")
check(not idle(L) and [x.get("away") for x in d] == [1] and d[0]["on"] is True, "F: an hour away without a word: said once, no goodbye", d)
L.execute('AWAY = false; play(19 * 60)')
check(not idle(L) and [x.get("away") for x in docs(L, n0, "drive")] == [1, 0], "F: back: said, and the lease counts from there")
L.execute('play(120)')
check(idle(L), "F: ... to its end")
L = session()
L.execute('play(2 * 3600)')
check(not idle(L) and binds(L) == ref, "F: two hours on the handheld itself: no lease there")

# ---------------------------------------------------------------- G. half a word; a plain PC session
L = session()
tap(L, "pnav", 17, 3)
tap(L, "pnav", 38, 5)
tap(L, "pnav", 17, 3)
check(not idle(L), "G: 17 alone, or long after its 38, says nothing")
# Polestar's Load (38, 12, 17, ...) and Back (38, 12, 16, ...) with the 12 lost
for frame in ((38, 17, 20, 5, 0, 3, 9), (38, 16, 20, 5, 5)):
    for col in frame:
        tap(L, "pnav", col, 0.12)
L.execute('play(1800)')
check(not idle(L) and L.eval('WowCompanion.drive.ticker') is None, "G: a Polestar command that lost its 12 is no goodbye and arms no lease")
L = world(kept=KEPT, driven=False)
L.execute(MORE)
n0 = nsent(L)
word(L, 16)
word(L, 17)
d = docs(L, n0, "drive")
check(idle(L) and L.eval('WowCompanion.gone') is None and L.eval('WowCompanion.drive.ticker') is None and len(d) == 1 and d[0]["bye"] == 1 and d[0]["on"] is False,
      "G: a plain PC session: answered, nothing else", d)

# ---------------------------------------------------------------- H. idle is quiet
L.execute(TIME)
n0 = len(docs(L, 0, "padmap"))
L.execute('for _ = 1, 60 do advance(1); tick(0.1); tick(0.5); tick(1) end')
n1 = len(docs(L, 0, "padmap"))
check(n1 - n0 <= 1, "H: a plain PC session: the padmap is not sent every second", n1 - n0)

print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

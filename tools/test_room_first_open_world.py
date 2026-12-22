"""THE FIRST ROOM AFTER A LOGIN STAYS OFF THE TOP SCREEN (Interact i203), end to end: the REAL add-on files under tools/wowstub.py's STRICT game.

The user: "Why is tapping on rooms also opening it up top?", "It seems to open it up top on the first tap?" (2026-12-18), "did you fix the
top menus opening when touching the bottom buttons bug?" (2026-12-22).

Every room opens the game's own window behind it (the user's pick, 2026-10-01) and the capture makes that window invisible - but only once
the proof "the add-on hears the controller" is there. After each login it came with the app's `trust` tap, 15 - 30 s late (October's logs):
a room opened before it put the game's window on the top screen, for the whole visit. Nine rooms, each opened by the app's own taps:

  1. the trust there before the tap: never drawn (as it was);
  2. the quest log's map / the social window made by the game only at this first open: never drawn (they were);
  3. the trust after the tap: the open window goes dark at once (it stayed);
  4. the proof is kept in WowCompanionDB.capProof - from the app's trust and from a press heard - and the next login has it from the
     session's hello on: never drawn at the first tap, no trust tap needed; tapped before the hello, dark at the hello;
  5. a plain PC session (no hello) with a kept proof: nothing is ever hidden, whatever the player opens;
  6. another game build's proof counts for nothing; the watchdog's distrust writes "-" (a removed entry would come back from the game's
     file: SvKeep.fold), a later press of that session does not take it back, and the next login hides nothing until a press is heard;
  7. a button held while a fight ends (its release alone reaches our binding) no longer drops the trust: the window came back on the top
     screen and the next login started without the proof; a press the frame misses still does, as it goes down;
  8. no lockdown breach, no spied call, no Lua error.

    python -B tools/test_room_first_open_world.py          (INTERACT_LUA=<i202's file>: the breakage)
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, ADDON_OF, F, SRC, boot_world

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


for k, (d, f) in {"bags": ("WowCompanion", "Bags.lua"), "spellsroom": ("WowCompanionSpells", "Spells.lua"),
                  "prof": ("WowCompanionProfessions", "Professions.lua"), "social": ("WowCompanionSocial", "Social.lua"),
                  "gf": ("WowCompanionGroupFinder", "GroupFinder.lua"), "cal": ("WowCompanionCalendar", "Calendar.lua"),
                  "auras": ("WowCompanionCharacter", "Auras.lua"), "char": ("WowCompanionCharacter", "Character.lua")}.items():
    F[k] = os.path.join(ADDONS, d, f)
    SRC[k] = open(F[k], encoding="utf-8").read()
    ADDON_OF[k] = d
if os.environ.get("INTERACT_LUA"):
    SRC["interact"] = open(os.environ["INTERACT_LUA"], encoding="utf-8").read()
FILES = ("safety", "tappad", "bags", "maproom", "cal", "char", "auras", "gf", "quests", "hub", "interact", "dialogs", "prof", "social",
         "spellsroom", "book", "padmap", "padtabctl")
LOGIN = "".join('fire("ADDON_LOADED", "%s"); ' % a for a in sorted(set(ADDON_OF[k] for k in FILES))) + \
    ('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10); fire("BAG_UPDATE_DELAYED"); runTimers(NOW + 5)')

# the game's own buttons: each opens or closes its window in one call; a LATE window is made by its first open (its add-on loads inside that
# call: ADDON_LOADED, then the show), until then the game has no such thing (the stub's _G answers a table for any unknown name: false)
PRE = r'''
mkwin("LootFrame", false); mkwin("StaticPopup1", false)
CreateFrame("Frame", "GamepadPersistentInputLegend", UIParent); CreateFrame("Frame", "GameTooltip", UIParent)
function GetBuildInfo() return "1.60.1", rawget(_G, "BUILD") or "70245", "x", 16001 end
function Frame:SetPropagateKeyboardInput(on) self._prop = on and true or false end
for w in pairs(LATE) do rawset(_G, w, false); rawset(_G, w .. "CloseButton", false) end
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
C_Container = fallback({ GetContainerNumSlots = function(b) if b == 0 then return 16 end return 0 end,
    GetContainerNumFreeSlots = function() return 8, 0 end, GetContainerItemID = function() return nil end,
    GetContainerItemInfo = function() return nil end, GetContainerItemLink = function() return nil end,
    GetBagName = function(b) if b == 0 then return "Backpack" end end })
C_Item = fallback({ GetItemNameByID = function(id) return "Item " .. tostring(id) end })
local function make(win, faces)
    if rawget(_G, win) == false then rawset(_G, win, nil); rawset(_G, win .. "CloseButton", nil) end
    local f = mkwin(win, false)
    for _, k in ipairs(faces or {}) do local c = CreateFrame("Frame", nil, f); c._shown = false; rawset(f, k, c) end
    return f
end
local function gamebtn(name, win, addon, faces, face)
    local b = CreateFrame("Button", name, UIParent)
    b:RegisterForClicks("AnyDown", "AnyUp")
    b:SetScript("OnClick", function()
        local f = rawget(_G, win)
        if not f then f = make(win, faces); fire("ADDON_LOADED", addon) end
        if f._shown == false then f:Show(); if face then f[face]:Show() end
        else f:Hide(); for _, k in ipairs(faces or {}) do f[k]:Hide() end end
    end)
    if not LATE[win] and not rawget(_G, win) then make(win, faces) end
end
local FACES = { "SpellBookFrame", "TalentsFrame" }
gamebtn("CharacterMicroButton", "CharacterFrame", "Blizzard_CharacterUI")
gamebtn("SpellbookMicroButton", "PlayerSpellsFrame", "Blizzard_PlayerSpells", FACES, "SpellBookFrame")
gamebtn("TalentMicroButton", "PlayerSpellsFrame", "Blizzard_PlayerSpells", FACES, "TalentsFrame")
gamebtn("QuestLogMicroButton", "WorldMapFrame", "Blizzard_WorldMap")
gamebtn("LFDMicroButton", "LFGParentFrame", "Blizzard_GroupFinder")
gamebtn("QuickJoinToastButton", "SocialUIFrame", "Blizzard_SocialUI")
gamebtn("GameTimeFrame", "CalendarFrame", "Blizzard_Calendar")
gamebtn("MainMenuBarBackpackButton", "ContainerFrameCombinedBags", "Blizzard_UIPanels_Game")
function drawn(win)
    local f = rawget(_G, win)
    if not f or f._shown == false then return "closed" end
    return ((f._alpha or 1) > 0) and "DRAWN" or "dark"
end
-- a controller press as the capture's frame hears it (true), or as only our binding gets it (false)
function hwPad(key, byFrame)
    local g = rawget(_G, "WowCompanionInteractGrab")
    for _, down in ipairs({ true, false }) do
        local fn = byFrame and g and g._shown ~= false and g.scripts[down and "OnGamePadButtonDown" or "OnGamePadButtonUp"]
        if fn then g._prop = true; fn(g, key) else hwEdge(key, down) end
    end
    advance(0.3)
end
'''

WIN = {"character": "CharacterFrame", "spellbook": "PlayerSpellsFrame", "talents": "PlayerSpellsFrame", "map": "WorldMapFrame",
       "quests": "WorldMapFrame", "groupfinder": "LFGParentFrame", "social": "SocialUIFrame", "calendar": "CalendarFrame",
       "bags": "ContainerFrameCombinedBags"}
BTN = {"character": "CharacterMicroButton", "spellbook": "SpellbookMicroButton", "talents": "TalentMicroButton", "map": "QuestLogMicroButton",
       "quests": "QuestLogMicroButton", "groupfinder": "LFDMicroButton", "social": "QuickJoinToastButton", "calendar": "GameTimeFrame",
       "bags": "MainMenuBarBackpackButton"}
KEPT = "1.60.1.70245|1"
_codes = re.findall(r'"([a-z0-9]+)"', re.search(r'local CODES = [{](.*?)\n[}]', SRC["social"].replace("\r", ""), re.S).group(1))
_guests = re.findall(r'"([a-z]+)"', re.search(r'local GUESTS = \{([^}]*)\}', SRC["quests"]).group(1))
_first = int(re.search(r'G_BNEXT_BACK, G_FIRST = \d+, \d+, \d+, (\d+)', SRC["quests"]).group(1))


def world(late=(), driven=True, mode=True, kept=None, build=None):
    pre = "LATE = {%s}\n" % ", ".join('["%s"] = true' % w for w in late)
    if not driven:
        pre += "WowCompanion.driven = false\n"                              # the game: idle until this session's hello
    if kept:
        pre += 'WowCompanionDB = { capProof = "%s" }\n' % kept
    if build:
        pre += 'BUILD = "%s"\n' % build
    L, errs = boot_world(files=FILES, pre=pre + PRE, login=LOGIN)
    if errs:
        check(False, "the add-ons load", errs)
    if mode:
        L.execute('__IN.N.setMode(true); advance(1)')
    return L


def steps(L, room):
    """the app's own taps for the room, in its order: (row, column, seconds to the next)"""
    def slot(ns, key):
        return L.eval('WowCompanion.pad.slotFor')(ns, key)
    return {
        "character": lambda: [("aurapick", slot("aura", "open"), 0.3), ("auracancel", 1, 0)],
        "spellbook": lambda: [("spells", slot("spell", "open"), 0)],
        "talents": lambda: [("spells", slot("spell", "topen"), 0)],
        "map": lambda: [("mapw", 0, 0.3), ("mapw", 4, 0)],
        "quests": lambda: [("qact", _first + 2 * _guests.index("quests"), 0.3), ("mapw", 4, 0)],
        "groupfinder": lambda: [("gf", slot("gf", "h"), 0.3), ("gfclose", 1, 0)],
        "social": lambda: [("sact", _codes.index("hold"), 0.3), ("sact", _codes.index("wopen"), 0)],
        "calendar": lambda: [("cal", slot("cal", "h"), 0)],
        "bags": lambda: [("bag0", 39, 0)],
    }[room]()


def look(L, room):
    return L.eval('drawn')(WIN[room])


def opened(L, room):
    """the room's taps; what the top screen would draw in the very frame of the last one"""
    st = steps(L, room)
    for i, (row, col, wait) in enumerate(st):
        ok = L.eval('hwTap')(row, col)
        if not (ok[0] if isinstance(ok, tuple) else ok):
            return "no cell %s %s" % (row, col)
        if i < len(st) - 1:
            L.execute('advance(%f)' % wait)
    return look(L, room)


def later(L, room):
    out = []
    for s in (0.02, 1, 10):
        L.execute('advance(%f); tick(1.0); advance(0.05)' % s)
        out.append(look(L, room))
    return out


def clean(L):
    return {k: v for k, v in ((k, list(L.eval(k).values())) for k in ("VIOL", "SPY", "HANDLEERR", "SNIPERR", "ERRS")) if v}


def trusted(L):
    return bool(L.eval('WowCompanion.capture.state().trusted'))


def proof(L):
    return L.eval('WowCompanionDB.capProof')


bad = {}
# ---------------------------------------------------------------- 1. the trust before the tap
for room in WIN:
    L = world()
    L.execute('__IN.ACT.trust(); advance(1)')
    now = opened(L, room)
    after = later(L, room)
    check(now == "dark" and after == ["dark"] * 3, "1. %s, the trust there: never drawn" % room, (now, after))
    bad.update(clean(L))

# ---------------------------------------------------------------- 2. the game makes the window at this first open
for room in ("character", "spellbook", "talents", "map", "quests", "social", "calendar"):
    L = world(late=[WIN[room]])
    L.execute('__IN.ACT.trust(); advance(1)')
    now = opened(L, room)
    after = later(L, room)
    check(now == "dark" and after == ["dark"] * 3, "2. %s, its window made by this first open: never drawn" % room, (now, after))
    bad.update(clean(L))

# ---------------------------------------------------------------- 3. the trust after the tap
for room in WIN:
    L = world()
    now = opened(L, room)
    L.execute('advance(2)')
    was = look(L, room)
    L.execute('__IN.ACT.trust()')
    check((now, was) == ("DRAWN", "DRAWN") and look(L, room) == "dark", "3. %s, no proof yet: drawn; the trust comes: dark at once" % room,
          (now, was, look(L, room)))
    check(later(L, room) == ["dark"] * 3, "3. %s: and it stays dark" % room)
    bad.update(clean(L))

# ---------------------------------------------------------------- 4. kept, and good from the next login's hello on
L = world()
check(proof(L) is None, "4. nothing kept before the first proof", proof(L))
L.execute('__IN.ACT.trust()')
check(proof(L) == KEPT, "4. the app's trust is kept: the game's build and the capture's version", proof(L))
L = world()
opened(L, "bags")
L.execute('hwPad("PADDDOWN", true)')
check(proof(L) == KEPT and look(L, "bags") == "dark", "4. a press heard by the frame is kept too (and hides the window, as ever)", (proof(L), look(L, "bags")))
for room in WIN:
    L = world(driven=False, kept=KEPT)
    before = trusted(L)
    L.execute('WowCompanion.hello("restore")')
    check(not before and trusted(L), "4. %s, the next login: trusted from the hello on, not before" % room, (before, trusted(L)))
    now = opened(L, room)
    after = later(L, room)
    check(now == "dark" and after == ["dark"] * 3, "4. %s, THE FIRST TAP after the login: never drawn, no trust tap" % room, (now, after))
    bad.update(clean(L))
    L = world(driven=False, kept=KEPT)
    now = opened(L, room)
    L.execute('WowCompanion.hello("restore")')
    check(now == "DRAWN" and look(L, room) == "dark", "4. %s, tapped before the hello: dark at the hello" % room, (now, look(L, room)))
    bad.update(clean(L))

# ---------------------------------------------------------------- 5. a plain PC session: no hello, nothing hidden
for room in WIN:
    L = world(driven=False, mode=False, kept=KEPT)
    L.execute('doClick(%s, "LeftButton", true); advance(0.05)' % BTN[room])
    now = look(L, room)
    after = later(L, room)
    check(now == "DRAWN" and after == ["DRAWN"] * 3 and not trusted(L), "5. %s opened by a PC player, a kept proof, no app: stays visible" % room, (now, after))
    bad.update(clean(L))

# ---------------------------------------------------------------- 6. what does not count
L = world(driven=False, kept=KEPT, build="70301")
L.execute('WowCompanion.hello("restore")')
check(not trusted(L), "6. another game build's proof counts for nothing")
opened(L, "bags")
L.execute('hwPad("PADDDOWN", true)')
check(proof(L) == "1.60.1.70301|1", "6. the first press heard on the new build is kept for it", proof(L))
L = world(driven=False, kept=KEPT)
L.execute('WowCompanion.hello("restore")')
now = opened(L, "bags")
L.execute('hwPad("PADDDOWN", false)')                                       # our binding got it, the frame did not
check(now == "dark" and look(L, "bags") == "DRAWN" and proof(L) == "-", "6. a press the frame did not hear: the window comes back, the kept proof is \"-\"",
      (now, look(L, "bags"), proof(L)))
L.execute('hwPad("PADDDOWN", true)')
check(look(L, "bags") == "dark" and proof(L) == "-", "6. a later press heard hides again (as ever), but this session proves nothing for the next", (look(L, "bags"), proof(L)))
ok = L.eval('__IN.ACT.trust()')
check((ok[0] if isinstance(ok, tuple) else ok) is False and proof(L) == "-", "6. nor does the app's word", (ok, proof(L)))
bad.update(clean(L))
L = world(driven=False, kept="-")
L.execute('WowCompanion.hello("restore")')
check(not trusted(L), "6. the next login after it hides nothing until a press is heard")
bad.update(clean(L))

# ---------------------------------------------------------------- 7. a button held while a fight ends (its release reaches our binding: the
# frame was off when it went down): the trust stays and the window stays dark, here and for the next login
for key in ("PAD1", "PADDDOWN"):
    L = world()
    L.execute('__IN.ACT.trust(); advance(1)')
    opened(L, "bags")
    L.execute('advance(1); fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(1)')
    L.eval('hwEdge')(key, True)
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(0.05)')
    how = L.eval('hwEdge')(key, False)
    L.execute('advance(0.3)')
    check(how == "click" and trusted(L) and L.eval('__IN.N.distrust') is None and look(L, "bags") == "dark" and proof(L) == KEPT,
          "7. %s held over a fight's end in a room: no word on the frame, the window stays dark" % key,
          (how, trusted(L), L.eval('__IN.N.distrust'), look(L, "bags"), proof(L)))
    L.eval('hwEdge')(key, True)
    check(L.eval('__IN.N.distrust') == "bind" and proof(L) == "-" and look(L, "bags") == "DRAWN",
          "7. ... and a real press the frame did not hear still counts, as it goes down", (L.eval('__IN.N.distrust'), proof(L), look(L, "bags")))
    bad.update(clean(L))

# ---------------------------------------------------------------- 8.
check(bad == {}, "8. no lockdown breach, no spied call, no Lua error in any of them", bad)
print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

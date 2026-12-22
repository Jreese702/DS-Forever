"""NO GAME WINDOW ON THE TOP SCREEN FROM A TOUCH ON THE BOTTOM ONE (Interact i203), end to end: the REAL add-on files under
tools/wowstub.py's STRICT game.

The user: "Why is tapping on rooms also opening it up top?", "It seems to open it up top on the first tap?" (2026-12-18), "did you fix the
top menus opening when touching the bottom buttons bug?" (2026-12-22).

Every room opens the game's own window behind it (the user's pick, 2026-10-01) and the capture makes that window invisible. It was drawn all
the same: before the capture knew that the controller is heard (each login's first rooms, for the whole visit), in a fight, when another room
or a loot / NPC window came while it was still open - and leaving Quests never closed the quest log at all. Nine rooms, each opened and left
by the app's own taps; "drawn" = shown with an alpha above 0 at the end of the very click, so in the next frame:

  1. a room opened with the trust there: its window is open behind it and never drawn; shielded against a finger on the top screen;
  2. ... also when the game makes that window only at this first open;
  3. no proof yet (a new game build, before the hello, after the watchdog's word): our taps open NO window and the room holds all the same;
     a window the GAME opened then is drawn, and dark the moment the trust comes - under the pause wheel too;
  4. the proof is kept in WowCompanionDB.capProof - from the app's trust and from a press heard - and the next login has it from the
     session's hello on: dark at the first tap, no trust tap needed;
  5. a plain PC session (no hello) with a kept proof: nothing is ever hidden, a controller press in the window changes nothing;
  6. another game build's proof counts for nothing; the watchdog's distrust writes "-" (a removed entry would come back from the game's
     file: SvKeep.fold), a later press of that session does not take it back, and the next login hides nothing until a press is heard;
  7. a button held while a fight ends (its release alone reaches our binding) does not drop the trust; a press the frame misses does;
  8. Quests left for every other room, for Home, Settings and Chat, by the app's own plan: the quest log closed, the controller given on;
  9. a room touched in a fight: no window, the room holds after the ENTER; left and the fight over: nothing on the top screen;
 10. a loot window or an NPC over a room: the room's window stays dark, and the room has the controller again right after it - by itself, or
     entered again by the app when it is still on screen (RoomBack.kt: Spellbook, Talents); after B on that window nothing comes back;
 11. two rooms touched one right after the other, and every close tap lost: the first room's window stays dark, the document names it with a
     cell of its own; that closes it - and only it; its alpha is back for the next open; a late second tap closes nothing, five bags at once;
 12. nobody there to close it (the app gone): visible again after N.LEFT_S, never kept from a player;
 13. the world map's alpha is the game's again after the Map room and its menus (a 0 was kept and given back);
 14. a room picked while an NPC or loot window holds: our tap opens no window under it, and after it the room has the controller;
 15. the game's own key at such a window: its window is seen, as ever (no map at a vendor, no spellbook beside the trainer);
 16. the pause wheel: up over a room as a fight starts, its pick goes Home; Start right after the touch: nothing drawn, nobody left holding;
 17. a room waiting behind an NPC window, displaced there by another: what our tap opened stays dark and is named;
 18. the proof comes after the bags' document (a login after a game update): the app hears that the bags' doors work now;
 19. a room entered again after such a window (RoomBack.kt; Book b113's `back` pick) stands where the player was - the Controller room's tab, row
     and button, the Spellbook's spell, the talent - and an ordinary opening starts as ever;
 20. no lockdown breach, no spied call, no Lua error.

    python -B tools/test_room_first_open_world.py          (INTERACT_LUA=<i202's file>: the breakage)
"""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, ADDON_OF, F, SRC, boot_world, docs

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


def world(late=(), driven=True, mode=True, kept=None, build=None, more=""):
    pre = "LATE = {%s}\n" % ", ".join('["%s"] = true' % w for w in late)
    if not driven:
        pre += "WowCompanion.driven = false\n"                              # the game: idle until this session's hello
    if kept:
        pre += 'WowCompanionDB = { capProof = "%s" }\n' % kept
    if build:
        pre += 'BUILD = "%s"\n' % build
    L, errs = boot_world(files=FILES, pre=pre + PRE + more, login=LOGIN)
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


MORE = r"""
mkwin("GossipFrame", false)
rawset(_G, "CalendarCloseButton", rawget(_G, "CalendarFrameCloseButton"))
LOOTS = { { 133, "Linen Cloth", 2, nil, 1 } }
function GetNumLootItems() if LootFrame._shown == false then return 0 end; return #LOOTS end
function GetLootSlotInfo(i) local l = LOOTS[i]; if l then return l[1], l[2], l[3], l[4], l[5], false, false, nil, true, false end end
function GetLootSlotLink(i) return nil end
"""
OVER = {"loot": ('LootFrame:Show(); LootFrame.isOpen = true; fire("LOOT_OPENED", false)', 'LootFrame.isOpen = false; fire("LOOT_CLOSED"); LootFrame:Hide()'),
        "gossip": ('GossipFrame:Show(); fire("GOSSIP_SHOW")', 'GossipFrame:Hide(); fire("GOSSIP_CLOSED")')}
HOLDS = {"spellbook": "spells", "talents": "spells", "quests": "pad:quests"}
Q = _first + 2 * _guests.index("quests")


def holder(L):
    return L.eval('WowCompanion.capture.state().holder')


def drawn_all(L):
    return [w for w in sorted(set(WIN.values())) if L.eval('drawn')(w) == "DRAWN"]


def last(L, typ):
    d = [x for x in docs(L, 0, typ)]
    return d[-1] if d else {}


def tap(L, row, col, wait=0.05):
    ok = L.eval('hwTap')(row, col)
    L.execute('advance(%f)' % wait)
    return ok[0] if isinstance(ok, tuple) else ok


def ready(room=None, more=""):
    """a session as the player has it: the kept proof, the app's hello; [room] opened by the app's taps"""
    L = world(kept=KEPT, driven=False, more=more)
    L.execute(MORE)
    L.execute('WowCompanion.hello("restore"); advance(1)')
    if room:
        for (row, col, wait) in steps(L, room):
            tap(L, row, col, wait or 0.05)
        L.execute('advance(3); tick(1.0); advance(0.1)')
    return L


def shields(L, room):
    """how many shields lie over the room's window"""
    return int(L.eval('function(w) local n = 0; for _, r in ipairs(WowCompanion.shield.rects()) do n = n + 1 end; return n end')(WIN[room]))


bad = {}
# ---------------------------------------------------------------- 1. the trust before the tap
for room in WIN:
    L = world()
    L.execute('__IN.ACT.trust(); advance(1)')
    now = opened(L, room)
    after = later(L, room)
    check(now == "dark" and after == ["dark"] * 3, "1. %s, the trust there: its window is open behind it, never drawn" % room, (now, after))
    check(shields(L, room) >= 1, "1. %s: a shield over the invisible window (a finger on the top screen presses nothing of it)" % room, shields(L, room))
    bad.update(clean(L))

# ---------------------------------------------------------------- 2. the game makes the window at this first open
for room in ("character", "spellbook", "talents", "map", "quests", "social", "calendar"):
    L = world(late=[WIN[room]])
    L.execute('__IN.ACT.trust(); advance(1)')
    now = opened(L, room)
    after = later(L, room)
    check(now == "dark" and after == ["dark"] * 3, "2. %s, its window made by this first open: never drawn" % room, (now, after))
    bad.update(clean(L))

# ---------------------------------------------------------------- 3. no proof yet
for room in WIN:
    L = world()
    now = opened(L, room)
    if room == "bags":
        tap(L, "bmvq", 29)                          # the app's own take while the bags' doors are not live (bags.gameDoors false)
    after = later(L, room)
    want = HOLDS.get(room, room)
    check(now == "closed" and after == ["closed"] * 3 and holder(L) == want, "3. %s, no proof yet: our taps open nothing, the room holds" % room,
          (now, after, holder(L)))
    if room == "bags":
        check(L.eval('WowCompanion._bagsDoorsLive()') is False, "3. bags: the document says so (gameDoors: the app takes without the game's bags)")
    L.execute('__IN.ACT.trust(); advance(0.1)')
    if room in ("map", "quests", "social"):         # the app waits for `armed`, and opens the window now
        row, col, _ = steps(L, room)[-1]
        tap(L, row, col)
        check(look(L, room) == "dark" and later(L, room) == ["dark"] * 3, "3. %s: the trust comes, the app opens the window behind it: dark" % room, look(L, room))
    bad.update(clean(L))
for room in ("character", "spellbook", "talents", "map", "bags"):
    L = world()
    L.execute('doClick(%s, "LeftButton", true); advance(0.3)' % BTN[room])
    was = look(L, room)
    L.execute('__IN.ACT.trust()')
    check(was == "DRAWN" and look(L, room) == "dark", "3. %s opened by the GAME's own key before the proof: drawn; the trust comes: dark at once" % room,
          (was, look(L, room)))
    bad.update(clean(L))
L = world()
L.execute('doClick(CharacterMicroButton, "LeftButton", true); advance(0.3)')
L.execute('WowCompanion.capture.take("pad:radial", { press = function() end, overlay = true }); advance(0.2)')
was = (look(L, "character"), holder(L))
L.execute('__IN.ACT.trust()')
check(was == ("DRAWN", "pad:radial") and look(L, "character") == "dark", "3. the trust comes while the pause wheel is over the room: dark at once too",
      (was, look(L, "character")))

# ---------------------------------------------------------------- 4. kept, and good from the next login's hello on
L = world()
check(proof(L) is None, "4. nothing kept before the first proof", proof(L))
L.execute('__IN.ACT.trust()')
check(proof(L) == KEPT, "4. the app's trust is kept: the game's build and the capture's version", proof(L))
L = world()
opened(L, "character")
L.execute('hwPad("PADDDOWN", true)')
check(proof(L) == KEPT, "4. a press heard by the frame in a room is kept too", proof(L))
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
    check(now == "closed" and later(L, room) != ["DRAWN"] * 3 and drawn_all(L) == [], "4. %s, tapped before the hello: nothing opened, nothing drawn" % room,
          (now, drawn_all(L)))
    bad.update(clean(L))

# ---------------------------------------------------------------- 5. a plain PC session: no hello, nothing hidden
for room in WIN:
    L = world(driven=False, mode=False, kept=KEPT)
    L.execute('doClick(%s, "LeftButton", true); advance(0.05)' % BTN[room])
    now = look(L, room)
    after = later(L, room)
    check(now == "DRAWN" and after == ["DRAWN"] * 3 and not trusted(L), "5. %s opened by a PC player, a kept proof, no app: stays visible" % room, (now, after))
    L.execute('hwPad("PADDDOWN", true)')
    first = look(L, room)
    L.execute('doClick(%s, "LeftButton", true); advance(0.5); doClick(%s, "LeftButton", true); advance(0.5)' % (BTN[room], BTN[room]))
    check(first == "DRAWN" and look(L, room) == "DRAWN", "5. %s: a press of a controller on that PC changes nothing, now or at the next open" % room,
          (first, look(L, room)))
    bad.update(clean(L))

# ---------------------------------------------------------------- 6. what does not count
L = world(driven=False, kept=KEPT, build="70301")
L.execute('WowCompanion.hello("restore")')
check(not trusted(L), "6. another game build's proof counts for nothing")
opened(L, "character")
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

# ---------------------------------------------------------------- 8. the Quests room left (QuestsView.onShown / onHidden, QuestsWin.leavePlan)
for to in [r for r in WIN if WIN[r] != WIN["quests"]] + ["home", "settings", "chat"]:
    L = ready("quests")
    inside = (look(L, "quests"), holder(L))
    closes = bool(last(L, 'questwin').get('shown')) or bool(last(L, 'mapwin').get('open'))
    tap(L, *(("mapw", 5) if closes else ("qact", Q + 1)), wait=0.06)
    drawn = [drawn_all(L)]
    if to in WIN:
        nxt = steps(L, to)
    else:
        nxt = [] if to == "home" else [("qact", _first + 2 * _guests.index(to), 0)]
    for (row, col, wait) in nxt:
        tap(L, row, col, wait or 0.05)
        drawn.append(drawn_all(L))
    L.execute('advance(20); tick(1.0); advance(1)')
    want = {"home": None}.get(to, HOLDS.get(to, to if to in WIN else "pad:" + to))
    check(inside == ("dark", "pad:quests") and closes and not any(drawn) and drawn_all(L) == [] and look(L, "quests") == "closed" and holder(L) == want,
          "8. Quests -> %s: the quest log closed, nothing drawn, the controller is %s's" % (to, want or "the game"),
          (inside, closes, drawn, look(L, "quests"), holder(L)))
    bad.update(clean(L))

# ---------------------------------------------------------------- 9. a room touched in a fight
for room in WIN:
    L = ready()
    L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.5)')
    en = last(L, 'interact').get('fightEnter') or {}
    drawn = []
    for i, (row, col, wait) in enumerate(steps(L, room) if room != "bags" else [("bmvq", 29, 0)]):
        tap(L, row, col, 0.06)
        drawn.append(drawn_all(L))
        if i == 0:
            tap(L, en.get('row'), en.get('col'), 0.3)
            drawn.append(drawn_all(L))
    held = holder(L)
    lv = last(L, 'interact').get('fightLeave') or {}
    tap(L, lv.get('row'), lv.get('col'), 1)
    drawn.append(drawn_all(L))
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(0.05)')
    drawn.append(drawn_all(L))
    L.execute('advance(12); tick(1.0); advance(0.05)')
    check(not any(drawn) and drawn_all(L) == [] and held == HOLDS.get(room, room), "9. %s touched in a fight: it holds, no window then or after the fight" % room,
          (drawn, drawn_all(L), held))
    now = opened(L, room)
    check(now == "dark", "9. %s after the fight: its window opens behind it again" % room, now)
    bad.update(clean(L))

# ---------------------------------------------------------------- 10. a loot window / an NPC over the room
for what, (on, off) in OVER.items():
    for room in WIN:
        L = ready(room)
        L.execute(on)
        t = [drawn_all(L), holder(L)]
        L.execute('advance(2); tick(1.0); advance(0.1)')
        t += [drawn_all(L), holder(L)]
        L.execute(off + '; advance(0.05)')
        t += [drawn_all(L)]
        want = HOLDS.get(room, room)
        if want == "spells":                                                   # RoomBack.kt: only the app knows that it is still on screen
            L.execute('advance(1.5); tick(1.0); advance(0.3)')
            alone = (holder(L), drawn_all(L))
            for (row, col, wait) in steps(L, room):
                tap(L, row, col, wait or 0.05)
                t[4] = t[4] or drawn_all(L)
            check(alone == (None, []), "10. ... %s never takes it by itself" % room, alone)
        L.execute('advance(1.5); tick(1.0); tick(0.25); advance(1)')
        check(t[0] == t[2] == t[4] == [] and t[3] == "npc" and look(L, room) == "dark" and holder(L) == want,
              "10. %s over %s: its window stays dark, the room holds again right after" % (what, room), (t, look(L, room), holder(L)))
        bad.update(clean(L))
for room in ("spellbook", "talents", "groupfinder", "calendar"):                # B on the loot window: Home; the app closes what is left
    L = ready(room)
    L.execute(OVER["loot"][0] + '; advance(1)')
    L.eval('hwPress')("PAD2")
    L.execute(OVER["loot"][1] + '; advance(0.5); tick(1.0); advance(0.5)')
    rel = last(L, 'interact').get('rel') or {}
    t = (rel.get('by'), rel.get('who'), holder(L) if HOLDS.get(room) == "spells" else None, drawn_all(L))
    check(t == ("B", "npc", None, []), "10. B on a loot window over %s: said as B, nothing drawn, the Spellbook does not come back" % room, t)
    bad.update(clean(L))

# ---------------------------------------------------------------- 11. a window left open: two rooms touched fast, the first one's close never sent
for a, b in (("bags", "spellbook"), ("bags", "social"), ("spellbook", "bags"), ("talents", "calendar"), ("character", "bags"), ("social", "spellbook"),
             ("calendar", "bags")):
    L = ready()
    for (row, col, wait) in steps(L, a):
        tap(L, row, col, wait or 0.15)
    drawn = [drawn_all(L)]
    if a == "character":                            # CharacterView.touchedOut: a hold asked, its answer not back: the plain close (no window's)
        tap(L, "aurapick", L.eval('WowCompanion.pad.slotFor')("aura", "close"), 0.05)
        drawn.append(drawn_all(L))
    for (row, col, wait) in steps(L, b):
        tap(L, row, col, wait or 0.05)
        drawn.append(drawn_all(L))
    # (Bags waits while the Character window is open, so nobody holds there: the app closes it after LeftWindows.SETTLE_MS)
    L.execute('advance(%s); tick(1.0); advance(0.1)' % ("0.5" if a == "character" else "6"))
    left = last(L, 'interact').get('left') or {}
    e = (left.get('l') or [{}])[0]
    check(not any(drawn) and drawn_all(L) == [] and len(left.get('l', [])) == 1 and (e.get('w'), e.get('g')) == (WIN[a], HOLDS.get(a, a)) and e.get('c', -1) >= 4,
          "11. %s then %s at once: %s stays dark and the document names it" % (a, b, WIN[a]), (drawn, drawn_all(L), left))
    tap(L, left.get('sec'), e.get('c'), 0.3)
    check(look(L, a) == "closed" and look(L, b) == "dark" and holder(L) == HOLDS.get(b, b) and not last(L, 'interact').get('left'),
          "11. ... its cell closes it, and only it: %s still holds with its own window" % b, (look(L, a), look(L, b), holder(L)))
    check(L.eval('%s:GetAlpha()' % WIN[a]) == 1, "11. ... its alpha is the game's again for the next open", L.eval('%s:GetAlpha()' % WIN[a]))
    # a second try that comes late: the second room's window is left now too, and it has another cell - the late one closes nothing
    L.execute('WowCompanion.capture.release("%s", "guest"); advance(0.2)' % HOLDS.get(b, b))
    two = (last(L, 'interact').get('left') or {}).get('l') or []
    tap(L, left.get('sec'), e.get('c'), 0.3)
    check([x.get('w') for x in two] == [WIN[b]] and two[0].get('c') != e.get('c') and look(L, b) == "dark",
          "11. ... the cell carries nothing after it: a late second tap closes no other window", (two, e.get('c'), look(L, b)))
    bad.update(clean(L))

SEP = r"""
for i = 1, 6 do mkwin("ContainerFrame" .. i, false) end
MainMenuBarBackpackButton:SetScript("OnClick", function()
    local on = ContainerFrame1._shown == false
    for i = 1, 5 do local f = rawget(_G, "ContainerFrame" .. i); if on then f:Show() else f:Hide() end end
end)
"""
L = ready(more=SEP)
tap(L, "bag0", 39, 1)
five = ["ContainerFrame%d" % i for i in range(1, 6)]
seen = [L.eval('drawn')(w) for w in five]
L.execute('WowCompanion.capture.release("bags", "guest"); advance(0.2)')
l = (last(L, 'interact').get('left') or {}).get('l') or []
for x in l:
    tap(L, "itrain", x.get('c'), 0.05)
check(seen == ["dark"] * 5 and [x.get('w') for x in l] == five and len(set(x.get('c') for x in l)) == 5 and [L.eval('drawn')(w) for w in five] == ["closed"] * 5,
      "11. separate bags, all five left open: each has its own cell, closed in one go", (seen, l, [L.eval('drawn')(w) for w in five]))
bad.update(clean(L))

# ---------------------------------------------------------------- 12. nobody closes it
L = ready("character")
L.execute('WowCompanion.capture.release("character", "closed"); advance(0.1)')
now = (drawn_all(L), holder(L))
L.execute('advance(16)')
mid = drawn_all(L)
L.execute('advance(6)')
check(now == ([], None) and mid == [] and drawn_all(L) == ["CharacterFrame"], "12. a room gone, its window never closed: dark while the app may still do it, then visible",
      (now, mid, drawn_all(L)))
bad.update(clean(L))

# ---------------------------------------------------------------- 13. the world map's alpha after the Map room with a menu opened in it
for room in ("map", "quests"):
    L = ready(room)
    if room == "map":
        tap(L, "mapw", 3); tap(L, "mapw", 2)                                 # the app's "B is the room's", then "B is Home"
    else:
        tap(L, "qact", 7); tap(L, "qact", 6)
    check(look(L, room) == "dark", "13. %s: a menu of the room open and closed: still dark" % room, look(L, room))
    tap(L, "mapw", 5, 1)
    check(look(L, room) == "closed" and L.eval('WorldMapFrame:GetAlpha()') == 1, "13. %s left: the world map's own alpha is 1 again" % room,
          (look(L, room), L.eval('WorldMapFrame:GetAlpha()')))
    bad.update(clean(L))

# ---------------------------------------------------------------- 14. a room picked while an NPC or loot window holds
for what, (on, off) in OVER.items():
    for room in WIN:
        L = ready()
        L.execute(on + '; advance(1)')
        drawn = []
        for (row, col, wait) in (steps(L, room) if room != "bags" else [("bag0", 39, 0)]):
            tap(L, row, col, wait or 0.1)
            drawn.append(drawn_all(L))
        opened_under = look(L, room)
        L.execute('advance(2); tick(1.0)'); drawn.append(drawn_all(L))
        L.execute(off + '; advance(0.4)'); drawn.append(drawn_all(L))
        if holder(L) != HOLDS.get(room, room):                                  # RoomBack.kt / the room's own asking (HoldAsk)
            for (row, col, wait) in steps(L, room):
                tap(L, row, col, wait or 0.1)
                drawn.append(drawn_all(L))
        L.execute('advance(1); tick(1.0); advance(0.2)')
        check(not any(drawn) and opened_under == "closed" and drawn_all(L) == [] and holder(L) == HOLDS.get(room, room),
              "14. %s, then %s picked: no window under it, the controller after it" % (what, room), (drawn, opened_under, drawn_all(L), holder(L)))
        bad.update(clean(L))

# ---------------------------------------------------------------- 15. the game's own key at an NPC or loot window
for what, (on, off) in OVER.items():
    for room in ("character", "spellbook", "talents", "map", "groupfinder", "social", "calendar"):
        L = ready()
        L.execute(on + '; advance(2)')
        L.execute('doClick(%s, "LeftButton", true); advance(0.1)' % BTN[room])
        a = look(L, room)
        L.execute('advance(5); tick(1.0); advance(0.2)')
        b = look(L, room)
        check((a, b) == ("DRAWN", "DRAWN"), "15. %s, then %s by the game's own key: seen" % (what, room), (a, b))
        bad.update(clean(L))

# ---------------------------------------------------------------- 16. the pause wheel
RAD = _first + 2 * _guests.index("radial")
for room in WIN:
    L = ready(room)
    tap(L, "qact", RAD, 0.5)
    wheel = (holder(L), look(L, room))
    L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; advance(0.5)')
    lv = last(L, 'interact').get('fightLeave') or {}
    drawn = [drawn_all(L)]
    tap(L, lv.get('row'), lv.get('col'), 0.1)                                   # the wheel's pick goes Home: LEAVE, its own free only after the stick
    drawn.append(drawn_all(L))
    tap(L, "qact", RAD + 1, 1)
    st = L.eval('WowCompanion.capture.state()')
    L.execute('advance(3); COMBAT = false; fire("PLAYER_REGEN_ENABLED"); advance(1); tick(1.0); advance(0.3)')
    drawn.append(drawn_all(L))
    end = L.eval('WowCompanion.capture.state()')
    left = [x.get('w') for x in (last(L, 'interact').get('left') or {}).get('l', [])]
    still = look(L, room) != "closed"
    check(wheel == ("pad:radial", "dark") and (st.holder, st.under) == (None, None) and (end.holder, end.under) == (None, None) and not any(drawn)
          and left == ([WIN[room]] if still else []), "16. the wheel over %s as a fight starts, its pick goes Home: both let go, nothing drawn, what stays open is named" % room,
          (wheel, st.holder, st.under, end.holder, end.under, drawn, left, still))
    bad.update(clean(L))
for room in ("character", "map", "quests", "social", "groupfinder"):
    L = ready()
    drawn = []
    st = steps(L, room)
    tap(L, *st[0][:2], wait=0.1)
    tap(L, "qact", RAD, 0.1)
    for (row, col, wait) in st[1:]:
        tap(L, row, col, wait or 0.1)
        drawn.append(drawn_all(L))
    L.execute('advance(2)'); drawn.append(drawn_all(L))
    tap(L, "qact", RAD + 1, 1)
    L.execute('tick(1.0); advance(0.3)'); drawn.append(drawn_all(L))
    check(not any(drawn) and holder(L) == HOLDS.get(room, room), "16. Start right after %s was touched: dark under the wheel, the room's again after it" % room,
          (drawn, holder(L)))
    bad.update(clean(L))

# ---------------------------------------------------------------- 17. displaced in the queue
for first, then in (("social", "calendar"), ("talents", "calendar"), ("character", "social")):
    L = ready()
    st = steps(L, first)
    for (row, col, wait) in st[:-1]:
        tap(L, row, col, wait)
    tap(L, st[-1][0], st[-1][1], 0)
    L.execute(OVER["loot"][0] + '; advance(0.3)')
    drawn = [drawn_all(L)]
    L.execute('WowCompanion.capture.take("%s", { press = function() end, hide = { "%s" } }); advance(0.2)' % (then, WIN[then]))
    drawn.append(drawn_all(L))
    L.execute('advance(12); tick(1.0); advance(0.2)'); drawn.append(drawn_all(L))
    left = [x.get('w') for x in (last(L, 'interact').get('left') or {}).get('l', [])]
    check(not any(drawn) and left == ([WIN[first]] if look(L, first) != "closed" else []), "17. %s opened as a loot window came, %s asks behind it: dark and named" % (first, then), (drawn, left))
    bad.update(clean(L))

# ---------------------------------------------------------------- 18. the bags' doors after the proof
L = world(driven=False)
L.execute('WowCompanion.hello("restore"); advance(1); fire("BAG_UPDATE_DELAYED"); advance(1)')
a = (last(L, 'full').get('bags') or {}).get('gameDoors')
n = len(docs(L, 0, 'full'))
L.execute('__IN.ACT.trust(); advance(1)')
b = (last(L, 'full').get('bags') or {}).get('gameDoors')
m = len(docs(L, 0, 'full'))
L.execute(MORE + OVER["loot"][0] + '; advance(1); ' + OVER["loot"][1] + '; advance(1)')
check((a, b) == (False, True) and m == n + 1 and len(docs(L, 0, 'full')) == m, "18. the trust after the bags' document: told once that the doors work; a loot window sends none",
      (a, b, n, m, len(docs(L, 0, 'full'))))
bad.update(clean(L))

# ---------------------------------------------------------------- 19. entered again after a loot or NPC window: the place kept
BOOKED = r"""
rawset(_G, "C_SpellBook", { GetNumSpellBookSkillLines = function() return 2 end,
    GetSpellBookSkillLineInfo = function(k) return { name = "Line " .. k, itemIndexOffset = (k - 1) * 4, numSpellBookItems = 4, shouldHide = false } end,
    GetSpellBookItemInfo = function(slot) return { itemType = 1, spellID = 100 + slot, actionID = 100 + slot, name = "Spell " .. slot, isPassive = false } end })
local list = { { id = 1, g = 1, c = 1, r = 1 }, { id = 2, g = 1, c = 1, r = 2 }, { id = 3, g = 1, c = 1, r = 3 } }
local sel, school = nil, 1
WowCompanion.talents = { setOpen = function() end, isOpen = function() return true end, nodes = function() return list end, school = function() return school end,
    schools = function() return 1 end, selected = function() return sel end, select = function(id) sel = id end, busy = function() return false end,
    staged = function() return false end, showSchool = function() end }
"""


def place(L):
    """where the controller's cursor is: the room, and the place in it"""
    s, p = last(L, 'spellsctl').get('ctl', {}), last(L, 'padtabctl').get('c', {})
    if s.get('croom'):
        return ("croom",) + tuple(p.get(k) for k in ('view', 'focus', 'set', 'pos', 'sw', 'rplate'))
    if s.get('pg') == "talents":
        return ("talents", last(L, 'talentsctl').get('c', {}).get('focus'), L.eval('WowCompanion.talents.selected()'))
    return ("book", s.get('line'), s.get('page'), s.get('idx'), s.get('tabs'))


def enter(L, key, back=False):
    """ControllerView / SpellbookView.enterRoom: its own way in, for RoomBack the pick right before it"""
    win = L.eval('WowCompanion.spellsWinCols')
    for k in (["back"] if back else []) + [key]:
        tap(L, "spells", int(win[k]), 0.05)


def booked():
    L = ready(more=BOOKED)
    L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; f("WowCompanionSpells") end')(
        open(os.path.join(ADDONS, "WowCompanionSpells", "TalentsCtl.lua"), encoding="utf-8").read(), "@TalentsCtl.lua")
    return L


B_CROOM = [("padtab", c) for c in (39, 30, 39, 2, 39, 38, 2)]                     # ControllerView's settings right behind the croom tap
WALKS = {                                                                        # the room, the presses to its place
    "croom": (["PADRSHOULDER"], ["PADDDOWN"], ["PADDDOWN", "PADDDOWN"], ["PADRSHOULDER", "PADDDOWN", "PADDDOWN", "PADDDOWN", "PADDLEFT"],
              ["PADDDOWN", "PADDDOWN", "PADDDOWN", "PADDDOWN"]),
    "open": (["PADDDOWN"], ["PADDDOWN", "PADDRIGHT", "PADDRIGHT"], ["PADDRIGHT"], ["PADDRIGHT", "PADDDOWN", "PADDRIGHT"]),
    "topen": (["PADDDOWN"], ["PADDDOWN", "PADDDOWN"], ["PADDUP"]),
}
for what, (on, off) in OVER.items():
    for key, walks in WALKS.items():
        for walk in walks:
            L = booked()
            enter(L, key)
            start = place(L)
            for k in walk:
                L.eval('hwPress')(k)
            at = place(L)
            L.execute(on + '; advance(1)')
            over = holder(L)
            L.execute(off + '; advance(0.7)')
            enter(L, key, back=True)
            if key == "croom":
                for (row, col) in B_CROOM:
                    tap(L, row, col, 0.4)
            # (the talent page's spec row is not gone back to: a stray A there would switch the character's spec)
            want = start if key == "topen" and at[1] == "specs" else at
            check(over == "npc" and holder(L) == "spells" and at != start and place(L) == want, "19. %s over %s at %s: the same place after it" % (what, key, "/".join(walk)),
                  (start, at, over, holder(L), place(L)))
            # left with a tap, opened as ever: from the start
            tap(L, "spells", int(L.eval('WowCompanion.spellsWinCols').close), 0.6)
            enter(L, key)
            now = place(L)                                                       # (the book keeps its page, as ever: the cursor on its tab)
            check(now[1:3] == start[1:3] if key == "croom" else now[1] == start[1] if key == "topen" else now[4] is True,
                  "19. ... an ordinary opening of %s starts where it always does" % key, (start, place(L)))
            bad.update(clean(L))
L = booked()                                                                     # an open chooser: closed, the button under it kept
enter(L, "croom")
for k in ("PADRSHOULDER", "PADDDOWN", "PADDDOWN", "PADDDOWN", "PADDLEFT"):
    L.eval('hwPress')(k)
at = place(L)
L.execute('WowCompanion.padTabCtl.chooseOpen()')
c = last(L, 'padtabctl')['c'].get('chooser')
L.execute(OVER["loot"][0] + '; advance(1); ' + OVER["loot"][1] + '; advance(0.7)')
enter(L, "croom", back=True)
now = last(L, 'padtabctl')['c']
check(c is not None and now.get('chooser') is None and (now.get('view'), now.get('pos')) == (at[1], at[4]), "19. a chooser that was open: closed, its button kept",
      (c, at, now.get('view'), now.get('pos'), now.get('focus')))
bad.update(clean(L))
L = booked()                                                                     # the room left under the loot window and touched again: a fresh one
enter(L, "croom")
start = place(L)
for k in ("PADRSHOULDER", "PADDDOWN"):
    L.eval('hwPress')(k)
L.execute(OVER["loot"][0] + '; advance(1)')
enter(L, "croom")
L.execute(OVER["loot"][1] + '; advance(0.7)')
enter(L, "croom", back=True)
check(holder(L) == "spells" and place(L) == start, "19. the Controller room touched anew under the loot window: it starts as ever", (start, place(L), holder(L)))
bad.update(clean(L))
L = booked()                                                                     # refused once (another room had it): the second try still knows
enter(L, "croom")
L.eval('hwPress')("PADRSHOULDER")
at = place(L)
L.execute(OVER["loot"][0] + '; advance(1)')
enter(L, "croom", back=True)
L.execute(OVER["loot"][1] + '; advance(0.7)')
enter(L, "croom", back=True)
check(holder(L) == "spells" and place(L) == at, "19. a try that came too early: the place is still there for the next", (at, place(L), holder(L)))
bad.update(clean(L))

# ---------------------------------------------------------------- 20.
check(bad == {}, "20. no lockdown breach, no spied call, no Lua error in any of them", bad)
print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

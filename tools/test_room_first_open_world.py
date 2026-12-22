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
 10. a loot window or an NPC over a room: the room's window stays dark, and the room has the controller again right after it;
 11. two rooms touched one right after the other, and every close tap lost: the first room's window stays dark, the document names it, its
     cell closes it - and only it; its alpha is back for the next open;
 12. nobody there to close it (the app gone): visible again after N.LEFT_S, never kept from a player;
 13. the world map's alpha is the game's again after the Map room and its menus (a 0 was kept and given back);
 14. no lockdown breach, no spied call, no Lua error.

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


def ready(room=None):
    """a session as the player has it: the kept proof, the app's hello; [room] opened by the app's taps"""
    L = world(kept=KEPT, driven=False)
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
        L.execute('advance(1.5); tick(1.0); tick(0.25); advance(1)')
        want = HOLDS.get(room, room)
        check(t[0] == t[2] == t[4] == [] and t[3] == "npc" and look(L, room) == "dark" and holder(L) == want,
              "10. %s over %s: its window stays dark, the room holds again right after" % (what, room), (t, look(L, room), holder(L)))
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
    check(not any(drawn) and drawn_all(L) == [] and left.get('w') == WIN[a] and [x.get('g') for x in left.get('l', [])] == [HOLDS.get(a, a)],
          "11. %s then %s at once: %s stays dark and the document names it" % (a, b, WIN[a]), (drawn, drawn_all(L), left))
    tap(L, left.get('sec'), left.get('col'), 0.3)
    check(look(L, a) == "closed" and look(L, b) == "dark" and holder(L) == HOLDS.get(b, b) and not last(L, 'interact').get('left'),
          "11. ... its cell closes it, and only it: %s still holds with its own window" % b, (look(L, a), look(L, b), holder(L)))
    check(L.eval('%s:GetAlpha()' % WIN[a]) == 1, "11. ... its alpha is the game's again for the next open", L.eval('%s:GetAlpha()' % WIN[a]))
    tap(L, left.get('sec'), left.get('col'), 0.3)
    check(look(L, b) == "dark" and holder(L) == HOLDS.get(b, b), "11. ... the cell carries nothing after it (a late tap)", (look(L, b), holder(L)))
    bad.update(clean(L))

# ---------------------------------------------------------------- 12. nobody closes it
L = ready("character")
L.execute('WowCompanion.capture.release("character", "closed"); advance(0.1)')
now = (drawn_all(L), holder(L))
L.execute('advance(2)')
mid = drawn_all(L)
L.execute('advance(4)')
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

# ---------------------------------------------------------------- 14.
check(bad == {}, "14. no lockdown breach, no spied call, no Lua error in any of them", bad)
print("%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

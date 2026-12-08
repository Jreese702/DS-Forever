"""THE COLLECTIONS ROOM's add-on half (WowCompanionCharacter/Character.lua, its COLLECTIONS ROOM block, co1; the user, 2026-12-08: "We
need to develope the collection and legacy talent pages."; the picks: "Own room, all tabs", "List + details"), off-device:

    python tools/test_collections.py            (COLL_DUMP=<file> also writes the documents for CollectionsShotsTest)

Loads EVERY add-on file in the game's load order (test_shared_row.py's world: the real TapPad, Interact's real shared capture, the strict
lockdown) with a stand-in Collections journal: mounts (one not collected, one hidden for this character, one active, one the game's own
usability check refuses here), pets (a custom name, one the game will not summon), toys (the game's filter shows fewer than are known),
heirlooms, appearances (one worn). Checks:
  a  the `coll` document: each part as the header says (collected + shown mounts only, by name; the game's reasons; the toy count and
     what the filter shows; heirlooms only when the game has the tab; collected looks only, the worn one marked; the game's words)
  b  READ-ONLY: no journal filter setter, no favorite, no summon, no toy use, no CVar / binding / macro (the spies), no Blizzard window
  c  a fight: the long lists are not walked (dirty, read at its end); no lockdown breach
  d  the door: aurapick's "copen" tap takes the controller as the guest "collections" (no game action); a press goes out as `collpad`;
     "cclose" lets go; Auras' retain never frees the two keys
  e  markup is stripped from the game's text (colours, textures, links)
Needs lupa. Exit code 1 on any failure."""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, ADDON_OF, F, SRC, boot_world, docs  # noqa: E402

# every add-on file in the game's load order (as tools/test_shared_row.py's world)
ORDER = [("WowCompanion", ["Safety", "Sink", "TapPad", "Harvest", "ActionBar", "Coords", "Map", "Trail", "MapArt", "Chat", "Bags", "Core"]),
         ("WowCompanionQuests", ["Quests", "Tracker"]),
         ("WowCompanionHub", ["Hub"]),
         ("WowCompanionInteract", ["Interact", "Dialogs"]),
         ("WowCompanionSpells", ["Spells", "Book", "Talents", "TalentsCtl", "PadMap", "PadTabCtl", "Radial"]),
         ("WowCompanionCharacter", ["Character", "Auras"]),
         ("WowCompanionSocial", ["Social"]), ("WowCompanionCalendar", ["Calendar"]),
         ("WowCompanionGroupFinder", ["GroupFinder"]), ("WowCompanionProfessions", ["Professions"]), ("WowCompanionPvp", ["Pvp"])]
ALL = []
for _d, _fs in ORDER:
    for _f in _fs:
        _k = "x_" + _d + "_" + _f
        _p = os.path.join(ADDONS, _d, _f + ".lua")
        if not os.path.exists(_p):
            continue
        F[_k] = _p
        SRC[_k] = open(_p, encoding="utf-8").read()
        ADDON_OF[_k] = _d
        ALL.append(_k)
# (with every add-on loaded Sink.lua carries the sends; the test reads them as SENT, as the lone-file tests do)
LOGIN = ('SENT = {}; WowCompanion.send = function(s) SENT[#SENT + 1] = s end; '
         'for _, a in ipairs({ %s }) do fire("ADDON_LOADED", a) end; fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); '
         'runTimers(NOW + 10); pcall(function() WowCompanion.pad.layout() end); runTimers(NOW + 20)'
         % ", ".join('"%s"' % d for d, _ in ORDER))

fails = 0
passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


# the stand-in journal; every call that would CHANGE something lands in WRITES (none may, in step 1)
JOURNAL = r'''
WRITES = {}
local function W(n) return function(...) WRITES[#WRITES + 1] = n end end
-- mounts: id -> name, spell, icon, active, usable, source type, favorite, faction specific, faction, hidden, collected
MOUNTDATA = {
  [6]   = { "Brown Horse", 458, 132226, false, true, 0, true, false, nil, false, true },
  [41]  = { "Swift Mistsaber", 24252, 132267, true, true, 0, false, false, nil, false, true },
  [77]  = { "|cffa335eeAzure Drake|r", 59567, 132270, false, true, 0, false, false, nil, false, true },
  [99]  = { "Not Yet Mine", 1, 2, false, true, 0, false, false, nil, false, false },
  [120] = { "Other Faction Wolf", 3, 4, false, true, 0, false, true, 0, true, true },
}
MOUNT_USE = { [77] = { false, "You can't use that here." } }
C_MountJournal = {
  GetMountIDs = function() return { 99, 77, 6, 41, 120 } end,
  GetMountInfoByID = function(id) local m = MOUNTDATA[id]; if m then local t = { unpack(m, 1, 11) }; t[12] = id; return unpack(t, 1, 12) end end,
  GetMountInfoExtraByID = function(id) return 1000 + id, "A |cff00ff00fine|r mount.", "Vendor: |Hnpc:1|hA Vendor|h" end,
  GetMountUsabilityByID = function(id, indoors) local u = MOUNT_USE[id]; if u then return u[1], u[2] end; return true, nil end,
  SummonByID = W("SummonByID"), Dismiss = W("Dismiss"), SetIsFavorite = W("C_MountJournal.SetIsFavorite"),
  SetCollectedFilterSetting = W("SetCollectedFilterSetting"), SetAllSourceFilters = W("SetAllSourceFilters"),
  SetSearch = W("C_MountJournal.SetSearch"),
}
function IsMounted() return MOUNTED == true end
PETDATA = {
  ["BattlePet-0-1"] = { speciesID = 1, name = "Mechanical Squirrel", customName = "Bolt", petLevel = 1, isFavorite = true, icon = 7,
                        sourceText = "|cffffd200Profession:|r Engineering", description = "A squirrel." },
  ["BattlePet-0-2"] = { speciesID = 2, name = "Cat", petLevel = 1, isFavorite = false, icon = 8, sourceText = "Vendor", description = "" },
}
PET_SUMMONED = "BattlePet-0-2"
C_PetJournal = {
  GetOwnedPetIDs = function() return { "BattlePet-0-2", "BattlePet-0-1" } end,
  GetPetInfoTableByPetID = function(g) return PETDATA[g] end,
  GetSummonedPetGUID = function() return PET_SUMMONED end,
  IsJournalUnlocked = function() return true end,
  GetPetSummonInfo = function(g) if g == "BattlePet-0-1" then return false, 3, "This pet is resting." end; return true, 0, nil end,
  SummonPetByGUID = W("SummonPetByGUID"), SetFavorite = W("C_PetJournal.SetFavorite"), SetFilterChecked = W("C_PetJournal.SetFilterChecked"),
  SetSearchFilter = W("C_PetJournal.SetSearchFilter"),
}
TOYS = { [54452] = { "Ethereal Portal", 1001, true }, [44430] = { "Titanium Seal of Dalaran", 1002, false }, [1] = { "Unknown Toy", 1003, false } }
TOY_ORDER = { 54452, 44430 }
C_ToyBox = {
  GetNumToys = function() return 3 end,
  GetNumFilteredToys = function() return #TOY_ORDER end,
  GetToyFromIndex = function(i) return TOY_ORDER[i] or -1 end,
  GetToyInfo = function(id) local t = TOYS[id]; if t then return id, t[1], t[2], t[3], false, 1 end end,
  SetIsFavorite = W("C_ToyBox.SetIsFavorite"), SetCollectedShown = W("C_ToyBox.SetCollectedShown"), SetFilterString = W("C_ToyBox.SetFilterString"),
}
function PlayerHasToy(id) return id == 54452 end
function UseToy() WRITES[#WRITES + 1] = "UseToy" end
TIPS_READ = 0
C_TooltipInfo = { GetToyByItemID = function(id) TIPS_READ = TIPS_READ + 1
  return { lines = { { leftText = "name" }, { leftText = "|cff00ff00Use: Summons a portal.|r" }, { leftText = "1 hour cooldown" } } } end }
HEIRLOOMS_ON = true
C_HeirloomInfo = { HeirloomsAvailable = function() return HEIRLOOMS_ON end }
C_Heirloom = {
  GetHeirloomItemIDs = function() return { 122349, 122350 } end,
  GetHeirloomInfo = function(id) if id == 122349 then return "Bloodied Arcanite Reaper", 17, false, 2001, 1, "Vendor: Heirloom Curator" end
                                 return "Tattered Dreadmist Mantle", 3, false, 2002, 1, "Vendor" end,
  PlayerHasHeirloom = function(id) return id == 122349 end,
  CreateHeirloom = W("CreateHeirloom"),
}
LOOKS = {
  [1] = { "Head", { { visualID = 500, isCollected = true, uiOrder = 2 }, { visualID = 501, isCollected = false, uiOrder = 1 },
                    { visualID = 502, isCollected = true, uiOrder = 1 }, { visualID = 503, isCollected = true, isHideVisual = true, uiOrder = 0 } } },
  [2] = { "Shoulder", {} },
}
C_TransmogCollection = {
  GetCategoryInfo = function(c) local l = LOOKS[c]; if l then return l[1] end; return "Other " .. c end,
  GetCategoryCollectedCount = function(c) local l = LOOKS[c]; local n = 0; if l then for _, v in ipairs(l[2]) do if v.isCollected then n = n + 1 end end end; return n end,
  GetCategoryAppearances = function(c) local l = LOOKS[c]; return l and l[2] or {} end,
  GetAppearanceSources = function(v, c) return { { sourceID = v * 10, isCollected = true } } end,
  GetSourceIcon = function(s) return 3000 + s end,
  GetItemInfo = function(item) if item == 9001 then return 502, 5020 end end,
  SetCollectedShown = W("C_TransmogCollection.SetCollectedShown"), SetSearch = W("C_TransmogCollection.SetSearch"),
}
function GetInventoryItemID(u, slot) if slot == 1 then return 9001 end end
'''
# the game's words the room borrows (a stand-in subset)
WORDS = r'''
MOUNTS, PETS, TOY_BOX, HEIRLOOMS, WARDROBE, COLLECTIONS = "Mounts", "Pets", "Toy Box", "Heirlooms", "Appearances", "Collections"
'''


def coll(L, start=0):
    return docs(L, start, 'coll')


def merged(ds):
    out = {}
    for d in ds:
        out.update(d.get('c') or {})
    return out


def main():
    # the journal must exist at load (Character.lua reads the API tables when it runs a collect): lay it in pre
    pre = 'SCREEN.uh = 1080 / (126.6 / 135)\n' + JOURNAL + WORDS
    L, errs = boot_world(files=tuple(ALL), pre=pre, strict=True, login=LOGIN, expose=False)
    check(not errs, "every add-on file loads (no red error box)", errs)
    K = L.eval('WowCompanion.collections')
    check(K is not None and K.V == "co1", "the block is loaded: WC.collections, version co1", K and K.V)
    check(L.eval('#WRITES') == 0 and L.eval('#SPY') == 0, "login: nothing written, no spy", (list(L.eval('WRITES').values()), list(L.eval('SPY').values())))

    # ------------------------------------------------------------ a: the parts after login
    L.execute('runTimers(NOW + 30)')
    c = merged(coll(L))
    check(set(['m', 'ms', 'p', 'ps', 't', 'h', 'a', 'door', 'str']) <= set(c), "login sends every part", sorted(c))
    m = c.get('m') or []
    check([e['id'] for e in m] == [77, 6, 41], "mounts: collected and shown only, by name (markup ignored)", [(e['id'], e['n']) for e in m])
    check(m and m[0]['n'] == 'Azure Drake', "e: the name's colour code is stripped", m and m[0]['n'])
    by = {e['id']: e for e in m}
    check(by.get(6, {}).get('f') is True and by.get(41, {}).get('f') is None, "mount favorite: the game's own flag", by)
    check(by.get(6, {}).get('s') == 'Vendor: A Vendor' and by.get(6, {}).get('d') == 'A fine mount.', "e: source / description without links or colours",
          (by.get(6, {}).get('s'), by.get(6, {}).get('d')))
    check(by.get(6, {}).get('sp') == 458 and by.get(6, {}).get('i') == 132226, "mount spell and icon", by.get(6))
    ms = c.get('ms') or {}
    check(ms.get('a') == 41 and ms.get('x') == [[77, "You can't use that here."]], "mount state: the active one, the game's own refusal", ms)
    p = c.get('p') or []
    check([e['g'] for e in p] == ['BattlePet-0-1', 'BattlePet-0-2'] and p[0]['n'] == 'Bolt' and p[0].get('sn') == 'Mechanical Squirrel',
          "pets: owned, the custom name first with the species under it, by name", p)
    check(p and p[0].get('s') == 'Profession: Engineering' and p[0].get('f') is True, "pet source cleaned, favorite", p and p[0])
    ps = c.get('ps') or {}
    check(ps.get('a') == 'BattlePet-0-2' and ps.get('ul') is True and ps.get('x') == [['BattlePet-0-1', 'This pet is resting.']],
          "pet state: summoned, journal unlocked, the game's own reason", ps)
    t = c.get('t') or {}
    check(t.get('n') == 3 and t.get('fl') == 2 and [e['id'] for e in t.get('l', [])] == [54452, 44430],
          "toys: the total beside what the game's filter shows, in the filter's order", t)
    tl = (t.get('l') or [{}])[0]
    check(tl.get('h') is True and tl.get('f') is True and tl.get('tl') == ['Use: Summons a portal.', '1 hour cooldown'],
          "toy: has it, favorite, its tooltip lines after the name (cleaned)", tl)
    check((t.get('l') or [{}, {}])[1].get('h') is None, "toy: one not owned says so (no h)", t.get('l'))
    h = c.get('h') or {}
    check(h.get('on') is True and [e['id'] for e in h.get('l', [])] == [122349, 122350] and h['l'][0].get('h') is True and h['l'][1].get('h') is None,
          "heirlooms: the tab is on, each with has / not", h)
    a = c.get('a') or []
    check(len(a) == 1 and a[0]['n'] == 'Head' and a[0]['k'] == 3, "appearances: categories with a collected look only (Shoulder has none), the game's count", a)
    check(a and a[0]['l'] == [[502, 5020 + 3000], [500, 5000 + 3000]], "looks: collected, not the hide visual, by the game's order, with an icon",
          a and a[0]['l'])
    check(a and a[0].get('w') == [502], "the worn look is marked", a and a[0].get('w'))
    door = c.get('door') or {}
    check(door.get('row') == 'aurapick' and isinstance(door.get('open'), int) and isinstance(door.get('close'), int) and door.get('pad'),
          "the door: aurapick and its two keys' columns, the pad's grid", {k: door.get(k) for k in ('row', 'open', 'close')})
    words = c.get('str') or {}
    check(words.get('TOY_BOX') == 'Toy Box' and words.get('WARDROBE') == 'Appearances', "the game's words", words)
    L.execute('WowCompanion.collections.mark("t"); runTimers(NOW + 2)')
    check(L.eval('TIPS_READ') == 2, "a toy's tooltip is read once per toy (cached after)", L.eval('TIPS_READ'))

    # heirlooms off: the tab's part says so and nothing else
    L.execute('HEIRLOOMS_ON = false; WowCompanion.collections.mark("h"); runTimers(NOW + 2)')
    h2 = merged(coll(L, 0)).get('h')
    check(h2 == {'on': False}, "heirlooms: off when the game has no tab", h2)
    L.execute('HEIRLOOMS_ON = true; WowCompanion.collections.mark("h"); runTimers(NOW + 2)')

    # ------------------------------------------------------------ c: a fight
    n0 = int(L.eval('#SENT'))
    L.execute('fire("PLAYER_REGEN_DISABLED"); COMBAT = true; runTimers(NOW + 2)')   # (the game: the event, then the lockdown)
    L.execute('MOUNTDATA[6][7] = false; fire("NEW_MOUNT_ADDED"); MOUNTED = true; fire("PLAYER_MOUNT_DISPLAY_CHANGED"); runTimers(NOW + 2)')
    fc = coll(L, n0)
    check(all('m' not in (d.get('c') or {}) for d in fc), "a fight: the mount list is not walked", [list((d.get('c') or {}).keys()) for d in fc])
    check(bool(fc) and any(d.get("combat") for d in fc), "a fight: the document says so", fc)
    L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 2)')
    after = merged(coll(L, n0)).get('m') or []
    check(any(e['id'] == 6 and e.get('f') is None for e in after), "the fight's end: the list is read again (the new favorite state)", after)
    check(int(L.eval('#VIOL')) == 0, "no lockdown breach", list(L.eval('VIOL').values()))

    # ------------------------------------------------------------ d: the door and the controller
    col_open, col_close = door.get('open'), door.get('close')
    n1 = int(L.eval('#SENT'))
    ok = L.eval('hwTap("aurapick", %d)' % col_open)
    check(ok, "the copen cell exists on aurapick", ok)
    L.execute('runTimers(NOW + 1)')
    holder = L.eval('WowCompanion.capture.state().holder')
    check(holder == 'collections', "copen: the room holds the controller as the guest 'collections'", holder)
    full = [d for d in coll(L, n1) if d.get('full')]
    check(full and set(['m', 'p', 't', 'a']) <= set(full[0].get('c') or {}), "copen: every part goes out once more (full)", full and sorted(full[0]['c']))
    ctl = merged(coll(L, n1)).get('ctl') or {}
    check(ctl.get('held') is True and ctl.get('want') is True, "ctl: held, wanted", ctl)
    n2 = int(L.eval('#SENT'))
    L.execute('hwPress("PADDDOWN")')
    pads = docs(L, n2, 'collpad')
    check(pads and pads[0].get('k') == 'PADDDOWN' and pads[0].get('n') == 1, "a press goes out as collpad (the app moves the cursor)", pads)
    L.execute('hwPress("PAD1")')
    pads = docs(L, n2, 'collpad')
    check(len(pads) == 2 and pads[1].get('k') == 'PAD1', "A goes out too (no game action in step 1)", pads)
    # Auras' own emit (a buff change) retains only its buffs: the door's keys stay
    L.execute('pcall(function() WowCompanion.auras.emit(true) end); runTimers(NOW + 1)')
    same = (L.eval('WowCompanion.pad.slotFor("aura", "copen")'), L.eval('WowCompanion.pad.slotFor("aura", "cclose")'))
    check(same == (col_open, col_close), "Auras' retain keeps the two keys", same)
    n3 = int(L.eval('#SENT'))
    L.eval('hwTap("aurapick", %d)' % col_close)
    L.execute('runTimers(NOW + 1)')
    holder = L.eval('WowCompanion.capture.state().holder')
    check(holder != 'collections', "cclose: the room lets go", holder)
    ctl = merged(coll(L, n3)).get('ctl') or {}
    check(not ctl.get('held') and not ctl.get('want'), "ctl: not held, not wanted", ctl)

    # ------------------------------------------------------------ b: read-only, all through
    check(int(L.eval('#WRITES')) == 0, "READ-ONLY: no journal setter, favorite, summon or toy use", list(L.eval('WRITES').values()))
    check(int(L.eval('#SPY')) == 0, "no CVar / binding / macro / Blizzard window call", list(L.eval('SPY').values()))

    dump = os.environ.get('COLL_DUMP')
    if dump:
        with open(dump, 'w', encoding='utf-8') as f:
            json.dump(merged(coll(L)), f, indent=1)
        print('wrote', dump)

    print(('ALL PASS (%d checks)' % passes) if not fails else ('%d FAILED (of %d)' % (fails, passes + fails)))
    return 1 if fails else 0


if __name__ == '__main__':
    sys.exit(main())

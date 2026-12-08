"""THE DUNGEON ATLAS'S DATA (feat/dungeon-atlas; the user, 2026-12-07: "build our own dungeon atlas ... and then making our own interface
for it"; their picks: our own table when the game's journal does not answer, the bake's floor plans, pins from cMaNGOS for the Classic
dungeons and hand-placed for Forever's). Writes companion/app/src/main/assets/dungeons/dungeons.json from the hand table below, checked
against the game's own tables and QuestieDB (read-only, nothing copied to C:):

    python -B tools/dungeon_atlas_build.py [--check] [--cmangos <ClassicDB .sql or .sql.gz>]

Sources (E:, read only): the game's Map / AreaTable / WMOAreaTable (E:/safepath-work/db2, build 1.60.1.70450) for the map ids, the
dungeon areas and every subzone name; QuestieDB 1.0.6 Forever (GPL-3, E:/wc-research/questiedb-1.0.6) for the entrances (its
support/Forever/Zones/dungeons.lua + areaIdToUiMapId.lua) and the check that every boss is an NPC of that dungeon. The bosses' order,
the wings and the level ranges are ours (the Classic dungeons as the game's 1.12 data has them; Forever's from QuestieDB's quests).
PINS (phase 2): every boss and rare carries "pin": {x, y, z} (world yards on the dungeon's map) or "unplaced". The Classic dungeons'
come from a cMaNGOS classic-db dump (GPL-2; --cmangos, read with tools/cmangos_pins.py: a name is placed only where its spawns on
that map are one spot), Forever's from FOREVER_PINS (hand-placed); without either, "unplaced". Nothing is guessed.
--check only checks (no write). Exit code 1 on any failure."""
import json
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
OUT = os.path.join(ROOT, 'companion', 'app', 'src', 'main', 'assets', 'dungeons', 'dungeons.json')
DB2 = 'E:/safepath-work/db2'
QDB = 'E:/wc-research/questiedb-1.0.6/QuestieDB'
ICONS = 'C:/Users/Jrees/wow-companion/tools/icons'

# ---------------------------------------------------------------- the hand table
# key: (id, map, area (the dungeon's own area on its map), alt areas (QuestieDB's ids for it: quests, entrances), name, [lo, hi], kind, floors, bosses, rares)
# floors: [(floor id, name, [subzones])]; a subzone that is the dungeon's own name keeps the floor shown (no switch)
# bosses: [(name, floor id)] in the order a group meets them
C, F = 'classic', 'forever'
DUNGEONS = [
    ('rfc', 389, 2437, [], 'Ragefire Chasm', [13, 18], C,
     [('main', 'Ragefire Chasm', ['Ragefire Chasm'])],
     [('Oggleflint', 'main'), ('Taragaman the Hungerer', 'main'), ('Jergosh the Invoker', 'main'), ('Bazzalan', 'main')],
     []),
    ('wc', 43, 718, [], 'Wailing Caverns', [17, 24], C,
     [('main', 'Wailing Caverns', ['The Wailing Caverns', 'Wailing Caverns', 'Cavern of Mists', 'Screaming Gully', "Dreamer's Rock",
                                   'Pit of Fangs', 'Crag of the Everliving'])],
     [('Lady Anacondra', 'main'), ('Lord Cobrahn', 'main'), ('Kresh', 'main'), ('Lord Pythas', 'main'), ('Skum', 'main'),
      ('Lord Serpentis', 'main'), ('Verdan the Everliving', 'main'), ('Mutanus the Devourer', 'main')],
     ['Deviate Faerie Dragon']),
    ('dm', 36, 1581, [10029], 'The Deadmines', [17, 26], C,
     [('main', 'The Deadmines', ['The Deadmines', 'Goblin Foundry', 'Mast Room', 'Ironclad Cove'])],
     [("Rhahk'Zor", 'main'), ("Sneed's Shredder", 'main'), ('Gilnid', 'main'), ('Mr. Smite', 'main'), ('Captain Greenskin', 'main'),
      ('Edwin VanCleef', 'main'), ('Cookie', 'main')],
     ['Miner Johnson']),
    ('sfk', 33, 209, [10014, 10015, 10016, 10017, 10018, 10019], 'Shadowfang Keep', [22, 30], C,
     [('main', 'Shadowfang Keep', ['Shadowfang Keep'])],
     [('Rethilgore', 'main'), ('Razorclaw the Butcher', 'main'), ('Baron Silverlaine', 'main'), ('Commander Springvale', 'main'),
      ('Odo the Blindwatcher', 'main'), ('Fenrus the Devourer', 'main'), ('Wolf Master Nandos', 'main'), ('Archmage Arugal', 'main')],
     ['Deathsworn Captain']),
    ('bfd', 48, 719, [10020, 10021], 'Blackfathom Deeps', [24, 32], C,
     [('main', 'Blackfathom Deeps', ['Blackfathom Deeps', "The Pool of Ask'ar", 'The Drowned Sacellum', 'Moonshrine Ruins',
                                     'Moonshrine Sanctum', 'The Forgotten Pool', "Aku'mai's Lair"])],
     [('Ghamoo-ra', 'main'), ('Lady Sarevess', 'main'), ('Gelihast', 'main'), ('Lorgus Jett', 'main'), ('Baron Aquanis', 'main'),
      ('Twilight Lord Kelris', 'main'), ("Old Serra'kis", 'main'), ("Aku'mai", 'main')],
     []),
    ('stocks', 34, 717, [], 'The Stockade', [24, 32], C,
     [('main', 'The Stockade', ['Stormwind Stockade', 'The Stockade'])],
     [('Targorr the Dread', 'main'), ('Kam Deepfury', 'main'), ('Hamhock', 'main'), ('Bazil Thredd', 'main'), ('Dextren Ward', 'main')],
     ['Bruegal Ironknuckle']),
    ('gnomer', 90, 721, [133, 10030, 10031, 10032], 'Gnomeregan', [29, 38], C,
     [('main', 'Gnomeregan', ['Gnomeregan', 'Train Depot', 'Loading Room', 'Workshop Entrance', "Tinkers' Court", 'The Hall of Gears',
                              'The Dormitory', 'The Clean Zone', 'Engineering Labs', 'Launch Bay', 'The Clockwerk Run'])],
     [('Grubbis', 'main'), ('Viscous Fallout', 'main'), ('Electrocutioner 6000', 'main'), ('Crowd Pummeler 9-60', 'main'),
      ('Mekgineer Thermaplugg', 'main')],
     ['Dark Iron Ambassador']),
    ('rfk', 47, 491, [1717], 'Razorfen Kraul', [29, 38], C,
     [('main', 'Razorfen Kraul', ['Razorfen Kraul'])],
     [('Roogug', 'main'), ('Aggem Thorncurse', 'main'), ('Death Speaker Jargba', 'main'), ('Overlord Ramtusk', 'main'),
      ('Agathelos the Raging', 'main'), ('Charlga Razorflank', 'main')],
     ['Blind Hunter', 'Earthcaller Halmgar']),
    ('sm', 189, 796, [6109, 6386, 10008, 10009, 10010], 'Scarlet Monastery', [26, 45], C,
     [('gy', 'Graveyard', ['Chamber of Atonement', "Honor's Tomb", 'Forlorn Cloister']),
      ('lib', 'Library', ['Gallery of Treasures', 'Athenaeum', "Huntsman's Cloister"]),
      ('arm', 'Armory', ['Hall of Champions', "Footman's Armory", 'Training Grounds', "Crusader's Armory", 'The Grand Vestibule']),
      ('cath', 'Cathedral', ["Crusader's Chapel", 'Chapel Gardens', 'The Scarlet Basilica'])],
     [('Interrogator Vishas', 'gy'), ('Bloodmage Thalnos', 'gy'), ('Houndmaster Loksey', 'lib'), ('Arcanist Doan', 'lib'),
      ('Herod', 'arm'), ('High Inquisitor Fairbanks', 'cath'), ('Scarlet Commander Mograine', 'cath'),
      ('High Inquisitor Whitemane', 'cath')],
     ['Azshir the Sleepless', 'Fallen Champion', 'Ironspine']),
    ('rfd', 129, 722, [], 'Razorfen Downs', [37, 46], C,
     [('main', 'Razorfen Downs', ['Razorfen Downs', 'Spiral of Thorns', 'The Bone Pile', "The Caller's Chamber", 'The Murder Pens'])],
     [("Tuten'kash", 'main'), ('Mordresh Fire Eye', 'main'), ('Glutton', 'main'), ('Amnennar the Coldbringer', 'main')],
     ['Ragglesnout']),
    ('ulda', 70, 1337, [1517, 10033], 'Uldaman', [41, 51], C,
     [('main', 'Uldaman', ['Uldaman', 'Excavation Center', 'Hall of the Keepers', 'North Common Hall', 'South Common Hall',
                           'The Sealed Hall', 'Dig One', 'Echomok Cavern'])],
     [('Revelosh', 'main'), ('Baelog', 'main'), ('Ironaya', 'main'), ('Obsidian Sentinel', 'main'), ('Ancient Stone Keeper', 'main'),
      ('Galgann Firehammer', 'main'), ('Grimlok', 'main'), ('Archaedas', 'main')],
     []),
    ('zf', 209, 1176, [978], "Zul'Farrak", [44, 54], C,
     [('main', "Zul'Farrak", ["Zul'Farrak"])],
     [("Antu'sul", 'main'), ('Theka the Martyr', 'main'), ("Witch Doctor Zum'rah", 'main'), ('Nekrum Gutchewer', 'main'),
      ("Shadowpriest Sezz'ziz", 'main'), ('Sergeant Bly', 'main'), ('Hydromancer Velratha', 'main'), ("Gahz'rilla", 'main'),
      ('Chief Ukorz Sandscalp', 'main'), ('Ruuzlu', 'main')],
     ['Zerillis', 'Sandarr Dunereaver']),
    ('mara', 349, 2100, [10000], 'Maraudon', [46, 55], C,
     [('orange', 'Orange crystals', ['The Wicked Grotto', 'Ambershard Cavern']),
      ('purple', 'Purple crystals', ['Foulspore Cavern', 'Shadowshard Cavern', 'Vyletongue Seat']),
      ('inner', 'Inner Maraudon', ['Earth Song Falls', "Zaetar's Grave", 'Poison Falls', 'The Noxious Hollow',
                                   'Shrine of the Five Khans'])],
     [('Noxxion', 'orange'), ('Razorlash', 'orange'), ('Lord Vyletongue', 'purple'), ('Celebras the Cursed', 'inner'),
      ('Landslide', 'inner'), ('Tinkerer Gizlock', 'inner'), ('Rotgrip', 'inner'), ('Princess Theradras', 'inner')],
     ['Meshlok the Harvester']),
    ('st', 109, 1417, [1477], "The Temple of Atal'Hakkar", [50, 56], C,
     [('upper', 'Upper ring', ['Chamber of Blood', 'The Broken Hall', 'The Butchery', 'Hall of Ritual', 'Hall of Faces', 'Hall of Bones',
                               'Den of the Unholy', 'Hall of Masks', 'Den of the Caller']),
      ('lower', 'Sanctum', ['Sanctum of the Fallen God', 'Lair of the Chosen', 'The Pit of Sacrifice', 'Hall of the Cursed',
                            'Chamber of the Dreamer', 'The Pit of Refuse', 'Hall of Serpents'])],
     [("Atal'alarion", 'lower'), ('Dreamscythe', 'upper'), ('Weaver', 'upper'), ("Jammal'an the Prophet", 'lower'),
      ('Ogom the Wretched', 'lower'), ('Morphaz', 'upper'), ('Hazzas', 'upper'), ('Shade of Eranikus', 'lower'),
      ('Avatar of Hakkar', 'lower')],
     []),
    ('brd', 230, 17803, [1584, 1585], 'Blackrock Depths', [52, 60], C,
     [('main', 'Blackrock Depths', ['Blackrock Depths', 'Detention Block', 'Halls of the Law', 'East Garrison', 'Ring of the Law',
                                    'Shrine of Thaurissan', 'Dark Iron Highway', 'Shadowforge City', 'West Garrison', 'The Grim Guzzler',
                                    'The Domicile', 'The Black Vault', 'Hall of Crafting', 'Chamber of Enchantment', 'Mold Foundry',
                                    'The Molten Bridge', 'The Lyceum', 'The Iron Hall', 'The Imperial Seat', 'The Manufactory',
                                    "Summoners' Tomb"])],
     [('High Interrogator Gerstahn', 'main'), ('Lord Roccor', 'main'), ('Houndmaster Grebmar', 'main'), ('Pyromancer Loregrain', 'main'),
      ('Lord Incendius', 'main'), ('Warder Stilgiss', 'main'), ('Fineous Darkvire', 'main'), ("Bael'Gar", 'main'),
      ('General Angerforge', 'main'), ('Golem Lord Argelmach', 'main'), ('Hurley Blackbreath', 'main'), ('Phalanx', 'main'),
      ('Ribbly Screwspigot', 'main'), ('Plugger Spazzring', 'main'), ('Ambassador Flamelash', 'main'), ('Magmus', 'main'),
      ('Emperor Dagran Thaurissan', 'main')],
     []),
    ('brs', 229, 17804, [1583, 10003, 10004, 10005, 10006, 10007], 'Blackrock Spire', [55, 60], C,
     [('lower', 'Lower Spire', ['Hordemar City', "Tazz'Alor", "Mok'Doom", 'Skitterweb Tunnels', "Halycon's Lair", 'The Storehouse',
                                'Spire Throne', 'Chamber of Battle']),
      ('upper', 'Upper Spire', ['Dragonspire Hall', 'Hall of Binding', 'The Rookery', 'Blackrock Stadium', 'The Furnace',
                                'Hall of Blackhand'])],
     [('Highlord Omokk', 'lower'), ("Shadow Hunter Vosh'gajin", 'lower'), ('War Master Voone', 'lower'),
      ('Mother Smolderweb', 'lower'), ('Urok Doomhowl', 'lower'), ('Quartermaster Zigris', 'lower'), ('Halycon', 'lower'),
      ('Gizrul the Slavener', 'lower'), ('Overlord Wyrmthalak', 'lower'), ('Pyroguard Emberseer', 'upper'),
      ('Solakar Flamewreath', 'upper'), ('Warchief Rend Blackhand', 'upper'), ('The Beast', 'upper'), ('General Drakkisath', 'upper')],
     []),
    ('dire', 429, 2557, [10023, 10024, 10025, 10026, 10027], 'Dire Maul', [55, 60], C,
     [('east', 'East', []), ('west', 'West', ['Eldreth Row']), ('north', 'North', [])],
     [('Pusillin', 'east'), ('Zevrim Thornhoof', 'east'), ('Hydrospawn', 'east'), ('Lethtendris', 'east'),
      ('Alzzin the Wildshaper', 'east'), ('Tendris Warpwood', 'west'), ('Illyanna Ravenoak', 'west'), ('Magister Kalendris', 'west'),
      ("Immol'thar", 'west'), ('Prince Tortheldrin', 'west'), ("Guard Mol'dar", 'north'), ('Stomper Kreeg', 'north'),
      ('Guard Fengus', 'north'), ("Guard Slip'kik", 'north'), ('Captain Kromcrush', 'north'), ('King Gordok', 'north')],
     []),
    ('scholo', 289, 2057, [10011, 10012, 10013], 'Scholomance', [58, 60], C,
     [('main', 'Scholomance', ['Scholomance', 'Hall of the Damned', 'Hall of Secrets', 'The Coven', 'The Shadow Vault',
                               'Vault of the Ravenian', 'The Reliquary', 'Chamber of Summoning', 'The Viewing Room', 'The Great Ossuary',
                               'The Laboratory', "Headmaster's Study", 'Barov Family Vault'])],
     [('Kirtonos the Herald', 'main'), ('Jandice Barov', 'main'), ('Rattlegore', 'main'), ('Marduk Blackpool', 'main'),
      ('Vectus', 'main'), ('Ras Frostwhisper', 'main'), ('Instructor Malicia', 'main'), ('Doctor Theolen Krastinov', 'main'),
      ('Lorekeeper Polkelt', 'main'), ('The Ravenian', 'main'), ('Lord Alexei Barov', 'main'), ('Lady Illucia Barov', 'main'),
      ('Darkmaster Gandling', 'main')],
     []),
    ('strat', 329, 2017, [], 'Stratholme', [58, 60], C,
     [('live', 'Main Gate', ['Main Gate', "King's Square", 'Market Row', 'Festival Lane', "Crusaders' Square", 'The Scarlet Bastion',
                             'The Hall of Lights', 'The Crimson Throne', 'Alonsus Chapel', 'Gallery of Treasures', "Footman's Armory",
                             'Athenaeum', 'The Hoard']),
      ('undead', 'Service Entrance', ['Service Entrance', "Elders' Square", 'The Gauntlet', 'Slaughter Square', 'The Slaughter House'])],
     [('The Unforgiven', 'live'), ('Timmy the Cruel', 'live'), ('Malor the Zealous', 'live'), ('Cannon Master Willey', 'live'),
      ('Archivist Galford', 'live'), ('Balnazzar', 'live'), ('Magistrate Barthilas', 'undead'), ("Nerub'enkan", 'undead'),
      ('Baroness Anastari', 'undead'), ('Maleki the Pallid', 'undead'), ('Ramstein the Gorger', 'undead'), ('Baron Rivendare', 'undead')],
     []),
    # ---- Forever's own (no cMaNGOS data): the bosses QuestieDB knows in them, order not known (the game's journal fills it when it
    # answers: the EJ probe). seen: an entrance in QuestieDB. The last five are dungeon maps in the game's Map table with nothing else
    # known yet (seen False: the list leaves them out; entering one still opens its page)
    ('dfc', 2784, 15475, [15540], 'Demon Fall Canyon', None, F, [('main', 'Demon Fall Canyon', ['Demon Fall Canyon', 'Demon Fall Barrow'])], [], []),
    ('andorhal', 2807, 15828, [], 'The Burning of Andorhal', None, F, [('main', 'The Burning of Andorhal', ['The Burning of Andorhal'])], [], []),
    ('kcrypts', 2875, 16074, [], 'Karazhan Crypts', None, F, [('main', 'Karazhan Crypts', ['Karazhan Crypts'])], [], []),
    ('dalaran', 2959, 16544, [16560, 16558, 16559], 'City of Dalaran', [24, 33], F,
     [('main', 'City of Dalaran', ['City of Dalaran', 'Dalaran', 'Fel Grove'])], [], []),
    ('lordaeron', 2999, 16611, [], 'Ruins of Lordaeron', [15, 22], F,
     [('main', 'Ruins of Lordaeron', ['Ruins of Lordaeron', "King's Alley", 'Lordaeron Graveyard', 'Lordamere Overlook', 'Market Street'])],
     [("Rath'mael", 'main'), ('The Baron', 'main')], []),
    ('wetdig', 2998, 16732, [], 'Excavation Site: Wetlands', [24, 31], F,
     [('main', 'Excavation Site: Wetlands', ['Excavation Site: Wetlands', 'Lost Marsh', "Stalker's Thicket", 'Site of the Guardian',
                                             'Lost Dig Site'])], [], []),
    ('thanes', 3065, 16919, [], 'The Hall of Thanes', [9, 16], F, [('main', 'The Hall of Thanes', ['The Hall of Thanes'])],
     [('Durgen Dirgehammer', 'main')], []),
    ('shadowhold', 2806, 16362, [], 'Shadow Hold', None, F, [('main', 'Shadow Hold', ['Shadow Hold'])], [], []),
    ('mistmantle', 3109, 17191, [], 'Manor Mistmantle', None, F, [('main', 'Manor Mistmantle', ['Manor Mistmantle'])], [], []),
    ('starfall', 2817, 15938, [], 'Starfall Barrow Den', None, F, [('main', 'Starfall Village', ['Starfall Village'])], [], []),
    ('scarab', 2902, 16295, [], 'The Scarab Dais', None, F, [('main', 'The Scarab Dais', ['The Scarab Dais'])], [], []),
    ('naxx5', 2921, 16394, [], 'Naxxramas', None, F, [('main', 'Naxxramas', ['Naxxramas'])], [], []),
]
UNSEEN = {'shadowhold', 'mistmantle', 'starfall', 'scarab', 'naxx5'}
# hand-placed pins for Forever's dungeons: {(dungeon id, name): {'x', 'y', 'z'}} (world yards, read in the game by the user; none yet)
FOREVER_PINS = {}
# quest objects to pin: {dungeon id: [(object name, floor id)]} (gameobject names as cMaNGOS / the game has them; none listed yet)
OBJECTS = {}
ABOUT = [
    "DS Forever's dungeon atlas data (GPL-3, with the app). Written by tools/dungeon_atlas_build.py; checked by tools/test_dungeon_atlas_data.py.",
    "Map ids, dungeon areas and subzone names: the game's own Map / AreaTable / WMOAreaTable (1.60.1.70450).",
    "Entrances: QuestieDB (GPL-3, https://github.com/Questie/QuestieDB) support/Forever/Zones/dungeons.lua, Forever percentages.",
    "Boss order, wings and Classic level ranges: ours. Forever level ranges: QuestieDB's quests in each dungeon.",
    "Pins (x, y, z: world yards on the dungeon's map): cMaNGOS classic-db (GPL-2, https://github.com/cmangos/classic-db) for the Classic "
    "dungeons; ours, hand-placed, for Forever's. A thing with no position is 'unplaced'; nothing is guessed.",
]


def fail(msg):
    print('FAIL ' + msg)
    return 1


def qdb_entrances():
    """{area: [(uiMap, x, y)]} from QuestieDB's Forever dungeons.lua (the base table, not the later-expansion overrides)"""
    src = open(os.path.join(QDB, 'support', 'Forever', 'Zones', 'dungeons.lua'), encoding='utf-8').read()
    base = src.split('\n}\n', 1)[0]
    ui = {}
    for m in re.finditer(r'^\s*\[(\d+)\]\s*=\s*(\d+),', open(os.path.join(QDB, 'support', 'Forever', 'Zones', 'areaIdToUiMapId.lua'),
                                                            encoding='utf-8').read(), re.M):
        ui.setdefault(int(m.group(1)), int(m.group(2)))
    out = {}
    for m in re.finditer(r'^\s*\[(\d+)\]\s*=\s*\{"[^"]*",[^\n]*?,(\d+),\{(.*)\}\},', base, re.M):
        area = int(m.group(1))
        pts = []
        for p in re.finditer(r'\{(\d+),\s*([\d.]+),\s*([\d.]+)\}', m.group(3)):
            z = int(p.group(1))
            if z in ui and ui[z] > 0:
                pts.append((ui[z], round(float(p.group(2)) / 100.0, 4), round(float(p.group(3)) / 100.0, 4)))
        out[area] = pts
    return out


def qdb_npcs():
    """{area: {name: rank}} for every QuestieDB Forever NPC with a spawn in that area"""
    sys.path.insert(0, HERE)
    import qdb_baked
    meta = qdb_baked.load(os.path.join(QDB, 'QuestieDB_Forever.toc'))
    out = {}
    for nid in qdb_baked.ids(meta, 'Npc'):
        row = qdb_baked.row(meta, 'Npc', nid)
        name = row.get(1)
        if not name:
            continue
        sp = qdb_baked.dec(meta, 'X-Npc-%d-7' % nid)
        areas = set(sp.keys()) if isinstance(sp, dict) else set()
        if isinstance(row.get(9), int):
            areas.add(row.get(9))
        for a in areas:
            out.setdefault(a, {})[name] = row.get(6)
    return out


def game_names():
    sys.path.insert(0, ICONS)
    import db2
    maps = {r[0]: r[1] for r in db2.DB2(os.path.join(DB2, 'Map.db2')).rows(strings=(0, 1))}
    areas = {r[0]: r[1] for r in db2.DB2(os.path.join(DB2, 'AreaTable.db2')).rows(strings=(0, 1))}
    wmo = {r[1][0].strip() for r in db2.DB2(os.path.join(DB2, 'WMOAreaTable.db2')).rows(strings=(0,)) if r[1][0]}
    return maps, areas, wmo | {v[1].strip() for v in areas.values()}


def cmangos():
    """the cMaNGOS dump named by --cmangos, or None"""
    if '--cmangos' not in sys.argv:
        return None
    path = sys.argv[sys.argv.index('--cmangos') + 1]
    sys.path.insert(0, HERE)
    from cmangos_pins import Dump
    return Dump(path)


def pin_of(dump, kind, mp, did, name, what='npc'):
    if kind == F:
        return FOREVER_PINS.get((did, name), 'unplaced')
    return dump.place(mp, name, what) if dump is not None else 'unplaced'


def build():
    bad = 0
    dump = cmangos()
    maps, areas, names = game_names()
    ents = qdb_entrances()
    npcs = qdb_npcs()
    out = []
    for (did, mp, area, alt, name, lv, kind, floors, bosses, rares) in DUNGEONS:
        m = maps.get(mp)
        if not m or m[8] != 1:
            bad += fail('%s: map %s is not a dungeon in Map.db2' % (did, mp))
        if areas.get(area, [None, None, None])[2] != mp:
            bad += fail('%s: area %s is not on map %s' % (did, area, mp))
        fl = []
        for fid, fname, subs in floors:
            for s in subs:
                if s not in names:
                    bad += fail('%s: subzone %r is not in the game tables' % (did, s))
            fl.append({'id': fid, 'name': fname, 'sub': subs})
        fids = {f['id'] for f in fl}
        known = {}
        for a in [area] + alt:
            known.update(npcs.get(a, {}))
        bl = []
        for bn, bf in bosses:
            if bf not in fids:
                bad += fail('%s: boss %s on unknown floor %s' % (did, bn, bf))
            b = {'n': bn, 'f': bf, 'pin': pin_of(dump, kind, mp, did, bn)}
            if bn not in known:
                print('NOTE %s: boss %r is not a QuestieDB NPC of the dungeon' % (did, bn))
                b['qdb'] = False
            bl.append(b)
        d = {'id': did, 'map': mp, 'area': area, 'areas': alt, 'name': name, 'lv': lv, 'kind': kind,
             'seen': did not in UNSEEN, 'floors': fl, 'bosses': bl, 'bossOrder': 'ours' if kind == C else 'unknown',
             'ent': [{'m': e[0], 'x': e[1], 'y': e[2]} for e in next((ents[a] for a in [area] + alt if ents.get(a)), [])],
             'rares': [{'n': r, 'pin': pin_of(dump, kind, mp, did, r)} for r in rares],
             'objects': [{'n': o, 'f': of, 'pin': pin_of(dump, kind, mp, did, o, 'obj')} for o, of in OBJECTS.get(did, [])]}
        out.append(d)
    return bad, {'about': ABOUT, 'version': 1, 'dungeons': out}


def write(doc):
    lines = ['{', '  "about": ' + json.dumps(doc['about'], ensure_ascii=False) + ',', '  "version": %d,' % doc['version'],
             '  "dungeons": [']
    ds = doc['dungeons']
    for i, d in enumerate(ds):
        lines.append('    ' + json.dumps(d, ensure_ascii=False, separators=(', ', ': ')) + (',' if i < len(ds) - 1 else ''))
    lines += ['  ]', '}', '']
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, 'w', encoding='utf-8', newline='\n') as f:
        f.write('\n'.join(lines))


if __name__ == '__main__':
    bad, doc = build()
    print('%d dungeons, %d problems' % (len(doc['dungeons']), bad))
    pins = [t.get('pin') for d in doc['dungeons'] for k in ('bosses', 'rares', 'objects') for t in d[k]]
    print('pins: %d placed, %d unplaced' % (sum(1 for p in pins if p != 'unplaced'), sum(1 for p in pins if p == 'unplaced')))
    if bad:
        sys.exit(1)
    if '--check' not in sys.argv:
        write(doc)
        print('wrote ' + OUT)

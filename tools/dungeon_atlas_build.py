"""THE DUNGEON ATLAS'S DATA (feat/dungeon-atlas; the user, 2026-12-07: "build our own dungeon atlas ... and then making our own interface
for it"; their picks: our own table when the game's journal does not answer, the bake's floor plans, pins from cMaNGOS for the Classic
dungeons and hand-placed for Forever's). Writes companion/app/src/main/assets/dungeons/dungeons.json from the hand table below:

    python -B tools/dungeon_atlas_build.py [--check] [--cmangos <ClassicDB .sql or .sql.gz>] [--fixture <runtime.json>]

THE RUNTIME SPLIT (test 1613; the user's pick after the zero-art check flagged the file: "Rework the atlas so those names are read from
the player's own game files at runtime"; their words then: "Start the atlas"). The shipped file carries NO game-derived data: no dungeon
name, no map id, no area, no subzone name. What ships: our own (the boss order, the wings, the Classic level ranges), QuestieDB's (GPL-3:
each dungeon's zone ids "qz" - its support/Forever/Zones/dungeons.lua keys and their alternatives, the join key - the entrances, Forever's
level ranges) and cMaNGOS classic-db's (GPL-2: the boss and rare names and their pins). A wing of a dungeon of several wings names its
subzones by the game's WMOAreaTable row ids ("w", numbers only: the join key, as assets/harvest's recipes key by the game's own ids); the
app reads the names behind every key from the player's own game files (DungeonAtlasStep: Map, AreaTable, WMOAreaTable) and keeps them in
its own storage (dungeons/runtime.json). The game's tables are read HERE only to pick those keys and to check the join lands where it
should (each dungeon on its map, each wing on its subzones), exactly as the app will.

Sources (E:, read only): the game's Map / AreaTable / WMOAreaTable (E:/safepath-work/db2, build 1.60.1.70450); QuestieDB 1.0.6 Forever
(GPL-3, E:/wc-research/questiedb-1.0.6) for the zone ids, the entrances (its dungeons.lua + areaIdToUiMapId.lua) and the check that every
boss is an NPC of that dungeon. PINS: every boss and rare carries "pin": {x, y, z} (world yards on the dungeon's map) or "unplaced". The
Classic dungeons' come from a cMaNGOS classic-db dump (GPL-2; --cmangos, read with tools/cmangos_pins.py: a name is placed only where its
spawns on that map are one spot); without --cmangos the pins already in dungeons.json are kept (they came from that dump on 2026-12-07);
Forever's from FOREVER_PINS (hand-placed); without either, "unplaced". Nothing is guessed.
--check only checks (no write). --fixture also writes the runtime read the app would make from this PC's tables (DungeonAtlas.Runtime's
JSON: the tests' fixture, dsforever/src/test/resources/dungeon-fixtures/runtime.json; never shipped). Exit code 1 on any failure."""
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

# the fields of the game's tables the app reads at runtime (DungeonAtlasStep; measured on the PC client, db2.py's field order)
MAP_NAME, MAP_TYPE, MAP_AREA = 1, 8, 10          # Map: MapName_lang, InstanceType (1 = a dungeon), AreaTableID
AREA_NAME, AREA_MAP = 1, 2                         # AreaTable: AreaName_lang, ContinentID
WMO_NAME, WMO_ID = 0, 2                            # WMOAreaTable: AreaName_lang, WMOID

# ---------------------------------------------------------------- the hand table
# (id, the map the runtime join must land on (checked here, NOT shipped), QuestieDB's dungeons.lua keys for it, [lo, hi], kind,
#  floors, bosses, rares). floors: [(floor id, our name (None: one floor, the app shows the dungeon's own name), [the game's subzone
#  names of that wing: read here only, to pick their WMOAreaTable keys])]; bosses: [(name, floor id)] in the order a group meets them
C, F = 'classic', 'forever'
DUNGEONS = [
    ('rfc', 389, [2437], [13, 18], C,
     [('main', None, [])],
     [('Oggleflint', 'main'), ('Taragaman the Hungerer', 'main'), ('Jergosh the Invoker', 'main'), ('Bazzalan', 'main')],
     []),
    ('wc', 43, [718], [17, 24], C,
     [('main', None, [])],
     [('Lady Anacondra', 'main'), ('Lord Cobrahn', 'main'), ('Kresh', 'main'), ('Lord Pythas', 'main'), ('Skum', 'main'), ('Lord Serpentis', 'main'), ('Verdan the Everliving', 'main'), ('Mutanus the Devourer', 'main')],
     ['Deviate Faerie Dragon']),
    ('dm', 36, [1581], [17, 26], C,
     [('main', None, [])],
     [("Rhahk'Zor", 'main'), ("Sneed's Shredder", 'main'), ('Gilnid', 'main'), ('Mr. Smite', 'main'), ('Captain Greenskin', 'main'), ('Edwin VanCleef', 'main'), ('Cookie', 'main')],
     ['Miner Johnson']),
    ('sfk', 33, [209], [22, 30], C,
     [('main', None, [])],
     [('Rethilgore', 'main'), ('Razorclaw the Butcher', 'main'), ('Baron Silverlaine', 'main'), ('Commander Springvale', 'main'), ('Odo the Blindwatcher', 'main'), ('Fenrus the Devourer', 'main'), ('Wolf Master Nandos', 'main'), ('Archmage Arugal', 'main')],
     ['Deathsworn Captain']),
    ('bfd', 48, [719], [24, 32], C,
     [('main', None, [])],
     [('Ghamoo-ra', 'main'), ('Lady Sarevess', 'main'), ('Gelihast', 'main'), ('Lorgus Jett', 'main'), ('Baron Aquanis', 'main'), ('Twilight Lord Kelris', 'main'), ("Old Serra'kis", 'main'), ("Aku'mai", 'main')],
     []),
    ('stocks', 34, [717], [24, 32], C,
     [('main', None, [])],
     [('Targorr the Dread', 'main'), ('Kam Deepfury', 'main'), ('Hamhock', 'main'), ('Bazil Thredd', 'main'), ('Dextren Ward', 'main')],
     ['Bruegal Ironknuckle']),
    ('gnomer', 90, [721], [29, 38], C,
     [('main', None, [])],
     [('Grubbis', 'main'), ('Viscous Fallout', 'main'), ('Electrocutioner 6000', 'main'), ('Crowd Pummeler 9-60', 'main'), ('Mekgineer Thermaplugg', 'main')],
     ['Dark Iron Ambassador']),
    ('rfk', 47, [491], [29, 38], C,
     [('main', None, [])],
     [('Roogug', 'main'), ('Aggem Thorncurse', 'main'), ('Death Speaker Jargba', 'main'), ('Overlord Ramtusk', 'main'), ('Agathelos the Raging', 'main'), ('Charlga Razorflank', 'main')],
     ['Blind Hunter', 'Earthcaller Halmgar']),
    ('sm', 189, [796], [26, 45], C,
     [('gy', 'Graveyard wing', ['Chamber of Atonement', "Honor's Tomb", 'Forlorn Cloister']), ('lib', 'Library wing', ['Gallery of Treasures', 'Athenaeum', "Huntsman's Cloister"]), ('arm', 'Armory wing', ['Hall of Champions', "Footman's Armory", 'Training Grounds', "Crusader's Armory", 'The Grand Vestibule']), ('cath', 'Cathedral wing', ["Crusader's Chapel", 'Chapel Gardens', 'The Scarlet Basilica'])],
     [('Interrogator Vishas', 'gy'), ('Bloodmage Thalnos', 'gy'), ('Houndmaster Loksey', 'lib'), ('Arcanist Doan', 'lib'), ('Herod', 'arm'), ('High Inquisitor Fairbanks', 'cath'), ('Scarlet Commander Mograine', 'cath'), ('High Inquisitor Whitemane', 'cath')],
     ['Azshir the Sleepless', 'Fallen Champion', 'Ironspine']),
    ('rfd', 129, [722], [37, 46], C,
     [('main', None, [])],
     [("Tuten'kash", 'main'), ('Mordresh Fire Eye', 'main'), ('Glutton', 'main'), ('Amnennar the Coldbringer', 'main')],
     ['Ragglesnout']),
    ('ulda', 70, [1337], [41, 51], C,
     [('main', None, [])],
     [('Revelosh', 'main'), ('Baelog', 'main'), ('Ironaya', 'main'), ('Obsidian Sentinel', 'main'), ('Ancient Stone Keeper', 'main'), ('Galgann Firehammer', 'main'), ('Grimlok', 'main'), ('Archaedas', 'main')],
     []),
    ('zf', 209, [1176], [44, 54], C,
     [('main', None, [])],
     [("Antu'sul", 'main'), ('Theka the Martyr', 'main'), ("Witch Doctor Zum'rah", 'main'), ('Nekrum Gutchewer', 'main'), ("Shadowpriest Sezz'ziz", 'main'), ('Sergeant Bly', 'main'), ('Hydromancer Velratha', 'main'), ("Gahz'rilla", 'main'), ('Chief Ukorz Sandscalp', 'main'), ('Ruuzlu', 'main')],
     ['Zerillis', 'Sandarr Dunereaver']),
    ('mara', 349, [2100], [46, 55], C,
     [('orange', 'Orange crystals', ['The Wicked Grotto', 'Ambershard Cavern']), ('purple', 'Purple crystals', ['Foulspore Cavern', 'Shadowshard Cavern', 'Vyletongue Seat']), ('inner', 'Inner Maraudon', ['Earth Song Falls', "Zaetar's Grave", 'Poison Falls', 'The Noxious Hollow', 'Shrine of the Five Khans'])],
     [('Noxxion', 'orange'), ('Razorlash', 'orange'), ('Lord Vyletongue', 'purple'), ('Celebras the Cursed', 'inner'), ('Landslide', 'inner'), ('Tinkerer Gizlock', 'inner'), ('Rotgrip', 'inner'), ('Princess Theradras', 'inner')],
     ['Meshlok the Harvester']),
    ('st', 109, [1477], [50, 56], C,
     [('upper', 'Upper ring', ['Chamber of Blood', 'The Broken Hall', 'The Butchery', 'Hall of Ritual', 'Hall of Faces', 'Hall of Bones', 'Den of the Unholy', 'Hall of Masks', 'Den of the Caller']), ('lower', 'Sanctum', ['Sanctum of the Fallen God', 'Lair of the Chosen', 'The Pit of Sacrifice', 'Hall of the Cursed', 'Chamber of the Dreamer', 'The Pit of Refuse', 'Hall of Serpents'])],
     [("Atal'alarion", 'lower'), ('Dreamscythe', 'upper'), ('Weaver', 'upper'), ("Jammal'an the Prophet", 'lower'), ('Ogom the Wretched', 'lower'), ('Morphaz', 'upper'), ('Hazzas', 'upper'), ('Shade of Eranikus', 'lower'), ('Avatar of Hakkar', 'lower')],
     []),
    ('brd', 230, [1584], [52, 60], C,
     [('main', None, [])],
     [('High Interrogator Gerstahn', 'main'), ('Lord Roccor', 'main'), ('Houndmaster Grebmar', 'main'), ('Pyromancer Loregrain', 'main'), ('Lord Incendius', 'main'), ('Warder Stilgiss', 'main'), ('Fineous Darkvire', 'main'), ("Bael'Gar", 'main'), ('General Angerforge', 'main'), ('Golem Lord Argelmach', 'main'), ('Hurley Blackbreath', 'main'), ('Phalanx', 'main'), ('Ribbly Screwspigot', 'main'), ('Plugger Spazzring', 'main'), ('Ambassador Flamelash', 'main'), ('Magmus', 'main'), ('Emperor Dagran Thaurissan', 'main')],
     []),
    ('brs', 229, [1583], [55, 60], C,
     [('lower', 'Lower Spire', ['Hordemar City', "Tazz'Alor", "Mok'Doom", 'Skitterweb Tunnels', "Halycon's Lair", 'The Storehouse', 'Spire Throne', 'Chamber of Battle']), ('upper', 'Upper Spire', ['Dragonspire Hall', 'Hall of Binding', 'The Rookery', 'Blackrock Stadium', 'The Furnace', 'Hall of Blackhand'])],
     [('Highlord Omokk', 'lower'), ("Shadow Hunter Vosh'gajin", 'lower'), ('War Master Voone', 'lower'), ('Mother Smolderweb', 'lower'), ('Urok Doomhowl', 'lower'), ('Quartermaster Zigris', 'lower'), ('Halycon', 'lower'), ('Gizrul the Slavener', 'lower'), ('Overlord Wyrmthalak', 'lower'), ('Pyroguard Emberseer', 'upper'), ('Solakar Flamewreath', 'upper'), ('Warchief Rend Blackhand', 'upper'), ('The Beast', 'upper'), ('General Drakkisath', 'upper')],
     []),
    ('dire', 429, [2557, 10023, 10024, 10025, 10026, 10027], [55, 60], C,
     [('east', 'East', []), ('west', 'West', ['Eldreth Row']), ('north', 'North', [])],
     [('Pusillin', 'east'), ('Zevrim Thornhoof', 'east'), ('Hydrospawn', 'east'), ('Lethtendris', 'east'), ('Alzzin the Wildshaper', 'east'), ('Tendris Warpwood', 'west'), ('Illyanna Ravenoak', 'west'), ('Magister Kalendris', 'west'), ("Immol'thar", 'west'), ('Prince Tortheldrin', 'west'), ("Guard Mol'dar", 'north'), ('Stomper Kreeg', 'north'), ('Guard Fengus', 'north'), ("Guard Slip'kik", 'north'), ('Captain Kromcrush', 'north'), ('King Gordok', 'north')],
     []),
    ('scholo', 289, [2057], [58, 60], C,
     [('main', None, [])],
     [('Kirtonos the Herald', 'main'), ('Jandice Barov', 'main'), ('Rattlegore', 'main'), ('Marduk Blackpool', 'main'), ('Vectus', 'main'), ('Ras Frostwhisper', 'main'), ('Instructor Malicia', 'main'), ('Doctor Theolen Krastinov', 'main'), ('Lorekeeper Polkelt', 'main'), ('The Ravenian', 'main'), ('Lord Alexei Barov', 'main'), ('Lady Illucia Barov', 'main'), ('Darkmaster Gandling', 'main')],
     []),
    ('strat', 329, [2017], [58, 60], C,
     [('live', 'Living side', ['Main Gate', "King's Square", 'Market Row', 'Festival Lane', "Crusaders' Square", 'The Scarlet Bastion', 'The Hall of Lights', 'The Crimson Throne', 'Alonsus Chapel', 'Gallery of Treasures', "Footman's Armory", 'Athenaeum', 'The Hoard']), ('undead', 'Undead side', ['Service Entrance', "Elders' Square", 'The Gauntlet', 'Slaughter Square', 'The Slaughter House'])],
     [('The Unforgiven', 'live'), ('Timmy the Cruel', 'live'), ('Malor the Zealous', 'live'), ('Cannon Master Willey', 'live'), ('Archivist Galford', 'live'), ('Balnazzar', 'live'), ('Magistrate Barthilas', 'undead'), ("Nerub'enkan", 'undead'), ('Baroness Anastari', 'undead'), ('Maleki the Pallid', 'undead'), ('Ramstein the Gorger', 'undead'), ('Baron Rivendare', 'undead')],
     []),
    ('dfc', 2784, [15475], None, F,
     [('main', None, [])],
     [],
     []),
    ('andorhal', 2807, [15828], None, F,
     [('main', None, [])],
     [],
     []),
    ('kcrypts', 2875, [16074], None, F,
     [('main', None, [])],
     [],
     []),
    ('dalaran', 2959, [16544], [24, 33], F,
     [('main', None, [])],
     [('Atrexis the Grave Knight', 'main'), ('Lyn the Ignored', 'main'), ('Mana Devourer', 'main'), ('Fel Ancient', 'main'), ('Unstable Sentinel', 'main'), ('Arcanic Enigma', 'main'), ('Arcane Anomaly', 'main'), ('Shade of the Archmage', 'main')],
     []),
    ('lordaeron', 2999, [16611], [15, 22], F,
     [('main', None, [])],
     [('Witherfang', 'main'), ('The Baron', 'main'), ('Viktor the Vile', 'main'), ('The Abandoned', 'main'), ('Bjork', 'main'), ("Rath'mael", 'main'), ('Lordaeron Captain', 'main')],
     []),
    ('wetdig', 2998, [16732], [24, 31], F,
     [('main', None, [])],
     [('Saltspine', 'main'), ('Shadetooth', 'main'), ('Relic Guardian', 'main'), ('Highland Horror', 'main')],
     []),
    ('thanes', 3065, [16919], [9, 16], F,
     [('main', None, [])],
     [('Faldrim Anvilmar', 'main'), ('Magmatus', 'main'), ('Plunder', 'main'), ('Durgen Dirgehammer', 'main')],
     []),
]
# the buildings (the game's WMOAreaTable WMOID) of each dungeon of several wings: a wing's subzone keys are picked among these
# (a subzone name like "Athenaeum" is in other buildings too). Looked up in the game's table, 2026-12-08
WMOS = {
    'sm': [959, 1629, 1630, 1631, 1632, 21122, 21127, 21128, 21129],
    'mara': [1376, 3233],
    'st': [1329, 1330, 10902, 16451, 21140],
    'brs': [2212, 21069],
    'dire': [3633, 21065],
    'strat': [1057, 3453, 3454, 21106, 21107],
}
# hand-placed pins for Forever's dungeons: {(dungeon id, name): {'x', 'y', 'z'}} (world yards, read in the game by the user; none yet)
FOREVER_PINS = {}
# quest objects to pin: {dungeon id: [(object name, floor id)]} (gameobject names as cMaNGOS has them; none listed yet)
OBJECTS = {}
ABOUT = [
    "DS Forever's dungeon atlas data (GPL-3, with the app). Written by tools/dungeon_atlas_build.py; checked by tools/test_dungeon_atlas_data.py.",
    "No game data here: the dungeons' names, their maps and their subzones' names are read by the app from the player's own game files "
    "(Map / AreaTable / WMOAreaTable) at runtime and kept in its own storage.",
    "qz: QuestieDB's zone ids for the dungeon (GPL-3, https://github.com/Questie/QuestieDB support/Forever/Zones/dungeons.lua), the join key "
    "to the game's tables. A wing's w: the game's WMOAreaTable row ids of its subzones, numbers only (the join key, as the app's harvest "
    "recipes key by the game's ids).",
    "Entrances: QuestieDB (GPL-3) dungeons.lua, Forever percentages.",
    "Boss order, wings and Classic level ranges: ours. Forever level ranges: QuestieDB's quests in each dungeon.",
    "Boss and rare names, pins (x, y, z: world yards on the dungeon's map): cMaNGOS classic-db (GPL-2, https://github.com/cmangos/classic-db) "
    "for the Classic dungeons; ours, hand-placed, for Forever's. A thing with no position is 'unplaced'; nothing is guessed.",
]
# the keys a shipped dungeon may carry (tools/test_dungeon_atlas_data.py checks no other: nothing runtime-only ships)
SHIPPED_KEYS = ('id', 'qz', 'lv', 'kind', 'floors', 'bosses', 'bossOrder', 'ent', 'rares', 'objects')
SHIPPED_FLOOR_KEYS = ('id', 'name', 'w')


def fail(msg):
    print('FAIL ' + msg)
    return 1


def qdb_dungeons():
    """{key: [alternatives]} and {area: [(uiMap, x, y)]} from QuestieDB's Forever dungeons.lua (the base table, not the overrides)"""
    src = open(os.path.join(QDB, 'support', 'Forever', 'Zones', 'dungeons.lua'), encoding='utf-8').read()
    base = src.split('\n}\n', 1)[0]
    ui = {}
    for m in re.finditer(r'^\s*\[(\d+)\]\s*=\s*(\d+),', open(os.path.join(QDB, 'support', 'Forever', 'Zones', 'areaIdToUiMapId.lua'),
                                                            encoding='utf-8').read(), re.M):
        ui.setdefault(int(m.group(1)), int(m.group(2)))
    alts, ents = {}, {}
    for m in re.finditer(r'^\s*\[(\d+)\]\s*=\s*\{"[^"]*",(nil|\{[\d,\s]*\}),(\d+),\{(.*)\}\},', base, re.M):
        area = int(m.group(1))
        alts[area] = [int(x) for x in re.findall(r'\d+', m.group(2))] if m.group(2) != 'nil' else []
        pts = []
        for p in re.finditer(r'\{(\d+),\s*([\d.]+),\s*([\d.]+)\}', m.group(4)):
            z = int(p.group(1))
            if z in ui and ui[z] > 0:
                pts.append((ui[z], round(float(p.group(2)) / 100.0, 4), round(float(p.group(3)) / 100.0, 4)))
        ents[area] = pts
    return alts, ents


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


def game_tables():
    """the game's Map, AreaTable and WMOAreaTable rows as the app reads them: {id: values}"""
    sys.path.insert(0, ICONS)
    import db2
    maps = {r[0]: r[1] for r in db2.DB2(os.path.join(DB2, 'Map.db2')).rows(strings=(0, 1))}
    areas = {r[0]: r[1] for r in db2.DB2(os.path.join(DB2, 'AreaTable.db2')).rows(strings=(0, 1))}
    wmo = {r[0]: r[1] for r in db2.DB2(os.path.join(DB2, 'WMOAreaTable.db2')).rows(strings=(0,))}
    return maps, areas, wmo


def resolve_map(qz, maps, areas):
    """THE APP'S RUNTIME JOIN (DungeonAtlas.resolveMap, the same rule): the first of [qz] that is a dungeon map's own area
    (Map.AreaTableID) or an area on a dungeon map (AreaTable.ContinentID) names the dungeon's map; None = not in these tables"""
    dungeon = {m for m, v in maps.items() if v[MAP_TYPE] == 1}
    for a in qz:
        for m in sorted(dungeon):
            if maps[m][MAP_AREA] == a:
                return m
        if a in areas and areas[a][AREA_MAP] in dungeon:
            return areas[a][AREA_MAP]
    return None


def table_names(maps, areas, wmo):
    """every name in the three tables (a shipped string must be none of them)"""
    out = set()
    for v in maps.values():
        out.add(str(v[MAP_NAME]).strip())
    for v in areas.values():
        out.add(str(v[AREA_NAME]).strip())
    for v in wmo.values():
        out.add(str(v[WMO_NAME]).strip())
    out.discard('')
    return out


def runtime_doc(doc, maps, areas, wmo):
    """the runtime read the app makes (DungeonAtlas.build + Runtime.toJson, the same rule) from these tables"""
    by = {}
    for d in doc['dungeons']:
        m = resolve_map(d['qz'], maps, areas)
        if m is None or not str(maps[m][MAP_NAME]).strip():
            continue
        fl = {}
        for f in d['floors']:
            if f.get('w'):
                fl[f['id']] = list(dict.fromkeys(str(wmo[k][WMO_NAME]).strip() for k in f['w'] if k in wmo and str(wmo[k][WMO_NAME]).strip()))
        by[d['id']] = {'map': m, 'name': str(maps[m][MAP_NAME]).strip(), 'floors': fl}
    others = {str(m): str(v[MAP_NAME]).strip() for m, v in sorted(maps.items()) if v[MAP_TYPE] == 1 and str(v[MAP_NAME]).strip()}
    return {'v': 1, 'dungeons': by, 'maps': others}


def cmangos():
    """the cMaNGOS dump named by --cmangos, or None"""
    if '--cmangos' not in sys.argv:
        return None
    path = sys.argv[sys.argv.index('--cmangos') + 1]
    sys.path.insert(0, HERE)
    from cmangos_pins import Dump
    return Dump(path)


def kept_pins():
    """the pins already in dungeons.json: {(dungeon id, kind, name): pin} (no --cmangos: the last dump's pins are kept)"""
    if not os.path.isfile(OUT):
        return {}
    out = {}
    for d in json.load(open(OUT, encoding='utf-8')).get('dungeons', []):
        for kind in ('bosses', 'rares', 'objects'):
            for t in d.get(kind, []):
                out[(d['id'], kind, t.get('n'))] = t.get('pin', 'unplaced')
    return out


def pin_of(dump, kept, kind, mp, did, name, what='npc', group='bosses'):
    if kind == F:
        return FOREVER_PINS.get((did, name), 'unplaced')
    if dump is not None:
        return dump.place(mp, name, what)
    return kept.get((did, group, name), 'unplaced')


def build():
    bad = 0
    dump = cmangos()
    kept = kept_pins() if dump is None else {}
    maps, areas, wmo = game_tables()
    names = table_names(maps, areas, wmo)
    alts, ents = qdb_dungeons()
    npcs = qdb_npcs()
    out = []
    for (did, mp, keys, lv, kind, floors, bosses, rares) in DUNGEONS:
        qz = []
        for k in keys:
            if k not in alts:
                bad += fail('%s: %s is not a QuestieDB dungeons.lua key' % (did, k))
            for a in [k] + alts.get(k, []):
                if a not in qz:
                    qz.append(a)
        got = resolve_map(qz, maps, areas)
        if got != mp:
            bad += fail('%s: the runtime join lands on map %s, not %s' % (did, got, mp))
        fl = []
        for fid, fname, subs in floors:
            f = {'id': fid}
            if fname is not None:
                if fname in names:
                    bad += fail('%s: floor name %r is a name in the game tables (ours only)' % (did, fname))
                f['name'] = fname
            if len(floors) > 1 and subs:
                w = []
                for s in subs:
                    rows = sorted(i for i, v in wmo.items() if v[WMO_ID] in WMOS.get(did, []) and str(v[WMO_NAME]).strip() == s)
                    if not rows:
                        bad += fail('%s: subzone %r is in none of its buildings %s' % (did, s, WMOS.get(did)))
                    else:
                        w.append(rows[0])
                # the join back, as the app does it: each key's name is one of the wing's subzones
                back = sorted({str(wmo[i][WMO_NAME]).strip() for i in w})
                if back != sorted(set(subs)):
                    bad += fail('%s: wing %s reads back as %s' % (did, fid, back))
                f['w'] = w
            fl.append(f)
        fids = [f['id'] for f in fl]
        known = {}
        on_map = {a for a, v in areas.items() if v[AREA_MAP] == mp} | ({maps[mp][MAP_AREA]} if mp in maps else set())
        for a in set(qz) | on_map:
            known.update(npcs.get(a, {}))
        bl = []
        for bn, bf in bosses:
            if bf not in fids:
                bad += fail('%s: boss %s on unknown floor %s' % (did, bn, bf))
            b = {'n': bn, 'f': bf, 'pin': pin_of(dump, kept, kind, mp, did, bn)}
            if bn not in known:
                print('NOTE %s: boss %r is not a QuestieDB NPC of the dungeon' % (did, bn))
                b['qdb'] = False
            bl.append(b)
        d = {'id': did, 'qz': qz, 'lv': lv, 'kind': kind, 'floors': fl, 'bosses': bl,
             'bossOrder': 'ours' if kind == C else 'unknown',
             'ent': [{'m': e[0], 'x': e[1], 'y': e[2]} for e in next((ents[a] for a in qz if ents.get(a)), [])],
             'rares': [{'n': r, 'pin': pin_of(dump, kept, kind, mp, did, r, group='rares')} for r in rares],
             'objects': [{'n': o, 'f': of, 'pin': pin_of(dump, kept, kind, mp, did, o, 'obj', 'objects')} for o, of in OBJECTS.get(did, [])]}
        assert tuple(d) == SHIPPED_KEYS
        out.append(d)
    doc = {'about': ABOUT, 'version': 2, 'dungeons': out}
    return bad, doc, runtime_doc(doc, maps, areas, wmo)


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
    bad, doc, rt = build()
    print('%d dungeons, %d problems' % (len(doc['dungeons']), bad))
    pins = [t.get('pin') for d in doc['dungeons'] for k in ('bosses', 'rares', 'objects') for t in d[k]]
    print('pins: %d placed, %d unplaced' % (sum(1 for p in pins if p != 'unplaced'), sum(1 for p in pins if p == 'unplaced')))
    if bad:
        sys.exit(1)
    if '--check' not in sys.argv:
        write(doc)
        print('wrote ' + OUT)
    if '--fixture' in sys.argv:
        fx = sys.argv[sys.argv.index('--fixture') + 1]
        os.makedirs(os.path.dirname(os.path.abspath(fx)), exist_ok=True)
        with open(fx, 'w', encoding='utf-8', newline='\n') as f:
            f.write(json.dumps(rt, ensure_ascii=False, indent=1) + '\n')
        print('wrote %s: %d dungeons resolved, %d dungeon maps' % (fx, len(rt['dungeons']), len(rt['maps'])))

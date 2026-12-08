"""THE DUNGEON ATLAS'S PIN READER (feat/dungeon-atlas phase 2): tools/cmangos_pins.py on a made-up cMaNGOS dump (no download).

    python -B tools/test_cmangos_pins.py

Proves: (1) the VALUES parser (quotes, '' and backslash escapes, NULL, numbers); (2) the columns come from each table's CREATE TABLE
(a column order unlike cMaNGOS's own still reads right), or from the INSERT's own list; (3) one spawn is placed; a pack within
SAME_YARDS is placed at its middle; spawns in two places, none, or on another map are "unplaced"; a gameobject by name; (4) a .gz dump
reads the same. Exit code 1 on any failure."""
import gzip
import os
import sys
import tempfile

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from cmangos_pins import Dump, values  # noqa: E402

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


v = values(r"(1,'Edwin VanCleef',NULL,-0.5),(2,'O\'Brien''s, x',3.25,'')")
check(v == [[1, 'Edwin VanCleef', None, -0.5], [2, "O'Brien's, x", 3.25, '']], '1. VALUES: quotes, escapes, NULL, numbers', v)

DUMP = r"""-- made up
CREATE TABLE `creature_template` (
  `Name` varchar(100) NOT NULL DEFAULT '',
  `Entry` mediumint(8) unsigned NOT NULL DEFAULT '0',
  PRIMARY KEY (`Entry`)
) ENGINE=MyISAM;
INSERT INTO `creature_template` VALUES ('Edwin VanCleef',639),('Defias Pirate',657),('Mr. Smite',646),('Rhahk\'Zor',644);
CREATE TABLE `creature` (
  `guid` int(10) unsigned NOT NULL,
  `id` mediumint(8) unsigned NOT NULL DEFAULT '0',
  `map` smallint(5) unsigned NOT NULL DEFAULT '0',
  `position_x` float NOT NULL DEFAULT '0',
  `position_y` float NOT NULL DEFAULT '0',
  `position_z` float NOT NULL DEFAULT '0',
  `orientation` float NOT NULL DEFAULT '0'
) ENGINE=MyISAM;
INSERT INTO `creature` VALUES (1,639,36,-77.5,-820.1,40.2,0),(2,657,36,-100,-700,20,0),(3,657,36,-30,-600,15,0),(4,646,36,-10.0,-799.0,7.0,0),(5,646,36,-12.0,-797.0,7.0,0),(6,644,0,10,10,10,0);
CREATE TABLE `gameobject_template` (
  `entry` mediumint(8) unsigned NOT NULL,
  `type` tinyint(3) unsigned NOT NULL DEFAULT '0',
  `name` varchar(100) NOT NULL DEFAULT ''
) ENGINE=MyISAM;
INSERT INTO `gameobject_template` (`entry`,`type`,`name`) VALUES (16397,2,'Defias Cannon');
CREATE TABLE `gameobject` (
  `guid` int(10) unsigned NOT NULL,
  `id` mediumint(8) unsigned NOT NULL DEFAULT '0',
  `map` smallint(5) unsigned NOT NULL DEFAULT '0',
  `position_x` float NOT NULL DEFAULT '0',
  `position_y` float NOT NULL DEFAULT '0',
  `position_z` float NOT NULL DEFAULT '0'
) ENGINE=MyISAM;
INSERT INTO `gameobject` VALUES (9,16397,36,-102.1,-670.4,7.4);
CREATE TABLE `quest_template` (
  `entry` int NOT NULL
) ENGINE=MyISAM;
INSERT INTO `quest_template` VALUES (1);
"""

d = tempfile.mkdtemp(prefix='cmangos')
p = os.path.join(d, 'classic.sql')
open(p, 'w', encoding='utf-8').write(DUMP)
D = Dump(p)
check(D.cols.get('creature_template') == ['name', 'entry'], '2. columns from CREATE TABLE (name before entry)', D.cols.get('creature_template'))
check('quest_template' not in D.cols, '2. a table it does not need is skipped')
check(D.place(36, 'Edwin VanCleef') == {'x': -77.5, 'y': -820.1, 'z': 40.2}, '3. one spawn: placed', D.place(36, 'Edwin VanCleef'))
check(D.place(36, 'Mr. Smite') == {'x': -11.0, 'y': -798.0, 'z': 7.0}, '3. a pack together: its middle', D.place(36, 'Mr. Smite'))
check(D.place(36, 'Defias Pirate') == 'unplaced', '3. spawns in two places: "unplaced" (never guessed)')
check(D.place(36, "Rhahk'Zor") == 'unplaced', '3. a spawn on another map only: "unplaced"')
check(D.place(36, 'Nobody') == 'unplaced', '3. no such NPC: "unplaced"')
check(D.place(36, 'Defias Cannon', kind='obj') == {'x': -102.1, 'y': -670.4, 'z': 7.4}, '3. a gameobject, from the INSERT\'s own columns')

g = os.path.join(d, 'classic.sql.gz')
with gzip.open(g, 'wt', encoding='utf-8') as f:
    f.write(DUMP)
check(Dump(g).place(36, 'Edwin VanCleef') == D.place(36, 'Edwin VanCleef'), '4. a .gz dump reads the same')

print('%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

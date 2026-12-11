"""THE SOCIAL ROOM'S LONG LISTS (Social so17), off-device: the REAL Safety, TapPad and Social files under tools/wowstub.py's game.

    python -B tools/test_social_window.py

The user's words (2026-12-11): "it doesnt even show my full friend or guild list". One read of their log: 207 Battle.net friends (the add-on
sent 200: MAX_BN cut 7) and a 71-member guild sent whole; the room's controller could not reach past the first screen, and only the first
40 actable rows of a list ever got a pick slot, so an offline guild member at row 41+ could be chosen but not acted on.

Proves: (1) a 260-friend Battle.net list is sent whole (MAX_BN 500); (2) a 71-member guild list carries `sb` 0, `sn` 71 and slots 0..39 on
its first 40 rows only; (3) swdn = the window 20 rows down: the guild part is re-sent AT ONCE (no 5 s guild gap) with slots on rows 21..60,
a `slots` ack names the new base, and a pick at column 0 then names the 21st member; (4) swdn again and again stops at the last window
that still holds rows (base 60: rows 61..71 slotted); (5) swup walks back, never below 0; (6) a view tap puts the window back at 0;
(7) a slide voids the pick (an act right after it is refused: "no one picked"); (8) no spied call (no binding, macro or CVar), no load or
snippet error. Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

import wowstub
from wowstub import ADDONS, ADDON_OF, F, SRC, boot_world

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


F["social"] = os.path.join(ADDONS, "WowCompanionSocial", "Social.lua")
SRC["social"] = open(F["social"], encoding="utf-8").read()
ADDON_OF["social"] = "WowCompanionSocial"
CODES = re.findall(r'"([a-z0-9]+)"', re.search(r'local CODES = [{](.*?)\n[}]', SRC["social"].replace("\r", ""), re.S).group(1))

GUILD_N, GUILD_ON, BN_N = 71, 4, 260
PRE = r'''
function IsInGuild() return true end
function GetGuildInfo() return "Test Guild", "Member", 3 end
function GetNumGuildMembers() return %d, %d end
function GetGuildRosterInfo(i)
    if i < 1 or i > %d then return nil end
    return string.format("Member%%02d-Realm", i), "Member", 3, 60, "Mage", "Stormwind City", nil, nil, i <= %d, 0, "MAGE",
        0, 0, false, false, 0, "Player-1-" .. i
end
function GetGuildRosterLastOnline(i) return 0, 0, 3, 1 end
function CanGuildRemove() return true end
C_BattleNet = setmetatable({}, { __index = function() return STUB end })
function BNGetNumFriends() return %d, 30 end
C_BattleNet.GetFriendAccountInfo = function(i)
    if i < 1 or i > %d then return nil end
    local on = i <= 30
    return { battleTag = string.format("Friend%%03d#1234", i), isFavorite = false,
             gameAccountInfo = { isOnline = on, characterName = on and string.format("Hero%%03d", i) or nil,
                                 realmName = on and "Realm" or nil, gameAccountID = on and (1000 + i) or nil,
                                 clientProgram = on and "WoW" or nil } }
end
''' % (GUILD_N, GUILD_ON, GUILD_N, GUILD_ON, BN_N, BN_N)
LOGIN = ('for _, a in ipairs({ "WowCompanion", "WowCompanionSocial" }) do fire("ADDON_LOADED", a) end; fire("PLAYER_LOGIN"); '
         'fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')


def world():
    L, errs = boot_world(files=("safety", "tappad", "social"), pre=PRE, login=LOGIN, expose=False)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('advance(1)')
    return L


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("SNIPERR", lst(L, 'SNIPERR')),
                              ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def sent(L, typ, k=None):
    out = []
    for i in range(1, int(L.eval('#SENT')) + 1):
        try:
            d = json.loads(L.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == typ and (k is None or d.get('k') == k):
            out.append(d)
    return out


def tap(L, row, col, wait=1):
    n0 = len(sent(L, 'socialack'))
    L.eval('hwTap')(row, col)
    L.execute('advance(%s)' % wait)
    return sent(L, 'socialack')[n0:]


def code(name):
    return CODES.index(name)


def slots(doc):
    rows = doc['s'].get('list') or []
    return [(i, r['slot']) for i, r in enumerate(rows) if 'slot' in r]


check(CODES[34:36] == ["swdn", "swup"], "(0) swdn / swup sit on the two retired Who columns 34-35", CODES[34:36])

L = world()
# ---------------------------------------------------------------- (1) the whole Battle.net list
tap(L, 'sact', code('vfriends'))
fr = sent(L, 'social', 'friends')
bn = fr[-1]['s'].get('bn') or [] if fr else []
check(len(bn) == BN_N, "(1) all %d Battle.net friends are sent (MAX_BN 500)" % BN_N, len(bn))

# ---------------------------------------------------------------- (2) the guild's first window
tap(L, 'sact', code('vguild'), wait=6)
g = sent(L, 'social', 'guild')[-1]
rows = g['s'].get('list') or []
check(len(rows) == GUILD_N, "(2) the whole guild is sent (%d)" % GUILD_N, len(rows))
check(g['s'].get('sb') == 0 and g['s'].get('sn') == GUILD_N, "(2) sb 0, sn %d" % GUILD_N, (g['s'].get('sb'), g['s'].get('sn')))
check(slots(g) == [(i, i) for i in range(40)], "(2) slots 0..39 on rows 1..40 only", slots(g)[:3] + slots(g)[-2:])

# ---------------------------------------------------------------- (3) slide down: re-sent at once, the pick follows
n0 = len(sent(L, 'social', 'guild'))
acks = tap(L, 'sact', code('swdn'), wait=0.2)
g2 = sent(L, 'social', 'guild')[n0:]
check(any(a.get('op') == 'slots' and a.get('ok') and a.get('sb') == 20 for a in acks), "(3) swdn acks base 20", acks)
check(len(g2) == 1, "(3) the guild part is re-sent at once (no 5 s gap)", len(g2))
if g2:
    check(slots(g2[0]) == [(20 + i, i) for i in range(40)], "(3) slots now on rows 21..60", slots(g2[0])[:2] + slots(g2[0])[-2:])
pk = [a for a in tap(L, 'spick', 0) if a.get('op') == 'pick']
check(pk and pk[-1].get('ok') and pk[-1].get('n') == "Member21-Realm", "(3) a pick at column 0 names the 21st member",
      pk[-1] if pk else None)

# ---------------------------------------------------------------- (7) a slide voids the pick
tap(L, 'sact', code('swdn'), wait=0.2)
act = [a for a in tap(L, 'sact', code('gremove')) if a.get('op') == 'gremove']
check(act and not act[-1].get('ok') and act[-1].get('why') == "no one picked", "(7) a slide voids the pick", act)

# ---------------------------------------------------------------- (4) the end of the list
for _ in range(4):
    tap(L, 'sact', code('swdn'), wait=0.2)
g4 = sent(L, 'social', 'guild')[-1]
check(g4['s'].get('sb') == 60, "(4) the window stops at base 60 (71 rows)", g4['s'].get('sb'))
check(slots(g4) == [(60 + i, i) for i in range(11)], "(4) rows 61..71 slotted", slots(g4))

# ---------------------------------------------------------------- (5) back up, never below 0
for _ in range(6):
    tap(L, 'sact', code('swup'), wait=0.2)
g5 = sent(L, 'social', 'guild')[-1]
check(g5['s'].get('sb') == 0 and slots(g5)[0] == (0, 0), "(5) swup walks back to 0", g5['s'].get('sb'))

# ---------------------------------------------------------------- (6) a view tap resets the window
tap(L, 'sact', code('swdn'), wait=0.2)
tap(L, 'sact', code('vfriends'))
tap(L, 'sact', code('vguild'), wait=6)
g6 = sent(L, 'social', 'guild')[-1]
check(g6['s'].get('sb') == 0, "(6) a view tap puts the window back at 0", g6['s'].get('sb'))

# ---------------------------------------------------------------- (8) clean
check(not clean(L), "(8) no spied call, no load or snippet error", clean(L))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

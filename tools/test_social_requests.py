"""THE SOCIAL ROOM'S FRIEND REQUESTS + RECENT ALLIES (Social so16, issues 692 + 624), off-device: the REAL Safety, TapPad and Social files
under tools/wowstub.py's game with STRICT laid over it (the lockdown, the press model).

    python -B tools/test_social_requests.py

A player's words (692): "it misses some things like recent allies and I cannot seem to easily, if at all, accept friend requests".
The add-on now sends a `requests` part (anonymous rows: the sender's account name is protected text and is NEVER read) and an `allies`
part (C_RecentAllies), and four codes on four retired Who columns: vreq 24, vallies 25, accept 26, decline 31.

Proves: (S1) STATIC: Social.lua never reads `accountName` in code (comments aside); (S2) the `sact` row keeps 40 codes, every column that
was not a retired Who column unchanged, the four new names at 24 / 25 / 26 / 31; (1) the me document names the four codes; (2) the
requests list: anonymous rows (no name), days ago, the note only as a plain string, no invite id on the wire, slots while shown, the
record's TYPE shape without the account name; the account name field is never indexed at run time; (3) Accept on a row picked from
the requests list = BNAcceptFriendInvite(that id) once; (4) Decline on a request gone since the pick = refused, nothing called; Decline
on a live one = BNDeclineFriendInvite(that id) once; (5) Accept on a row picked from ANOTHER list = refused, nothing called; (6) opening
Recent Allies never calls TryRequestRecentAlliesData (so17: protected); its rows carry name-realm, class file, level, online, zone, hours since, pinned;
(7) Invite / Add Friend / Ignore on an ally = the game's calls with the full name; (8) no spied call (no binding, macro or CVar), no
load or snippet error; (9) so19, issue 755 ("Recent Allies is not showing my most recent ally I just partied with"): the people of this
session's groups are merged in: at once, after the group is left, before the game's data is ready, never twice, never a follower or the
player, and still without the protected request; (10) a groupmate whose name is
secret or still loading for a moment has not left. Needs lupa. Exit code 1 on any failure."""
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

# ---------------------------------------------------------------- (S1) never reads accountName
code_only = "\n".join(re.sub(r'--.*$', '', ln) for ln in SRC["social"].replace("\r", "").split("\n"))
check("accountName" not in code_only, "(S1) Social.lua never names accountName outside comments",
      [ln for ln in code_only.split("\n") if "accountName" in ln])

# ---------------------------------------------------------------- (S2) 40 codes, the reuse by name
CODES = re.findall(r'"([a-z0-9]+)"', re.search(r'local CODES = [{](.*?)\n[}]', SRC["social"].replace("\r", ""), re.S).group(1))
BEFORE = ["invite", "uninvite", "leader", "assist", "demote", "addfriend", "unfriend", "ignore", "unignore", "ginvite", "gremove",
          "gpromote", "gdemote", "group1", "group2", "group3", "group4", "group5", "group6", "group7", "group8", "toraid", "toparty",
          "allassist", "whozone", "wholevel", "whoboth", "vgroup", "vfriends", "vignore", "vguild", "vwho", "hold", "free", "vwhof",
          "whosearch", "wopen", "bh", "bb", "leave"]
REUSED = {24: "vreq", 25: "vallies", 26: "accept", 31: "decline", 34: "swdn", 35: "swup"}   # so17: 34-35 = the pick window
check(len(CODES) == 40, "(S2) the sact row keeps 40 codes (the full TapPad row)", len(CODES))
check(all(CODES[i] == (REUSED.get(i) or BEFORE[i]) for i in range(min(40, len(CODES)))),
      "(S2) only the retired Who columns changed, to vreq / vallies / accept / decline (so17: swdn / swup)", CODES)

ID_A, ID_B = 50101, 50202
PRE = r'''
READS = {}
ACCEPTED, DECLINED, INVITED, ADDED, IGNORED, ASKED = {}, {}, {}, {}, {}, 0
local function proxy(raw)
    return setmetatable({}, { __index = function(_, k) READS[#READS + 1] = k; return raw[k] end })
end
INVITES = {
    proxy({ inviteID = %d, accountName = "PROTECTED", creationTimestamp = GetServerTime() - 3 * 86400 - 60, friendLevel = 1 }),
    proxy({ inviteID = %d, accountName = "PROTECTED", creationTimestamp = GetServerTime() - 3600, message = "met you in Deadmines", friendLevel = 3 }),
}
C_BattleNet = setmetatable({}, { __index = function() return STUB end })
Enum = setmetatable({ BattleNetFriendLevel = { BattleTag = 1, RealID = 2, Title = 3 } }, { __index = function() return STUB end })
C_BattleNet.GetFriendInviteInfo = function(i) return INVITES[i] end
C_BattleNet.AreTitleFriendsEnabled = function() return true end
C_BattleNet.SendTitleFriendInviteByName = function(n) ADDED[#ADDED + 1] = n end
function BNGetNumFriendInvites() return #INVITES end
function BNAcceptFriendInvite(id) ACCEPTED[#ACCEPTED + 1] = id end
function BNDeclineFriendInvite(id) DECLINED[#DECLINED + 1] = id end
C_PartyInfo = setmetatable({}, { __index = function() return STUB end })
C_PartyInfo.InviteUnit = function(n) INVITED[#INVITED + 1] = n end
C_FriendList = setmetatable({}, { __index = function() return STUB end })
C_FriendList.AddIgnore = function(n) IGNORED[#IGNORED + 1] = n end
function GetClassInfo(id) if id == 8 then return "Mage", "MAGE", 8 end end
ALLIES_READY = false
C_RecentAllies = {
    IsSystemEnabled = function() return true end,
    IsRecentAllyDataReady = function() return ALLIES_READY end,
    TryRequestRecentAlliesData = function() ASKED = ASKED + 1; ALLIES_READY = true end,
    GetRecentAllies = function() return {
        { characterData = { fullName = "Brannoc-Stormrage", name = "Brannoc", level = 60, classID = 8 },
          stateData = { isOnline = true, currentLocation = "Stormwind City", pinExpirationDate = GetServerTime() + 86400 },
          interactionData = { interactions = { { timestamp = GetServerTime() - 7200, description = "Dungeon: The Deadmines" } } } },
        { characterData = { fullName = "Elwyn-Stormrage", name = "Elwyn", level = 42, classID = 99 },
          stateData = { isOnline = false }, interactionData = { interactions = {} } },
    } end,
}
''' % (ID_A, ID_B)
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


def tap(L, row, col):
    n0 = len(sent(L, 'socialack'))
    L.eval('hwTap')(row, col)
    L.execute('advance(1)')
    return sent(L, 'socialack')[n0:]


def code(name):
    return CODES.index(name)


W = world()
me = [d for d in sent(W, 'social', 'me')]
codes = (me[-1].get('s') or {}).get('codes') if me else {}
check(isinstance(codes, dict) and all(codes.get(n) == c for c, n in REUSED.items()), "(1) the me document names vreq 24 / vallies 25 / accept 26 / decline 31",
      codes)

# ---------------------------------------------------------------- (2) the requests list
acks = tap(W, "sact", code("vreq"))
check(any(a.get('op') == 'view' and a.get('k') == 'requests' for a in acks), "(2) vreq shows the requests list", acks)
req = sent(W, 'social', 'requests')
doc = (req[-1].get('s') if req else {}) or {}
rows = doc.get('list') or []
check(doc.get('n') == 2 and len(rows) == 2, "(2) two requests", doc)
check(all('n' not in r and 'tag' not in r for r in rows), "(2) the rows are anonymous (no name, no tag)", rows)
check([r.get('kind') for r in rows] == ["bnet", "game"], "(2) so20: the kind of each request (Battle.net, in-game)", rows)
check([r.get('days') for r in rows] == [3, 0], "(2) days ago from the time stamp", [r.get('days') for r in rows])
check(rows and 'note' not in rows[0] and rows[1].get('note') == "met you in Deadmines", "(2) the note only when a plain string", rows)
check([r.get('slot') for r in rows] == [0, 1] and all(isinstance(r.get('rk'), int) for r in rows), "(2) slots and local row numbers", rows)
wire = json.dumps(sent(W, 'social')) + json.dumps(sent(W, 'socialack'))
check(str(ID_A) not in wire and str(ID_B) not in wire and "PROTECTED" not in wire, "(2) no invite id, no account name on the wire")
check("accountName" not in lst(W, 'READS'), "(2) the account name field is never indexed at run time", lst(W, 'READS'))
shape = doc.get('shape') or {}
check(shape.get('inviteID') == 'number' and shape.get('creationTimestamp') == 'number' and 'accountName' not in shape,
      "(2) the record's TYPE shape, without the account name", shape)
api = doc.get('api') or {}
check(api.get('cInfo') is True and api.get('accept') is True and api.get('decline') is True, "(2) the api flags", api)

# ---------------------------------------------------------------- (3) Accept on a picked request
acks = tap(W, "spick", 0)
pick = [a for a in acks if a.get('op') == 'pick']
check(pick and pick[-1].get('ok') is True and pick[-1].get('rk') == rows[0].get('rk') and pick[-1].get('k') == 'requests',
      "(3) the pick names the request by its row number", pick)
acks = tap(W, "sact", code("accept"))
check(lst(W, 'ACCEPTED') == [ID_A], "(3) Accept = BNAcceptFriendInvite(that id) once", lst(W, 'ACCEPTED'))
check(any(a.get('op') == 'accept' and a.get('ok') is True for a in acks), "(3) answered ok", acks)
check(clean(W) == {}, "(8) accept: clean", clean(W))

# ---------------------------------------------------------------- (4) Decline: gone since the pick = refused; live = once
D = world()
tap(D, "sact", code("vreq"))
tap(D, "spick", 0)
D.execute('table.remove(INVITES, 1)')
acks = tap(D, "sact", code("decline"))
check(lst(D, 'DECLINED') == [] and any(a.get('op') == 'decline' and a.get('ok') is False and a.get('why') == 'that request is gone' for a in acks),
      "(4) a request gone since the pick: refused, nothing called", (lst(D, 'DECLINED'), acks))
D.execute('advance(1)')
tap(D, "spick", 0)
acks = tap(D, "sact", code("decline"))
check(lst(D, 'DECLINED') == [ID_B], "(4) Decline on a live request = BNDeclineFriendInvite(that id) once", (lst(D, 'DECLINED'), acks))
check(clean(D) == {}, "(8) decline: clean", clean(D))

# ---------------------------------------------------------------- (5) Accept on a row of another list: refused
X = world()
X.execute('C_RecentAllies.TryRequestRecentAlliesData()')
tap(X, "sact", code("vallies"))
tap(X, "spick", 0)
acks = tap(X, "sact", code("accept"))
check(lst(X, 'ACCEPTED') == [] and any(a.get('op') == 'accept' and a.get('ok') is False for a in acks),
      "(5) Accept on an ally pick: refused, nothing called", acks)

# ---------------------------------------------------------------- (6) Recent Allies
A = world()
check(A.eval('ASKED') == 0, "(6) no data request before the list is opened", A.eval('ASKED'))
A.execute('ALLIES_READY = true')     # the game fills its own list (so17: the room never asks: a protected call)
tap(A, "sact", code("vallies"))
check(A.eval('ASKED') == 0, "(6) opening Recent Allies never calls TryRequestRecentAlliesData (Blizzard UI only: test 1648's dialog)", A.eval('ASKED'))
al = sent(A, 'social', 'allies')
ad = (al[-1].get('s') if al else {}) or {}
ar = ad.get('list') or []
check(ad.get('on') is True and ad.get('ready') is True and len(ar) == 2, "(6) the allies list arrives once ready", ad)
b = ar[0] if ar else {}
check(b.get('n') == "Brannoc-Stormrage" and b.get('cls') == "MAGE" and b.get('lvl') == 60 and b.get('on') is True
      and b.get('zone') == "Stormwind City" and b.get('ago') == 2 and b.get('pin') is True and b.get('what') == "Dungeon: The Deadmines"
      and b.get('slot') == 0, "(6) an ally row: name-realm, class, level, online, zone, hours since, pinned, what", b)
check(isinstance(ad.get('api'), list) and "GetRecentAllies" in ad.get('api'), "(6) the api names", ad.get('api'))

# ---------------------------------------------------------------- (7) Invite / Add Friend / Ignore on an ally
tap(A, "spick", 0)
tap(A, "sact", code("invite"))
check(lst(A, 'INVITED') == ["Brannoc-Stormrage"], "(7) Invite an ally = InviteUnit(full name)", lst(A, 'INVITED'))
tap(A, "spick", 0)
tap(A, "sact", code("addfriend"))
check(lst(A, 'ADDED') == ["Brannoc-Stormrage"], "(7) Add Friend an ally = the game's friend request by name", lst(A, 'ADDED'))
tap(A, "spick", 1)
tap(A, "sact", code("ignore"))
check(lst(A, 'IGNORED') == ["Elwyn-Stormrage"], "(7) Ignore an ally = AddIgnore(full name)", lst(A, 'IGNORED'))
check(clean(A) == {}, "(8) allies: clean", clean(A))

# ---------------------------------------------------------------- (9) so19, issue 755: the ally just grouped with
def allies(L):
    d = sent(L, 'social', 'allies')
    return (d[-1].get('s') if d else {}) or {}


def roster(L, lua):
    L.execute(lua + '; fire("GROUP_ROSTER_UPDATE"); advance(2)')


def names(L):
    return [r.get('n') for r in allies(L).get('list') or []]


G = world()
G.execute('ALLIES_READY = true; NPC = {}; function UnitIsPlayer(u) return not NPC[u] end')
tap(G, "sact", code("vallies"))
check(names(G) == ["Brannoc-Stormrage", "Elwyn-Stormrage"], "(9) alone: the game's list only", names(G))
roster(G, 'UNITS.party1 = { name = "Tamsin", cls = "PRIEST", alive = true, guid = "Player-1-0A" }')
g = (allies(G).get('list') or [{}, {}])[1]
check(names(G) == ["Brannoc-Stormrage", "Tamsin", "Elwyn-Stormrage"] and g.get('met') is True and g.get('on') is True and 'unk' not in g
      and g.get('ago') == 0 and g.get('cls') == "PRIEST" and g.get('slot') == 1,
      "(9) who joins the group is there at once, after the pinned ones", allies(G).get('list'))
roster(G, 'UNITS.party1 = nil')
g = (allies(G).get('list') or [{}, {}])[1]
check(g.get('n') == "Tamsin" and g.get('unk') is True and g.get('ago') == 0 and allies(G).get('n') == 3,
      "(9) and still there after the group ended, its online state said as unknown", g)
G.execute('advance(7300); fire("RECENT_ALLIES_CACHE_UPDATE"); advance(2)')
check((allies(G).get('list') or [{}, {}])[1].get('ago') == 2, "(9) hours since the group", allies(G).get('list'))
tap(G, "spick", 1)
tap(G, "sact", code("invite"))
check(lst(G, 'INVITED') == ["Tamsin"], "(9) Invite works on that row", lst(G, 'INVITED'))
roster(G, 'NPC.party1 = true; UNITS.party1 = { name = "Follower", cls = "MAGE", alive = true }')
check("Follower" not in names(G), "(9) a follower (not a player) is no ally", names(G))
roster(G, 'NPC.party1 = nil; UNITS.party1 = { name = "Oswin", cls = "MAGE", alive = true, guid = "Player-1-0B" }')
check(names(G) == ["Brannoc-Stormrage", "Oswin", "Tamsin", "Elwyn-Stormrage"], "(9) last seen first", names(G))
# the game's copy catches up: one row a person, by GUID and, without one, by name
G.execute("""local old = C_RecentAllies.GetRecentAllies
C_RecentAllies.GetRecentAllies = function() local l = old()
    l[1].characterData.guid = "Player-1-0C"
    l[3] = { characterData = { fullName = "Tamsin-Elsewhere", name = "Tamsin", level = 21, classID = 99, guid = "Player-1-0A" },
             stateData = { isOnline = false }, interactionData = { interactions = { { timestamp = GetServerTime() - 90000, description = "Whisper" } } } }
    l[4] = { characterData = { fullName = "Oswin-" .. REALM:gsub("[%s%-']", ""), name = "Oswin", level = 21, classID = 8 },
             stateData = { isOnline = false }, interactionData = { interactions = {} } }
    return l end
fire("RECENT_ALLIES_CACHE_UPDATE"); advance(2)""")
al9 = allies(G).get('list') or []
check(len(al9) == 4 and allies(G).get('n') == 4 and [r['n'].split('-')[0] for r in al9] == ["Brannoc", "Oswin", "Tamsin", "Elwyn"]
      and not any(r.get('met') for r in al9), "(9) known to both: one row, moved up", al9)
check([r.get('was') for r in al9] == [None, "Oswin", "Tamsin", None], "(9) a row whose name gained its realm says the name it had", al9)
check(len(al9) == 4 and al9[1].get('on') is True and al9[2].get('on') is False and al9[2].get('ago') == 2,
      "(9) the group's own word on who is in it now, the game's on who left; the later meeting counts", al9)
check([r.get('gn') for r in al9] == [None, "Oswin", "Tamsin", None], "(9) and the group's own spelling, for Whisper", al9)
# someone else of the same name: GUIDs differ
roster(G, 'UNITS.party1 = { name = "Brannoc-Stormrage", cls = "ROGUE", alive = true, guid = "Player-1-0D" }')
check(names(G).count("Brannoc-Stormrage") == 2, "(9) two GUIDs = two people", names(G))
check(G.eval('ASKED') == 0 and clean(G) == {}, "(9) never asks the game; clean", (G.eval('ASKED'), clean(G)))

# a name of two words the game's list knew before the room was first opened: no `was`, but still the group's spelling (chat takes no
# "First Last-Realm")
T2 = world()
T2.execute('''ALLIES_READY = true
C_RecentAllies.GetRecentAllies = function() return { { characterData = { fullName = "Tamsin Vale-Elsewhere", name = "Tamsin Vale", level = 21,
    classID = 8, guid = "Player-1-0A" }, stateData = { isOnline = true }, interactionData = { interactions = {} } } } end''')
roster(T2, 'UNITS.party1 = { name = "Tamsin Vale", cls = "PRIEST", alive = true, guid = "Player-1-0A" }')
tap(T2, "sact", code("vallies"))
t2 = (allies(T2).get('list') or [{}])
check(len(t2) == 1 and t2[0].get('n') == "Tamsin Vale-Elsewhere" and t2[0].get('gn') == "Tamsin Vale" and 'was' not in t2[0],
      "(9) two words and a realm: the group's spelling comes along", t2)
check(clean(T2) == {}, "(9) clean", clean(T2))

N = world()
tap(N, "sact", code("vallies"))
check(allies(N).get('ready') is False and 'list' not in allies(N), "(9) not ready and never grouped: no list", allies(N))
roster(N, 'UNITS.party1 = { name = "Tamsin", cls = "PRIEST", alive = true }')
check(allies(N).get('ready') is False and names(N) == ["Tamsin"], "(9) not ready: the group's people alone", allies(N))
roster(N, 'for i = 1, 60 do UNITS.party1 = { name = "Many" .. string.char(96 + math.floor(i / 26) + 1, 97 + i % 26), cls = "MAGE", alive = true }; '
          'fire("GROUP_ROSTER_UPDATE"); advance(2) end')
check(len(names(N)) == 40, "(9) no more than 40 are kept", len(names(N)))
check(N.eval('ASKED') == 0 and clean(N) == {}, "(9) still no request; clean", (N.eval('ASKED'), clean(N)))
# a raid: the player's own line is no ally; a raid's reads keep going through the same path
Q = world()
Q.execute("""ALLIES_READY = true
function IsInRaid() return true end; function IsInGroup() return true end; function GetNumGroupMembers() return 2 end
function UnitIsUnit(a, b) return a == "raid1" and b == "player" end
function GetRaidRosterInfo(i) return i == 1 and WHO or "Tamsin", 0, 1, 20, "x", "PRIEST", "Zone", true, false, nil, false, "NONE" end""")
tap(Q, "sact", code("vallies"))
roster(Q, 'NOP = 1')
check(names(Q) == ["Brannoc-Stormrage", "Tamsin", "Elwyn-Stormrage"], "(9) a raid: its people, not the player", names(Q))

# a groupmate whose name is secret (or still loading) for a moment has not left
P = world()
P.execute('''ALLIES_READY = true
UNITS.party1 = { name = "Tamsin", cls = "PRIEST", alive = true, guid = "Player-1-0A" }
UNITS.party2 = { name = "Oswin", cls = "MAGE", alive = true, guid = "Player-1-0B" }''')
tap(P, "sact", code("vallies"))
roster(P, 'NOP = 1')


def row(L, n):
    return next((r for r in allies(L).get('list') or [] if r.get('n') == n), {})


def docs(L):
    return len(sent(L, 'social', 'allies'))


check(row(P, "Tamsin").get('on') is True and row(P, "Oswin").get('on') is True, "(10) two groupmates", allies(P))
n0 = docs(P)
for how in ('SECRETV', 'nil', 'UNKNOWNOBJECT'):
    P.execute('UNKNOWNOBJECT = "Unknown"; UNREAL = UnitName; function UnitName(u) if u == "party1" then return %s end return UNREAL(u) end' % how)
    roster(P, 'NOP = 1')
    check('unk' not in row(P, "Tamsin") and row(P, "Tamsin").get('on') is True and docs(P) == n0 and "Unknown" not in names(P),
          "(10) name not readable (%s): still in the group, nothing sent again" % how, (allies(P), docs(P) - n0))
    P.execute('UnitName = UNREAL')
roster(P, 'UNITS.party1 = nil; UNITS.party2 = nil; UNITS.party1 = { name = "Oswin", cls = "MAGE", alive = true, guid = "Player-1-0B" }')
check(row(P, "Tamsin").get('unk') is True and 'unk' not in row(P, "Oswin"), "(10) who really left is said to have left", allies(P))
P.execute('UNREAL = UnitName; function UnitName(u) if u == "party1" then return nil end return UNREAL(u) end')
roster(P, 'function IsInGroup() return false end')
check(row(P, "Oswin").get('unk') is True, "(10) the group is gone: everyone has left it", allies(P))
check(clean(P) == {}, "(10) clean", clean(P))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

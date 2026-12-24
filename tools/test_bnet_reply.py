"""issue 754 (a player: a reply to a Battle.net whisper went to the friend's character by an ordinary whisper, which fails across realms).
The REAL Chat.lua (with Safety.lua and TapPad.lua) under tools/wowstub.py, through the real pad cells:
- a Battle.net whisper's row carries the friend's key (`bn`: no BattleTag, no account name on the wire); Reply and the target "bn:<key>"
  (what the app spells for that friend's tab), typed or as a quick phrase, go out by C_BattleNet.SendWhisper, never SendChatMessage;
- an ordinary whisper, /w and Quests' Whisper stay ordinary, whoever has the same name;
- the key outlives a /reload with new account ids; a friend gone from the list, or two with one key: nothing is sent;
- the Social room's row of an online friend carries the same key, and its Whisper goes the same way;
- offline: the game's offline line, or its "no", is told, in Spanish and French too; secret values never throw and never guess.
Run: python -B tools/test_bnet_reply.py
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot, docs, nsent      # noqa: E402

CHAT = open(os.path.join(ADDONS, "WowCompanion", "Chat.lua"), encoding="utf-8").read()

PRE = r'''
WowCompanion.capture.take = function() return false, "busy" end
WowCompanion.capture.release = function() return true end
C_AddOns = { IsAddOnLoaded = function(a) return a ~= "QuestTrail" end, GetAddOnInfo = function(a) return a, a, "", true, nil end }
SENTCHAT, SENTBN = {}, {}
C_ChatInfo = { SendChatMessage = function(text, kind, lang, target)
    SENTCHAT[#SENTCHAT + 1] = tostring(kind) .. "|" .. tostring(target) .. "|" .. tostring(text) end }
function IsInGuild() return false end
function IsInGroup() return false end
function IsInRaid() return false end
local function acc(id, tag, char, on)
    return { bnetAccountID = id, accountName = "|Kq" .. id .. "|k", battleTag = tag,
             gameAccountInfo = { characterName = char, isOnline = on ~= false } }
end
FRIENDS = { acc(11, "Palfriend#1234", "Thrall"), acc(12, "Quietone#5678", nil), acc(13, nil, "Notag") }
ANSWER = true
C_BattleNet = {
    GetAccountInfoByID = function(id) for _, a in ipairs(FRIENDS) do if a.bnetAccountID == id then return a end end end,
    GetFriendAccountInfo = function(i) return FRIENDS[i] end,
    SendWhisper = function(id, text)
        SENTBN[#SENTBN + 1] = id .. "|" .. text
        if DURING then DURING(id) end
        return ANSWER
    end,
}
function BNGetNumFriends() return #FRIENDS, #FRIENDS end
function bnWhisper(ev, text, id)
    fire(ev, text, "|Kq1|k", "", "", "", "", 0, 0, "", 0, 7, "", id, false, false, false, false)
end
'''

passed = 0


def ok(cond, what):
    global passed
    assert cond, what
    passed += 1


def world():
    L = boot(["safety", "tappad"], pre=PRE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    load(CHAT, "@Chat.lua")("WowCompanion")
    L.execute('HOLDER = "pad:chat"; fire("PLAYER_LOGIN"); runTimers(NOW + 3)')
    return L


def tap(L, row, col):
    L.execute('local c = WowCompanion.pad.rows["%s"].cells[%d]; doClick(c, "LeftButton", true); doClick(c, "LeftButton", false); '
              'NOW = NOW + 0.3' % (row, col))


def type_text(L, s):
    for ch in s:
        c = ord(ch)
        tap(L, *(("chq", c - 8) if c <= 47 else ("chr", c - 48) if c <= 87 else ("chs", c - 88)))


def send(L, text, kind, target=None):
    """the composer: the type, a whisper's target spelt, the text, Send; the add-on's answer"""
    tap(L, "chq", kind)
    if target:
        tap(L, "chq", 14)
        tap(L, "chq", 13)
        type_text(L, target)
        tap(L, "chq", 15)
    tap(L, "chq", 13)
    type_text(L, text)
    n = nsent(L)
    tap(L, "chq", 23)
    return [d for d in docs(L, n, "chatt") if d.get("op") == "send"][-1]


def sent(L, t):
    return [L.eval('%s[%d]' % (t, i)) for i in range(1, int(L.eval('#' + t)) + 1)]


def bn(L, text, who, ev="CHAT_MSG_BN_WHISPER"):
    L.execute('bnWhisper("%s", "%s", %s); runTimers(NOW + 3); tick(1.0)' % (ev, text, who))
    rows = [d for d in docs(L, typ="chat") if isinstance(d.get("chat"), dict)][-1]["chat"]["lines"]
    return [r for r in rows if r.get("text") == text][-1]


def whisper(L, text, who):
    L.execute('fire("CHAT_MSG_WHISPER", "%s", "%s", "", "", "", "", 0, 0, "", 0, 8, "", 0)' % (text, who))


def bounces(L, n):
    return [d for d in docs(L, n, "chatt") if d.get("op") == "bounce"]


REPLY, WHISPER = 21, 22

# ---------------------------------------------------------------- 1. the row, and Reply
L = world()
r = bn(L, "hey", 11)
key = r.get("bn")
ok(r["ch"] == "whisper" and r["who"] == "Thrall" and key == str(int(L.eval('WowCompanion.chatHash("Palfriend#1234")'))),
   "the row: the character's name to read, the friend's key: %r" % r)
wire = "\n".join(L.eval('SENT[%d]' % i) for i in range(1, nsent(L) + 1))
ok("Palfriend" not in wire and "|Kq" not in wire, "no BattleTag, no account name on the wire")
a = send(L, "hi", REPLY)
ok(a["ok"] is True and sent(L, "SENTBN") == ["11|hi"] and sent(L, "SENTCHAT") == [], "Reply: a Battle.net whisper only: %r" % a)
r = bn(L, "hi", 11, "CHAT_MSG_BN_WHISPER_INFORM")
ok(r["dir"] == "out" and r["bn"] == key, "its echo is the same friend's: %r" % r)

# ---------------------------------------------------------------- 2. the friend's tab: "bn:<key>", typed and a quick phrase
a = send(L, "yo", WHISPER, "bn:" + key)
ok(a["ok"] is True and sent(L, "SENTBN")[-1] == "11|yo", "the tab's send: %r" % a)
tap(L, "chq", 0)
ok(sent(L, "SENTBN")[-1] == "11|Hello!" and sent(L, "SENTCHAT") == [], "a quick phrase the same way")

# ---------------------------------------------------------------- 3. ordinary whispers unchanged, the same name included
a = send(L, "a", WHISPER, "Thrall")
ok(a["ok"] is True and sent(L, "SENTCHAT")[-1] == "WHISPER|Thrall|a", "a character of the friend's name: ordinary")
send(L, "/w Thrall b", 16)
ok(sent(L, "SENTCHAT")[-1] == "WHISPER|Thrall|b", "/w: ordinary")
whisper(L, "psst", "Jaina-Area52")
send(L, "c", REPLY)
ok(sent(L, "SENTCHAT")[-1] == "WHISPER|Jaina-Area52|c", "Reply after an ordinary whisper: ordinary")
bn(L, "again", 11)
send(L, "d", REPLY)
ok(sent(L, "SENTBN")[-1] == "11|d", "Reply after the friend wrote again: Battle.net")
L.execute('WowCompanion.chatLastTell = "Thrall"')          # Quests' Whisper on a member
send(L, "e", REPLY)
ok(sent(L, "SENTCHAT")[-1] == "WHISPER|Thrall|e" and len(sent(L, "SENTBN")) == 4, "Quests' Whisper: that character")

# ---------------------------------------------------------------- 4. a friend in no game; one with no readable tag
r = bn(L, "from the app", 12)
ok(r["who"] == "Quietone" and send(L, "f", REPLY)["ok"] and sent(L, "SENTBN")[-1] == "12|f", "no character: still answered: %r" % r)
r = bn(L, "no tag", 13)
ok("." in r["bn"] and send(L, "g", WHISPER, "bn:" + r["bn"])["ok"] and sent(L, "SENTBN")[-1] == "13|g", "no tag: this load's number: %r" % r)
old = r["bn"]

# ---------------------------------------------------------------- 5. after a /reload, other account ids: the key finds the friend, or nobody
L = world()
L.execute('FRIENDS[1].bnetAccountID, FRIENDS[2].bnetAccountID = 12, 11')
ok(send(L, "h", WHISPER, "bn:" + key)["ok"] and sent(L, "SENTBN") == ["12|h"], "the friend's new id: %r" % sent(L, "SENTBN"))
L.execute('FRIENDS[1].bnetAccountID, FRIENDS[2].bnetAccountID = 11, 12')
ok(send(L, "i", WHISPER, "bn:" + key)["ok"] and sent(L, "SENTBN")[-1] == "11|i", "a kept id that is another friend's now is not used")
for what, lua, k in (("a number of another load", "", "1.13"), ("a friend gone", "table.remove(FRIENDS, 1)", key),
                     ("two with one key", 'FRIENDS[1].battleTag = "Palfriend#1234"; FRIENDS[2].battleTag = "Palfriend#1234"', key)):
    L = world()
    L.execute(lua)
    a = send(L, "j", WHISPER, "bn:" + k)
    ok(a["ok"] is False and a["why"] == "that friend was not found" and a["len"] == 1 and sent(L, "SENTBN") + sent(L, "SENTCHAT") == [],
       "%s: nothing sent, the text kept: %r" % (what, a))

# ---------------------------------------------------------------- 6. offline
OFF = 'bnWhisper("CHAT_MSG_BN_WHISPER_PLAYER_OFFLINE", "", %s)'
L = world()
n = nsent(L)
L.execute(OFF % 11)
ok(bounces(L, n) == [], "nothing sent from here: no note")
bn(L, "bye", 11)
send(L, "k", REPLY)
n = nsent(L)
L.execute(OFF % 12)
ok(bounces(L, n) == [], "another friend's line: no note")
L.execute(OFF % 11)
L.execute(OFF % 11)
b = bounces(L, n)
send(L, "k2", REPLY)
n0 = nsent(L)
L.execute(OFF % 0)
ok(len(bounces(L, n0)) == 1, "the game's line without an id (0): our send's answer")
L.execute(OFF % 0)
ok(len(bounces(L, n0)) == 1, "... once")
ok(len(b) == 1 and b[0]["ok"] is False and b[0]["why"] == "offline" and "who" not in b[0], "one 'Not delivered' note, no name: %r" % b)
send(L, "l", REPLY)
L.execute('NOW = NOW + 6')
n = nsent(L)
L.execute(OFF % 11)
ok(bounces(L, n) == [], "a line too late: no note")
L.execute('DURING = function(id) %s end' % (OFF % "id"))
n = nsent(L)
send(L, "m", REPLY)
ok(len(bounces(L, n)) == 1, "the line inside the send itself: the note")
L.execute('DURING = nil; ANSWER = false')
a = send(L, "o", REPLY)
ok(a["ok"] is False and a["why"] == "the game refused it", "the game said no: %r" % a)
L.execute('FRIENDS[1].gameAccountInfo.isOnline = false')
a = send(L, "p", REPLY)
ok(a["ok"] is False and a["why"] == "that friend isn't online" and a["len"] == 1, "... and they are offline: %r" % a)
L.execute('C_BattleNet.SendWhisper = function() error("blocked") end')
ok(send(L, "q", REPLY)["why"] == "the game refused it", "a throw is a refusal")
L.execute('C_BattleNet.SendWhisper = nil')
ok(send(L, "r", REPLY)["why"] == "this build cannot send" and sent(L, "SENTCHAT") == [], "no call: refused, never the character")

# ---------------------------------------------------------------- 7. secret values (the chat lockdown)
L = world()
if L.eval('SECRETV ~= nil'):
    n = nsent(L)
    L.execute('FRIENDS[1].battleTag = SECRETV; bnWhisper("CHAT_MSG_BN_WHISPER", "s", SECRETV)')
    ok(send(L, "t", REPLY)["why"] == "nobody to reply to", "a secret sender is nobody to reply to")
    r = bn(L, "u", 11)
    ok("." in r["bn"], "a secret tag: this load's number: %r" % r)
    send(L, "v", REPLY)
    ok(sent(L, "SENTBN") == ["11|v"], "answered by the id")
    L.execute('FRIENDS[1].battleTag = "Palfriend#1234"')
    L.execute(OFF % "SECRETV")
    ok(len(bounces(L, n)) == 1, "a secret offline line right after the send is its answer")

# ---------------------------------------------------------------- 8. the Social room's Whisper
L = world()
SOCIAL = open(os.path.join(ADDONS, "WowCompanionSocial", "Social.lua"), encoding="utf-8").read()
L.execute('FRIENDS[4] = { bnetAccountID = 14, battleTag = "Awayone", gameAccountInfo = { isOnline = false } }')
L.eval('function(src) local f, e = loadstring(src, "@Social.lua"); if not f then error(e) end; f("WowCompanionSocial") end')(SOCIAL)
L.execute('fire("ADDON_LOADED", "WowCompanionSocial"); fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')
fr = [d for d in docs(L, typ="social") if d.get("k") == "friends"][-1]["s"]["bn"]
by = {r.get("char") or r["tag"]: r for r in fr}
ok(by["Thrall"]["bk"] == key and "." in by["Notag"]["bk"], "an online friend's row: the chat's own key: %r" % fr)
ok(all("bk" not in r for r in fr if not r["on"] or not r.get("char")), "nobody to whisper there: no key")
ok(send(L, "w", WHISPER, "bn:" + by["Thrall"]["bk"])["ok"] and sent(L, "SENTBN") == ["11|w"], "a friend who never wrote: Battle.net")
ok(send(L, "x", WHISPER, "bn:" + by["Notag"]["bk"])["ok"] and sent(L, "SENTBN")[-1] == "13|x" and sent(L, "SENTCHAT") == [], "no tag: too")

# ---------------------------------------------------------------- 9. the refusals in Spanish and French (hold to talk says them alone)
for lang in ("es", "fr"):
    words = json.load(open(os.path.join(ADDONS, "..", "i18n", lang + ".json"), encoding="utf-8"))["plain"]
    for why in ("That friend was not found", "That friend isn't online"):
        ok(words.get("Not sent: " + why, "").endswith(words.get(why, "?")), "%s: %s" % (lang, why))

ok(L.eval('#SPY') == 0, "no trace: %r" % L.eval('table.concat(SPY, ",")'))
print("test_bnet_reply: %d checks passed" % passed)

"""Issue 712 (a player: link a quest or an item in chat, to ask General or Guild for help with an elite quest): the REAL Chat.lua (with
Safety.lua and TapPad.lua) under tools/wowstub.py, through the real pad cells. The app types a plain token "[Exact Name]" like any other
text; at Send, sendLine swaps each token for the game's own link of that name (WC.chatLinkSwap) and sends ONCE:
- a quest title in the log links (GetQuestLink by quest ID; else by log index), a bag item and a worn item link by their link's text;
- a crafting quality item (its quality icon inside the brackets) links by its plain name; the whole link is sent;
- a name the Bags room's Link in Chat kept (WC.chatLinkKeep) links even when it is no longer in the bags;
- an unknown token stays as typed; at most 5 tokens a message are swapped;
- a message that grows past 255 with its links is refused "too long with the links": nothing sent, the text kept;
- the check (chatt) still describes the bracket text (the swap is at Send only); nothing here is a trace (no SetBinding / SetCVar / macro).
Names are invented.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot, docs, nsent      # noqa: E402

CHAT = open(os.path.join(ADDONS, "WowCompanion", "Chat.lua"), encoding="utf-8").read()

PRE = r'''
WowCompanion.capture.take = function() return false, "busy" end
WowCompanion.capture.release = function() return true end
SENTCHAT = {}
SENDN = 0
C_ChatInfo = { SendChatMessage = function(text, kind, lang, target)
    SENDN = SENDN + 1
    SENTCHAT[#SENTCHAT + 1] = tostring(kind) .. "|" .. tostring(target) .. "|" .. tostring(text) end }
IN_GUILD = true
function IsInGuild() return IN_GUILD end
function IsInGroup() return false end
function IsInRaid() return false end
C_AddOns = { IsAddOnLoaded = function() return true end, GetAddOnInfo = function(a) return a, a, "", true, nil end }

-- the quest log: one header, two quests
QLOG = { { isHeader = true, title = "Some Zone" },
         { title = "Quest A", questID = 101 },
         { title = "Quest B", questID = 102 } }
C_QuestLog = { GetNumQuestLogEntries = function() return #QLOG end,
               GetInfo = function(i) return QLOG[i] end }
QLINK_BY_INDEX = false        -- true: GetQuestLink answers only the log index form
function GetQuestLink(x)
    if QLINK_BY_INDEX then
        local e = QLOG[x]
        if e and not e.isHeader then return "|cffffff00|Hquest:" .. e.questID .. ":30|h[" .. e.title .. "]|h|r" end
        return nil
    end
    for _, e in ipairs(QLOG) do
        if e.questID == x then return "|cffffff00|Hquest:" .. x .. ":30|h[" .. e.title .. "]|h|r" end
    end
    return nil
end
-- the bags and worn gear
NUM_BAG_SLOTS = 4
BAGS = { [0] = { [3] = "|cffffffff|Hitem:2589::::::::30|h[Linen Cloth]|h|r",
                 [5] = "|cffffffff|Hitem:7001::::::::30|h[Tier Ore |A:Professions-ChatIcon-Quality-Tier2:17:15::1|a]|h|r" } }
C_Container = { GetContainerNumSlots = function(b) return (b <= 4) and 16 or 0 end,
                GetContainerItemLink = function(b, s) return BAGS[b] and BAGS[b][s] or nil end }
WORN = { [16] = "|cff1eff00|Hitem:5000::::::::30|h[Sturdy Blade]|h|r" }
function GetInventoryItemLink(unit, s) return WORN[s] end
'''


def world():
    L = boot(["safety", "tappad"], pre=PRE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    load(CHAT, "@Chat.lua")("WowCompanion")
    L.execute('HOLDER = "pad:chat"')
    L.execute('fire("PLAYER_LOGIN"); runTimers(NOW + 3)')
    return L


def tap(L, row, col):
    assert L.eval('type(WowCompanion.pad.rows["%s"].cells[%d])' % (row, col)) == "table", "no cell %s %d" % (row, col)
    L.execute('local c = WowCompanion.pad.rows["%s"].cells[%d]; doClick(c, "LeftButton", true); doClick(c, "LeftButton", false); '
              'NOW = NOW + 0.3' % (row, col))


def cell(ch):
    c = ord(ch)
    if 32 <= c <= 47:
        return "chq", c - 8
    if 48 <= c <= 87:
        return "chr", c - 48
    return "chs", c - 88


def type_text(L, s):
    for ch in s:
        tap(L, *cell(ch))


def sentchat(L):
    return [L.eval('SENTCHAT[%d]' % i) for i in range(1, int(L.eval('#SENTCHAT')) + 1)]


def last(L, typ, start=0):
    d = docs(L, start, typ)
    assert d, "no %s answer" % typ
    return d[-1]


def h(s):
    v = 0
    for b in s.encode():
        v = (v * 31 + b) % 16777213
    return v


def send(L):
    tap(L, "chq", 23)


QA = "|cffffff00|Hquest:101:30|h[Quest A]|h|r"
CLOTH = "|cffffffff|Hitem:2589::::::::30|h[Linen Cloth]|h|r"
BLADE = "|cff1eff00|Hitem:5000::::::::30|h[Sturdy Blade]|h|r"

passed = 0


def ok(cond, what):
    global passed
    assert cond, what
    passed += 1


L = world()
tap(L, "chq", 19)                                       # GUILD
ok(last(L, "chatq")["ty"] == "GUILD", "the type is GUILD")

# (h) the check describes the bracket text as typed (no swap there)
text = "need help with [Quest A]"
type_text(L, text)
n0 = nsent(L)
tap(L, "chq", 15)
a = last(L, "chatt", n0)
ok(a["ok"] is True and a["len"] == len(text) and a["h"] == h(text), "the check is the typed text: %r" % a)

# (a) the quest title links; one send
send(L)
ok(sentchat(L) == ["GUILD|nil|need help with " + QA], "the quest link went to GUILD: %r" % sentchat(L))
ok(int(L.eval("SENDN")) == 1, "exactly one send")
ok(last(L, "chatt")["ok"] is True and last(L, "chatt")["len"] == 0, "the send answered ok, the buffer spent")

# (b) a bag item and a worn item link by their link's text
type_text(L, "wts [Linen Cloth] and [Sturdy Blade]")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|wts " + CLOTH + " and " + BLADE, "bag + worn links: %r" % sentchat(L)[-1])

# (b2) a crafting quality item: the icon inside the brackets is not part of the name; the whole link (icon included) is sent
TIER = "|cffffffff|Hitem:7001::::::::30|h[Tier Ore |A:Professions-ChatIcon-Quality-Tier2:17:15::1|a]|h|r"
ok(L.eval('WowCompanion.chatLink.text("%s")' % TIER) == "Tier Ore", "the plain name: %r" % L.eval('WowCompanion.chatLink.text("%s")' % TIER))
type_text(L, "wts [Tier Ore]")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|wts " + TIER, "the quality item linked: %r" % sentchat(L)[-1])
# kept under its plain name too (Bags' Link in Chat), and used though it has left the bags
TIER3 = "|cffffffff|Hitem:7003::::::::30|h[Tier Herb |A:Professions-ChatIcon-Quality-Tier3:17:15::1|a]|h|r"
ok(L.eval('WowCompanion.chatLinkKeep("%s")' % TIER3) is True and L.eval('WowCompanion.chatLink.keep["Tier Herb"]') == TIER3,
   "kept under the plain name")
type_text(L, "[Tier Herb]")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|" + TIER3, "the kept quality link was used: %r" % sentchat(L)[-1])

# (c) an unknown token stays as typed (a | the player typed is still escaped)
type_text(L, "what is [nope]")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|what is [nope]", "unknown stays: %r" % sentchat(L)[-1])

# (d) the log index form when GetQuestLink answers only that
L.execute("QLINK_BY_INDEX = true")
type_text(L, "[Quest B] anyone")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil||cffffff00|Hquest:102:30|h[Quest B]|h|r anyone", "index form used: %r" % sentchat(L)[-1])
L.execute("QLINK_BY_INDEX = false")

# a quest link whose text is not the title is never used (no link built by hand)
L.execute('function GetQuestLink(x) return "|cffffff00|Hquest:1:1|h[Other]|h|r" end')
type_text(L, "[Quest A]")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|[Quest A]", "a link of another name is not used: %r" % sentchat(L)[-1])

# (e) a kept link (Bags' Link in Chat) links though the item has gone from the bags
ORE = "|cffffffff|Hitem:2770::::::::30|h[Copper Ore]|h|r"
ok(L.eval('WowCompanion.chatLinkKeep("%s")' % ORE) is True, "kept")
ok(L.eval('WowCompanion.chatLinkKeep("no link here")') is False, "a string with no link is not kept")
type_text(L, "lf [Copper Ore]")
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|lf " + ORE, "the kept link was used: %r" % sentchat(L)[-1])
# the keep list holds 8 names at most, the oldest dropped
for k in range(9):
    L.execute('WowCompanion.chatLinkKeep("|cffffffff|Hitem:%d|h[Thing %d]|h|r")' % (k, k))
ok(int(L.eval("#WowCompanion.chatLink.order")) == 8, "8 kept at most")
ok(L.eval('WowCompanion.chatLink.keep["Copper Ore"]') is None and L.eval('WowCompanion.chatLink.keep["Thing 8"]') is not None,
   "the oldest dropped, the newest kept")

# (g) more than 5 tokens: 5 swapped, the rest stay as typed
type_text(L, "[Thing 1][Thing 2][Thing 3][Thing 4][Thing 5][Thing 6]")
send(L)
out = sentchat(L)[-1]
ok(out.count("|h[") == 5 and out.endswith("[Thing 6]"), "five links at most: %r" % out)

# (f) a body that grows past 255 with its link: refused, nothing sent, the text kept
n_sent = len(sentchat(L))
body = "x" * 230 + " [Linen Cloth]"
ok(len(body) <= 255, "the typed body itself fits")
type_text(L, body)
send(L)
a = last(L, "chatt")
ok(a["ok"] is False and a["why"] == "too long with the links", "refused with the links' reason: %r" % a)
ok(len(sentchat(L)) == n_sent, "nothing sent")
n0 = nsent(L)
tap(L, "chq", 15)
a = last(L, "chatt", n0)
ok(a["len"] == len(body) and a["h"] == h(body), "the text is kept: %r" % a)
tap(L, "chq", 13)                                       # clear
# a plain too-long message keeps its old reason (no link in it)
ok(L.eval('select(2, WowCompanion.chatLinkSwap("[nope]"))') == 0, "no link, count 0")

# the swap itself: no '[' = untouched; an escaped | is never doubled again and a link's own | stays single
ok(L.eval('(WowCompanion.chatLinkSwap("plain"))') == "plain", "no bracket: untouched")
ok(L.eval('(WowCompanion.chatLinkSwap("a||b [Linen Cloth]"))') == "a||b " + CLOTH, "escape first, then the link")

# a /g prefix links too
type_text(L, "/g [Quest A]")
L.execute('function GetQuestLink(x) if x == 101 then return "%s" end end' % QA)
send(L)
ok(sentchat(L)[-1] == "GUILD|nil|" + QA, "the /g prefix links: %r" % sentchat(L)[-1])

# (i) no trace
ok(L.eval('#SPY') == 0, "no trace: %r" % L.eval('table.concat(SPY, ",")'))

print("test_chat_link: %d checks passed" % passed)

"""Issue 747 (a player: "Links in chat do not populate tooltip of item"): the REAL Chat.lua and Interact.lua (WC.tipOf) under
tools/wowstub.py. A line's link goes out as {"type":"chatlink", key, tip = {lines}}:
- an item the game has no data for on the first read (it gives nothing, a "Retrieving" line, or the name alone) is asked for and read
  again; the answer is the whole tooltip, sent once;
- an item the game never answers for ends with {none = true}, and is not asked for again by itself;
- the app's ask (chcmd 4) sends the ring's tooltips again (an app started anew beside a running game has none), pushed at once;
- a crafted item's link (its maker's GUID in it) has a tooltip, and a crafting quality item's name is the one its line shows;
- in a fight nothing is read by itself, only what the player opened.
Names are invented.
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot, docs, nsent      # noqa: E402

CHAT = open(os.path.join(ADDONS, "WowCompanion", "Chat.lua"), encoding="utf-8").read()

PRE = r'''
RETRIEVING_ITEM_INFO = "Retrieving item information"
READS, ASKED, HAVE, FIRST = {}, {}, {}, {}
NAMES = { [101] = "Oak Shield", [102] = "Copper Band", [103] = "Lost Thing", [104] = "Made Helm", [105] = "Fine Ore" }
local function tip(link)
    READS[#READS + 1] = link
    local id = tonumber(link:match("^item:(%d+)"))
    if link:find("%a", 6) then return nil end
    if not id then return { lines = { { leftText = "Some Spell" }, { leftText = "Does a thing" } } } end
    if not HAVE[id] then
        local f = FIRST[id]
        if f == "name" then return { lines = { { leftText = NAMES[id] } } } end
        if f == "wait" then return { lines = { { leftText = RETRIEVING_ITEM_INFO } } } end
        return nil
    end
    return { lines = { { leftText = NAMES[id] }, { leftText = "Item Level 12" }, { leftText = "+3 Stamina" } } }
end
C_TooltipInfo = { GetHyperlink = function(l) return tip(l) end }
CANSAY = true
C_Item = { IsItemDataCachedByID = function(id) if not CANSAY then error("none") end return HAVE[id] == true end,
           RequestLoadItemDataByID = function(id) ASKED[id] = (ASKED[id] or 0) + 1 end,
           GetItemInfoInstant = function() return nil end }
C_AddOns = { IsAddOnLoaded = function() return true end, GetAddOnInfo = function(a) return a, a, "", true, nil end }
'''


def world():
    L = boot(["safety", "tappad", "interact"], pre=PRE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    L.execute("T0 = #TICKERS")
    load(CHAT, "@Chat.lua")("WowCompanion")
    # the stub's tickers do not run by themselves: SEC(n) = n seconds of Chat.lua's own one-second ticker
    L.execute("T1 = #TICKERS; function SEC(n) for _ = 1, n do runTimers(NOW + 1); for i = T0 + 1, T1 do "
              "if TICKERS[i].s == 1 then TICKERS[i].fn() end end end end")
    L.execute('fire("PLAYER_LOGIN"); runTimers(NOW + 3)')
    return L


def say(L, payload, name, code="|cffffffff"):
    L.globals().MSG = "WTS " + code + "|H" + payload + "|h[" + name + "]|h|r cheap"
    L.execute('fire("CHAT_MSG_CHANNEL", MSG, "Tester-Realm", "", "2. Trade", "", "", 0, 2, "Trade", 0, 5, "Player-1-0000001")')


def tips(L, start, key):
    return [d["tip"] for d in docs(L, start, "chatlink") if d["key"] == key]


passed = 0


def ok(cond, what, got=None):
    global passed
    assert cond, "%s: %r" % (what, got)
    passed += 1


FULL = ["Item Level 12", "+3 Stamina"]


def whole(t):
    return [x["t"] for x in t.get("lines") or []][1:] == FULL


# ---- 1. not here on the first read, whichever way the game says so
for first in ("nothing", "name", "wait"):
    for cansay in (True, False):
        L = world()
        L.execute('FIRST[101] = "%s"; CANSAY = %s' % (first, "true" if cansay else "false"))
        n = nsent(L)
        say(L, "item:101::::::::30", "Oak Shield")
        L.execute("SEC(2)")
        what = "%s, cached %s" % (first, "known" if cansay else "not known")
        ok(tips(L, n, "item:101::::::::30") == [], what + ": no half tooltip sent", tips(L, n, "item:101::::::::30"))
        ok((L.eval("ASKED[101]") or 0) >= 1, what + ": the game was asked for the item")
        L.execute("HAVE[101] = true; SEC(4)")
        t = tips(L, n, "item:101::::::::30")
        ok(len(t) == 1 and whole(t[0]), what + ": then the whole tooltip, once", t)
        L.execute("SEC(60)")
        ok(len(tips(L, n, "item:101::::::::30")) == 1, what + ": never again by itself")

# ---- 2. one the game never answers for: an end, and the others are not held up by it
L = world()
L.execute("HAVE[102] = true")
n = nsent(L)
say(L, "item:103", "Lost Thing")
say(L, "item:102", "Copper Band")
L.execute("SEC(2)")
ok(len(tips(L, n, "item:102")) == 1 and whole(tips(L, n, "item:102")[0]), "the next link does not wait for a missing one")
L.execute("SEC(60)")
t = tips(L, n, "item:103")
ok(len(t) == 1 and t[0].get("none") is True and not t[0].get("lines"), "no data ever: none, once", t)
reads = L.eval("ASKED[103]")
L.execute("SEC(60)")
ok(L.eval("ASKED[103]") == reads and reads <= 2, "and it is left alone", reads)

# ---- 3. the app started anew beside this game: it asks, and gets them
ok(L.eval("WowCompanion.pad.rows.chcmd.n") == 5, "chcmd has the ask's cell")
L.execute("HAVE[103] = true")
n = nsent(L)
L.execute('FL = 0; local p = WowCompanion.push; WowCompanion.push = function() FL = FL + 1; return p() end')
CELL = "WowCompanion.pad.rows.chcmd.cells[4]"
L.execute('doClick(%s, "LeftButton", true); doClick(%s, "LeftButton", false)' % (CELL, CELL))
ok(L.eval("FL") >= 1, "pushed: the player waits for it")
L.execute("SEC(2)")
ok(all(len(tips(L, n, k)) == 1 and whole(tips(L, n, k)[0]) for k in ("item:102", "item:103")), "the ring's tooltips again, once each",
   docs(L, n, "chatlink"))
L.execute("SEC(60)")
ok(len(docs(L, n, "chatlink")) == 2, "nothing more by itself")

# a full ring: the app gives up after 15 s, so the oldest line's tooltip is there well before
L.execute("for i = 201, 260 do HAVE[i] = true; NAMES[i] = 'Thing' .. i end")
for i in range(201, 261):
    say(L, "item:%d" % i, "Thing%d" % i)
L.execute("SEC(40)")
n = nsent(L)
L.execute('NP = FL; doClick(%s, "LeftButton", true); doClick(%s, "LeftButton", false); SEC(8)' % (CELL, CELL))
ok(all(len(tips(L, n, "item:%d" % i)) == 1 for i in range(201, 261)), "a full ring within 8 s, once each", len(docs(L, n, "chatlink")))
ok(L.eval("FL - NP") <= 20, "and no push for each", L.eval("FL - NP"))
# loaded, and its name is all the game shows: not held back for 23 s
L.execute("C_Item.IsItemDataCachedByID = function(id) return id == 106 or HAVE[id] == true end; NAMES[106] = 'Plain Rag'; FIRST[106] = 'name'")
n = nsent(L)
say(L, "item:106", "Plain Rag")
L.execute("SEC(4)")
ok(len(tips(L, n, "item:106")) == 1 and len(tips(L, n, "item:106")[0].get("lines") or []) == 1, "a loaded item's name alone is its tooltip",
   tips(L, n, "item:106"))

# ---- 4. a crafted item (its maker in the link), a quality item (its icon in the name)
n = nsent(L)
CRAFTED = "item:104:7:::::::30:::1:9001::::Player-4372-0ABC12EF:12"
L.execute("HAVE[104], HAVE[105] = true, true")
say(L, CRAFTED, "Made Helm")
say(L, "item:105", "Fine Ore |A:Professions-ChatIcon-Quality-Tier2:17:15::1|a", "|cnIQ1:")
L.execute("SEC(3)")
ok(len(tips(L, n, CRAFTED)) == 1 and whole(tips(L, n, CRAFTED)[0]), "a crafted item's tooltip, by the key its line has", docs(L, n, "chatlink"))
row = docs(L, n, "chat")[-1]["chat"]["lines"][-1]
ok("[" + row["links"][0]["n"] + "]" in row["text"], "a quality item's link stands in its line's text", row)

# ---- 5. a fight: nothing by itself; what the player opened, yes
n = nsent(L)
L.execute("COMBAT = true")
say(L, "spell:133", "Some Spell")
L.execute("SEC(5)")
ok(docs(L, n, "chatlink") == [], "a fight: no tooltip read by itself")
L.execute('doClick(%s, "LeftButton", true); doClick(%s, "LeftButton", false)' % (CELL, CELL))
L.execute("SEC(0)")
ok(len(tips(L, n, "spell:133")) == 1, "a fight: the opened link's tooltip", docs(L, n, "chatlink"))
ok(L.eval("#SPY") == 0, "nothing written in the game", [L.eval("SPY[%d]" % i) for i in range(1, int(L.eval("#SPY")) + 1)])

print("test_chat_tips: %d checks passed" % passed)

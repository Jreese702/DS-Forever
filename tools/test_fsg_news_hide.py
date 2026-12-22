"""SMART GRAPHICS' WHAT'S NEW STAYS SHUT (WowCompanionHub/Hub.lua hub99; fix/fsg-news-1671), off-device: the REAL add-on files
(tools/wowstub.py's world, the game's load order and login events) with Forever Smart Graphics v1.1.1's shapes: its namespace (the global ForeverSmartGraphics), News.Pending
(news after an update; the quiet catch-up writes db.news.seen), News.Current, ns.ShowWhatsNew and the /fsg whatsnew command
(Core.lua ns.commands.whatsnew -> ns.ShowWhatsNew -> News.Current), and Panel/WhatsNew.lua's check() (Pending -> the window shown).

The user, 2026-12-15: "smart graphics had a whats new popup, I would like to hide this forever by default for users". The pick: "Block it
at runtime" (nothing saved into Smart Graphics' data).

    python -B tools/test_fsg_news_hide.py

  0  the tag: Hub hub99 and its note; hub98's note kept
  A  Smart Graphics loaded before the Hub: after load / PLAYER_ENTERING_WORLD the Pending its window asks answers nil, its own Pending is
     never called (no seen write), the window's check shows nothing; the wrap goes in once only
  B  Smart Graphics loaded after the Hub: ADDON_LOADED wraps it (PLAYER_ENTERING_WORLD too, alone); its auto check shows nothing
  C  /fsg whatsnew still opens the window (this version's notes, through News.Current)
  D  off (hub.fsgNews.set(false)): Smart Graphics' own Pending is back (news again, the window opens); on again wraps it again
  E  without Smart Graphics (and with one lacking News / Pending): nothing happens, no error
  F  leave no trace: no CVar, binding or macro written by the block; ForeverSmartGraphicsDB and our saved variables as they were

Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot_world  # noqa: E402

HUB = os.path.join(ADDONS, "WowCompanionHub", "Hub.lua")
# Smart Graphics loaded after the Hub: the world's own login, then Smart Graphics and its ADDON_LOADED, then the login events
LATE = ('for _, a in ipairs({ "WowCompanion", "WowCompanionQuests", "WowCompanionHub", "WowCompanionInteract", "WowCompanionSpells" }) do '
        'fire("ADDON_LOADED", a) end')

# Forever Smart Graphics v1.1.1's shapes (News.lua :71-104, Panel/WhatsNew.lua :258-309, Core.lua :420-428)
FSG = r"""
    function LOAD_FSG()
        ForeverSmartGraphicsDB = rawget(_G, "ForeverSmartGraphicsDB") or { news = { seen = "1.1.0" } }   -- (the world answers STUB for a missing global)
        local ns = { db = ForeverSmartGraphicsDB, commands = {} }
        ForeverSmartGraphics = ns
        NEWS_ON = true                          -- false: nothing for players since seen (Pending catches up quietly)
        OWN_CALLS, SHOWN = 0, {}
        local News = {}
        ns.News = News
        function News.Running() return "1.1.1" end
        function News.Pending()
            OWN_CALLS = OWN_CALLS + 1
            local news = ns.db.news
            if news.never or news.seen == "1.1.1" then return nil end
            if not NEWS_ON then news.seen = "1.1.1"; return nil end
            return { entries = { { version = "1.1.1" } }, older = false, from = news.seen }
        end
        function News.Current() return { entries = { { version = "1.1.1" } } } end
        FSG_OWN_PENDING = News.Pending
        local function open(content, auto) SHOWN[#SHOWN + 1] = { auto = auto, from = content.from, n = #content.entries } end
        -- WhatsNew.lua's check(): the auto window after an update
        function FSG_CHECK()
            local pending = ns.News and ns.News.Pending()
            if pending then open(pending, true) end
        end
        function ns.ShowWhatsNew()
            local content = ns.News and ns.News.Current()
            if not content then return end
            open(content, false)
        end
        function ns.commands.whatsnew()
            local news = ns.db.news
            if type(news) == "table" and news.never then news.never = nil end
            ns.ShowWhatsNew()
        end
    end
"""


def snap(L, expr):
    """a plain deep copy of a Lua value (tables as dicts), for before / after"""
    typ = L.eval("type")

    def conv(v, depth=0):
        if typ(v) == "table":
            return {k: conv(x, depth + 1) for k, x in v.items()} if depth < 8 else "deep"
        if typ(v) == "function":
            return "function"
        return v
    return conv(L.eval("rawget(_G, %r)" % expr))


def boot(pre, login=None):
    if login is None:
        L, errs = boot_world(pre=pre)
    else:
        L, errs = boot_world(pre=pre, login=login)
    if errs:
        raise RuntimeError("; ".join(errs)[:400])
    # the block's table through two guards (a Hub without it fails the checks instead of stopping the run)
    L.execute("function FNC(k, ...) local f = WowCompanion.hub.fsgNews; if type(f) == 'table' and type(f[k]) == 'function' then return f[k](...) end end; "
              "function FNV(k) local f = WowCompanion.hub.fsgNews; return type(f) == 'table' and f[k] or nil end; "
              "function FNHAS() return type(WowCompanion.hub.fsgNews) == 'table' end")
    return L, L.globals()


def main():
    fails = []

    def chk(name, ok):
        print(("PASS " if ok else "FAIL ") + name)
        if not ok:
            fails.append(name)

    hub_src = open(HUB, encoding="utf-8").read()
    block = hub_src.rsplit("-- hub99 SMART GRAPHICS' WHAT'S NEW STAYS SHUT", 1)[-1].split("\n-- hub93 THE ADD-ON COST READOUT", 1)[0]
    chk("0. the tag: Hub hub99, its note, hub98's kept", re.search(r'local HV = "hub101"', hub_src) is not None
        and "-- hub99 SMART GRAPHICS' WHAT'S NEW STAYS SHUT" in hub_src and "hub98 LEVELSMITH'S WINDOWS STAY OFF THE TOP SCREEN" in hub_src)

    # A SMART GRAPHICS LOADED BEFORE THE HUB
    L, G = boot(FSG + "LOAD_FSG()")
    db0 = snap(L, "ForeverSmartGraphicsDB")
    ours0 = snap(L, "WowCompanionDB")
    chk("A1. the Pending its window asks answers nil", L.eval("ForeverSmartGraphics.News.Pending()") is None)
    chk("A2. its own Pending never called (%s calls), no seen write (%s)" % (G.OWN_CALLS, G.ForeverSmartGraphicsDB.news.seen),
        G.OWN_CALLS == 0 and G.ForeverSmartGraphicsDB.news.seen == "1.1.0")
    L.execute("FSG_CHECK(); FSG_CHECK()")
    chk("A3. its auto check shows nothing (%d shown)" % len(G.SHOWN), len(G.SHOWN) == 0 and G.OWN_CALLS == 0)
    L.execute("W1 = ForeverSmartGraphics.News.Pending")
    L.execute('fire("ADDON_LOADED", "ForeverSmartGraphics"); fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", false, true)')
    L.execute("FNC('wrap')")
    chk("A4. wrapped once only (the same wrapper after more events), the original kept",
        L.eval("ForeverSmartGraphics.News.Pending == W1") is True and L.eval("FNV('orig') == FSG_OWN_PENDING") is True)
    L.execute("NEWS_ON = false; FSG_CHECK()")
    chk("A5. nothing new for players: its quiet catch-up never runs either (seen %s)" % G.ForeverSmartGraphicsDB.news.seen,
        G.ForeverSmartGraphicsDB.news.seen == "1.1.0" and G.OWN_CALLS == 0)
    L.execute("NEWS_ON = true")

    # C /FSG WHATSNEW
    L.execute("ForeverSmartGraphics.commands.whatsnew()")
    chk("C1. /fsg whatsnew opens the window (this version's notes, not auto): %s" % [dict(G.SHOWN[i]) for i in range(1, len(G.SHOWN) + 1)],
        len(G.SHOWN) == 1 and G.SHOWN[1].auto is False and G.SHOWN[1].n == 1)
    L.execute("ForeverSmartGraphics.ShowWhatsNew()")
    chk("C2. ns.ShowWhatsNew straight: opens again", len(G.SHOWN) == 2 and G.SHOWN[2].auto is False)

    # F LEAVE NO TRACE (A's session)
    chk("F1. no CVar, binding or macro written (the world's spies: %s)" % L.eval("SPY[1]"), int(L.eval("#SPY")) == 0)
    chk("F2. ForeverSmartGraphicsDB as it was (%s -> %s)" % (db0, snap(L, "ForeverSmartGraphicsDB")),
        snap(L, "ForeverSmartGraphicsDB") == db0)
    chk("F3. our saved variables as they were (%s -> %s)" % (ours0, snap(L, "WowCompanionDB")), snap(L, "WowCompanionDB") == ours0)
    chk("F4. the block names no CVar / binding / macro write, nor any saved variables",
        re.search(r"SetCVar|SetBinding|SaveBindings|CreateMacro|EditMacro", block) is None
        and "WowCompanionDB" not in block and "ForeverSmartGraphicsDB" not in block.split("\ndo\n", 1)[-1]
        and re.search(r"\.db\b|\.seen\s*=|\.never\s*=", block.split("\ndo\n", 1)[-1]) is None)

    # D OFF
    L.execute("FNC('set', false)")
    chk("D1. off: Smart Graphics' own Pending is back", L.eval("ForeverSmartGraphics.News.Pending == FSG_OWN_PENDING") is True)
    L.execute("FSG_CHECK()")
    chk("D2. off: news again, the auto window opens (%d shown, its Pending called %s)" % (len(G.SHOWN), G.OWN_CALLS),
        len(G.SHOWN) == 3 and G.SHOWN[3].auto is True and G.SHOWN[3]["from"] == "1.1.0" and G.OWN_CALLS == 1)
    L.execute('fire("PLAYER_ENTERING_WORLD", false, true); fire("ADDON_LOADED", "ForeverSmartGraphics")')
    chk("D3. off: the events do not wrap it again", L.eval("ForeverSmartGraphics.News.Pending == FSG_OWN_PENDING") is True)
    L.execute("FNC('set', true)")
    chk("D4. on again: wrapped again, nil", L.eval("ForeverSmartGraphics.News.Pending ~= FSG_OWN_PENDING") is True
        and L.eval("ForeverSmartGraphics.News.Pending()") is None and G.OWN_CALLS == 1)

    # B SMART GRAPHICS LOADED AFTER THE HUB
    L2, G2 = boot(FSG, login=LATE)
    chk("B0. no Smart Graphics yet: nothing wrapped", L2.eval("FNHAS()") is True and L2.eval("FNV('wrapped')") is None)
    L2.execute('LOAD_FSG(); fire("ADDON_LOADED", "ForeverSmartGraphics")')
    chk("B1. ADDON_LOADED wraps it", L2.eval("ForeverSmartGraphics.News.Pending ~= FSG_OWN_PENDING") is True
        and L2.eval("ForeverSmartGraphics.News.Pending()") is None)
    L2.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10); FSG_CHECK()')
    chk("B2. its auto check shows nothing, its Pending never called", len(G2.SHOWN) == 0 and G2.OWN_CALLS == 0
        and G2.ForeverSmartGraphicsDB.news.seen == "1.1.0")
    L3, G3 = boot(FSG, login=LATE)
    L3.execute('LOAD_FSG(); fire("PLAYER_ENTERING_WORLD", true, false)')
    chk("B3. no ADDON_LOADED heard for it: PLAYER_ENTERING_WORLD wraps it", L3.eval("ForeverSmartGraphics.News.Pending ~= FSG_OWN_PENDING") is True
        and L3.eval("ForeverSmartGraphics.News.Pending()") is None and G3.OWN_CALLS == 0)
    L2.execute("ForeverSmartGraphics.commands.whatsnew()")
    chk("C3. /fsg whatsnew there too", len(G2.SHOWN) == 1 and G2.SHOWN[1].auto is False)
    chk("F5. no CVar, binding or macro written there (%s)" % L2.eval("SPY[1]"), int(L2.eval("#SPY")) == 0)

    # E WITHOUT SMART GRAPHICS / AN ODD SHAPE
    ok = True
    try:
        L4, G4 = boot("")
        L4.execute('fire("ADDON_LOADED", "Other"); fire("PLAYER_ENTERING_WORLD", false, true)')
        L4.execute("FNC('set', false); FNC('set', true)")
        L5, G5 = boot("ForeverSmartGraphics = { News = { Pending = 'no' } }")
        L5.execute('fire("ADDON_LOADED", "ForeverSmartGraphics")')
        L6, G6 = boot("ForeverSmartGraphics = { }")
        L6.execute('fire("PLAYER_ENTERING_WORLD", false, true)')
    except Exception as e:  # noqa: BLE001
        ok = False
        print(e)
    chk("E. without Smart Graphics (or no News / no Pending function): no error, nothing wrapped", ok
        and all(x.eval("FNHAS()") is True and x.eval("FNV('wrapped')") is None for x in (L4, L5, L6))
        and L5.eval("ForeverSmartGraphics.News.Pending") == "no"
        and L6.eval("ForeverSmartGraphics.News") is None)

    print("%d failed" % len(fails))
    return 1 if fails else 0


if __name__ == "__main__":
    sys.exit(main())

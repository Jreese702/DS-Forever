"""issue 716 (a player: a whisper to someone offline closed the composer as if it went): the game answers such a whisper with its
CHAT_MSG_SYSTEM ERR_CHAT_PLAYER_NOT_FOUND_S line and no WHISPER_INFORM. The REAL Chat.lua (with Safety.lua and TapPad.lua) under
tools/wowstub.py, through the real pad cells:
- a whisper DS Forever sent (composer, /w) answered by that line within 5 s: ONE {type "chatt", op "bounce", ok false, why "offline"}
  (no name on the wire) and the mirrored system row carries bounce = true;
- one answer per send; realm / case on either side still match; another name, a late line, a SAY send, a whisper the game's own chat
  box sent: no bounce;
- QuestTrail loaded: the answer to the player's own whisper is still mirrored, and bounces;
- nothing of the game is written (the stub's spies stay empty).
Run: python -B tools/test_whisper_bounce.py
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
ERR_CHAT_PLAYER_NOT_FOUND_S = "No player named '%s' is currently playing."
QT_LOADED = false
C_AddOns = { IsAddOnLoaded = function(a) if a == "QuestTrail" then return QT_LOADED end return true end,
             GetAddOnInfo = function(a) return a, a, "", true, nil end }
SENTCHAT = {}
C_ChatInfo = { SendChatMessage = function(text, kind, lang, target)
    SENTCHAT[#SENTCHAT + 1] = tostring(kind) .. "|" .. tostring(target) .. "|" .. tostring(text) end }
function IsInGuild() return false end
function IsInGroup() return false end
function IsInRaid() return false end
'''


def world(qt=False):
    L = boot(["safety", "tappad"], pre=PRE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    load(CHAT, "@Chat.lua")("WowCompanion")
    L.execute('HOLDER = "pad:chat"; QT_LOADED = %s' % ("true" if qt else "false"))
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


def whisper(L, name, text="hi"):
    """the composer: Whisper type (22), spell the target (14 .. 15), the text, Send (23)"""
    tap(L, "chq", 22)
    tap(L, "chq", 14)
    type_text(L, name)
    tap(L, "chq", 15)
    type_text(L, text)
    tap(L, "chq", 23)


def system(L, text, wait=0.0):
    n0 = nsent(L)
    if wait:
        L.execute('NOW = NOW + %f' % wait)
    L.execute('fire("CHAT_MSG_SYSTEM", %s, "")' % json.dumps(text))
    L.execute('runTimers(NOW + 5); tick(1.0)')
    return n0


def bounces(L, start=0):
    return [d for d in docs(L, start, "chatt") if d.get("op") == "bounce"]


def raw_bounces(L, start=0):
    out = []
    for i in range(start + 1, nsent(L) + 1):
        s = L.eval('SENT[%d]' % i)
        if '"bounce"' in s and '"chatt"' in s:
            out.append(s)
    return out


def row_for(L, text):
    chats = [d for d in docs(L, typ="chat") if isinstance(d.get("chat"), dict)]
    if not chats:
        return None
    rows = [r for r in (chats[-1]["chat"].get("lines") or []) if r.get("text") == text]
    return rows[-1] if rows else None


def line(name):
    return "No player named '%s' is currently playing." % name


passed = 0


def ok(cond, what):
    global passed
    assert cond, what
    passed += 1


# ---------------------------------------------------------------- 1. a typed whisper to nobody online: one bounce, no name on the wire
L = world()
whisper(L, "Nobodyhere")
ok(sentchat(L)[-1] == "WHISPER|Nobodyhere|hi", "the whisper went: %r" % sentchat(L))
n0 = system(L, line("Nobodyhere"))
b = bounces(L, n0)
ok(len(b) == 1, "one bounce: %r" % b)
ok(b[0]["ok"] is False and b[0]["why"] == "offline" and b[0]["v"] == "chat46", "its shape: %r" % b[0])
ok(all("Nobodyhere" not in s for s in raw_bounces(L, n0)), "no name in the bounce: %r" % raw_bounces(L, n0))
r = row_for(L, line("Nobodyhere"))
ok(r is not None and r.get("ch") == "system" and r.get("bounce") is True, "the mirrored row is system, bounce true: %r" % r)

# ---------------------------------------------------------------- 2. one answer per send
n0 = system(L, line("Nobodyhere") + " ")       # a second line (its own text, so its row is told apart)
n1 = system(L, line("Nobodyhere"))
ok(bounces(L, n0) == [], "a second line: no second bounce")
rows = [x for x in [d for d in docs(L, typ="chat") if isinstance(d.get("chat"), dict)][-1]["chat"]["lines"]
        if x.get("text") == line("Nobodyhere")]
ok(len(rows) >= 2 and rows[-1].get("bounce") is None, "the second row carries no bounce: %r" % rows)

# ---------------------------------------------------------------- 3. realm / case on either side still match
L = world()
whisper(L, "Nobodyhere-Realm")
n0 = system(L, line("nobodyhere"))
ok(len(bounces(L, n0)) == 1, "typed with a realm, the game's line without, other case: bounce")
whisper(L, "nobodyhere")
n0 = system(L, line("Nobodyhere-Otherrealm"))
ok(len(bounces(L, n0)) == 1, "typed without a realm, the game's line with one: bounce")

# ---------------------------------------------------------------- 4. another name's line: no bounce
L = world()
whisper(L, "Nobodyhere")
n0 = system(L, line("Otherone"))
ok(bounces(L, n0) == [], "another name: no bounce")
r = row_for(L, line("Otherone"))
ok(r is not None and r.get("bounce") is None, "its row is a plain system line: %r" % r)

# ---------------------------------------------------------------- 5. the line 6 s after the send: no bounce
L = world()
whisper(L, "Nobodyhere")
n0 = system(L, line("Nobodyhere"), wait=6.0)
ok(bounces(L, n0) == [], "6 s late: no bounce")

# ---------------------------------------------------------------- 6. a SAY send then the line: no bounce
L = world()
tap(L, "chq", 16)
type_text(L, "hello")
tap(L, "chq", 23)
ok(sentchat(L)[-1] == "SAY|nil|hello", "a SAY went: %r" % sentchat(L))
n0 = system(L, line("Nobodyhere"))
ok(bounces(L, n0) == [], "after a SAY: no bounce")

# ---------------------------------------------------------------- 7. a whisper the game's own chat box sent: no bounce (DS Forever's only)
L = world()
L.execute('C_ChatInfo.SendChatMessage("hey", "WHISPER", nil, "Nobodyhere")')
n0 = system(L, line("Nobodyhere"))
ok(bounces(L, n0) == [], "the game's chat box whisper: no bounce")

# ---------------------------------------------------------------- 8. "/w name text" from the composer: bounce
L = world()
tap(L, "chq", 16)
type_text(L, "/w Nobodyhere hi")
tap(L, "chq", 23)
ok(sentchat(L) and sentchat(L)[-1] == "WHISPER|Nobodyhere|hi", "/w whispered: %r" % sentchat(L))
n0 = system(L, line("Nobodyhere"))
ok(len(bounces(L, n0)) == 1, "/w: bounce")

# ---------------------------------------------------------------- 9. QuestTrail loaded: the own whisper's answer still mirrored, and bounces
L = world(qt=True)
n0 = system(L, line("Peerone"))
ok(row_for(L, line("Peerone")) is None and bounces(L, n0) == [], "QuestTrail's own peer line: kept out, no bounce")
whisper(L, "Nobodyhere")
n0 = system(L, line("Nobodyhere"))
ok(len(bounces(L, n0)) == 1, "QuestTrail loaded: the own whisper bounces")
r = row_for(L, line("Nobodyhere"))
ok(r is not None and r.get("bounce") is True, "QuestTrail loaded: the own whisper's answer is mirrored: %r" % r)

# ---------------------------------------------------------------- 10. no trace
ok(L.eval('#SPY') == 0, "no trace: %r" % L.eval('table.concat(SPY, ",")'))

print("test_whisper_bounce: %d checks passed" % passed)

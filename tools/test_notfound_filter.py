"""chat37 (issue #400, 2026-11-16: "The chat is constantly spammed with 'No player named (name) (realm) is currently playing'"; its report:
QuestTrail still installed until that start). QuestTrail's Shared Trail whispers its peers; one gone offline answers with the game's
ERR_CHAT_PLAYER_NOT_FOUND_S. chat25 kept those lines out while QuestTrail is loaded, but chat26 also asked for the app's QuestTrail
mode (WC.qtMode), which is never on since QuestTrail was retired as a quest-tracking mode (2026-11-12): the filter was dead. The REAL
Chat.lua (with Safety.lua and TapPad.lua) under tools/wowstub.py:
- QuestTrail loaded, its mode never set: the line is kept out of both chats (the game's chat filter and our chat document)
- QuestTrail not loaded: the line shows (another add-on's, or the game's own answer)
- an answer to a whisper the player sent in the last 2 minutes still shows (C_ChatInfo.SendChatMessage or SendChatMessage)
- any other system line shows; nothing of the game is written (the stub's spies stay empty)
chat47 (issues 739 / 734, "bgs errr": Chat.lua:458 "attempt to index local 'text' (a secret string value)" in battlegrounds):
- a SECRET system line (type() says "string", any index throws, as the game's) makes hide() and the game's filter answer false, no error
- the same stand-in on the chat event path (our own chat document) does not throw either
- QuestTrail not loaded at our load: NO filter is put into the game's chat frame (none of our code runs there); QuestTrail loading later
  (its ADDON_LOADED) puts it in, once, and the normal "No player named" hiding then works
- the 1.0.61 Chat.lua (chat46) threw on the same stand-in (the report's error, measured)
Run: python -B tools/test_notfound_filter.py
"""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot      # noqa: E402

CHAT = open(os.path.join(ADDONS, "WowCompanion", "Chat.lua"), encoding="utf-8").read()
passes = fails = 0


def check(ok, what, got=None):
    global passes, fails
    if ok:
        passes += 1; print('PASS', what)
    else:
        fails += 1; print('FAIL', what, '->', got)


PRE = r'''
ERR_CHAT_PLAYER_NOT_FOUND_S = "No player named '%s' is currently playing."
QT_LOADED = true
C_AddOns = { IsAddOnLoaded = function(a) if a == "QuestTrail" then return QT_LOADED end return true end,
             GetAddOnInfo = function(a) return a, a, "", true, nil end }
SENTCHAT = {}
C_ChatInfo = { SendChatMessage = function(text, kind, lang, target) SENTCHAT[#SENTCHAT + 1] = tostring(target) end }
function SendChatMessage(text, kind, lang, target) SENTCHAT[#SENTCHAT + 1] = tostring(target) end
FILTERS = {}
function ChatFrame_AddMessageEventFilter(ev, fn) FILTERS[ev] = fn end
WowCompanion.capture.take = function() return false, "busy" end
WowCompanion.capture.release = function() return true end
'''

L = boot(["safety", "tappad"], pre=PRE)
load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
load(CHAT, "@Chat.lua")("WowCompanion")
L.execute('fire("PLAYER_LOGIN"); runTimers(NOW + 3)')

hide = L.eval('function(t) return WowCompanion.notFound.hide(t) and true or false end')
game = L.eval('function(t) local f = FILTERS.CHAT_MSG_SYSTEM; if not f then return "none" end; return f(nil, "CHAT_MSG_SYSTEM", t) and true or false end')
line = "No player named 'Petra Stonewell-Realm' is currently playing."

check(L.eval('WowCompanion.qtMode') is None, 'the retired mode is never set (the app no longer sends qtmode on)')
check('local CHATV = "chat47"' in CHAT, 'Chat.lua is chat47 (chat37n merged, then chat40, chat41, chat42, chat43)')
check(hide(line) is True, 'QuestTrail loaded, mode off: our chat keeps the offline-peer line out', hide(line))
check(game(line) is True, 'QuestTrail loaded, mode off: the game\'s chat filter keeps it out too', game(line))

L.execute('QT_LOADED = false')
check(hide(line) is False and game(line) is False, 'QuestTrail not loaded: the line shows', (hide(line), game(line)))
L.execute('QT_LOADED = true')

L.execute('C_ChatInfo.SendChatMessage("hi", "WHISPER", nil, "Petra Stonewell-Realm")')
check(hide(line) is False, 'the player\'s own whisper (C_ChatInfo) in the last 2 minutes: its answer shows', hide(line))
L.execute('NOW = NOW + 121')
check(hide(line) is True, '2 minutes later the same name is QuestTrail\'s again', hide(line))
L.execute('SendChatMessage("yo", "WHISPER", nil, "Bram")')
check(hide("No player named 'Bram' is currently playing.") is False, 'the player\'s own whisper (SendChatMessage): its answer shows')

# the cause, measured: 1.0.32's Chat.lua (chat36) let the same line through with the mode off
import subprocess  # noqa: E402
try:
    OLD = subprocess.run(['git', '-C', os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'show',
                          '1d1906b2:companion/app/src/main/assets/companion/addons/WowCompanion/Chat.lua'],
                         capture_output=True, check=True).stdout.decode('utf-8')
except Exception:
    OLD = None
if OLD:
    L0 = boot(["safety", "tappad"], pre=PRE)
    L0.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')(OLD, "@Chat.lua")("WowCompanion")
    L0.execute('fire("PLAYER_LOGIN"); runTimers(NOW + 3)')
    h0 = L0.eval('function(t) return WowCompanion.notFound.hide(t) and true or false end')
    check(h0(line) is False, 'chat36 (1.0.32), QuestTrail loaded and its mode off: the line came through (the report)', h0(line))
check(hide("You are now Away.") is False and game("You are now Away.") is False, 'any other system line shows')

# chat47: a secret string stand-in. The game's secret: type() says "string", issecretvalue() says true, and indexing it (text:match)
# throws. The stub's SECRETV is a table, so this one also answers "string" to type().
SECRET_PRE = r"""
TOUCHED = 0   -- review: every index of the secret AND every string-library call handed it (on this client even a pcall'd index of a
              -- secret is a blocked action logged as ours, Safety k4): the guard must stop it before, not a pcall after
SECRETS = setmetatable({}, { __index = function() TOUCHED = TOUCHED + 1; error("attempt to index local 'text' (a secret string value)") end,
                             __tostring = function() return "(secret)" end })   -- the stub's send spy prints its target
local rtype, rsecret = type, issecretvalue
function type(v) if rawequal(v, SECRETS) then return "string" end return rtype(v) end
function issecretvalue(v) if rawequal(v, SECRETS) then return true end return rsecret(v) end
for _, k in ipairs({ "match", "find", "gmatch", "gsub", "sub", "lower", "upper", "len", "byte", "format", "rep" }) do
    local real = string[k]
    string[k] = function(a, ...) if rawequal(a, SECRETS) then TOUCHED = TOUCHED + 1 end return real(a, ...) end
end
"""
L.execute(SECRET_PRE)
check(L.eval('type(SECRETS)') == 'string', 'the stand-in answers type() "string", as the game\'s secret does')
check(L.eval('(pcall(function() return SECRETS:match("x") end))') is False, 'and indexing it throws, as the game\'s does')
L.execute('TOUCHED = 0')
safe = L.eval('function() local ok, r = pcall(WowCompanion.notFound.hide, SECRETS); return ok, r end')
ok, r = safe()
check(ok is True and r is False, 'chat47: hide() on a secret line answers false, no error (Chat.lua:458 threw here)', (ok, r))
gsafe = L.eval('function() local ok, r = pcall(FILTERS.CHAT_MSG_SYSTEM, nil, "CHAT_MSG_SYSTEM", SECRETS); return ok, r end')
ok, r = gsafe()
check(ok is True and r is False, 'chat47: the game\'s chat filter on a secret line: false, no error (the line shows, untouched)', (ok, r))
ev = L.eval('function() return (pcall(WowCompanion.onChat, "CHAT_MSG_SYSTEM", SECRETS, "", "", "", "", "", 0, 0, "", 0, 1, "")) end')
check(ev() is True, 'chat47: the secret line on our own chat event path: no error')
check(hide(line) is True and game(line) is True, 'chat47: with QuestTrail loaded the normal "No player named" line is still kept out of both')
L.execute('WowCompanion.notFound.sent("Petra Stonewell-Realm")')
check(L.eval('(pcall(WowCompanion.notFound.key, SECRETS))') is True and L.eval('WowCompanion.notFound.key(SECRETS)') is None,
      'chat47: key() of a secret name is nil, no error')
own = L.eval('function() return (pcall(C_ChatInfo.SendChatMessage, "hi", "WHISPER", nil, SECRETS)) end')
check(own() is True, 'chat47: a whisper sent to a secret target: the post-hook reads nothing, no error')
check(L.eval('TOUCHED') == 0, 'review: none of the above touched the secret (no index, no string call): str() stopped it first', L.eval('TOUCHED'))

# chat47: QuestTrail NOT loaded at our load: no filter in the game's chat frame at all; QuestTrail loading later puts it in, once
L2 = boot(["safety", "tappad"], pre=PRE.replace('QT_LOADED = true', 'QT_LOADED = false'))
L2.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')(CHAT, "@Chat.lua")("WowCompanion")
L2.execute('fire("PLAYER_LOGIN"); runTimers(NOW + 3)')
check(L2.eval('FILTERS.CHAT_MSG_SYSTEM') is None, 'chat47: QuestTrail not loaded: no filter in the game\'s chat frame (none of our code runs there)')
L2.execute(SECRET_PRE)
check(L2.eval('(pcall(WowCompanion.notFound.hide, SECRETS))') is True, 'chat47: no QuestTrail, a secret line: hide() no error')
L2.execute('ADDS = 0; local real = ChatFrame_AddMessageEventFilter; ChatFrame_AddMessageEventFilter = function(...) ADDS = ADDS + 1; return real(...) end')
L2.execute('QT_LOADED = true; fire("ADDON_LOADED", "QuestTrail"); fire("ADDON_LOADED", "SomethingElse"); fire("PLAYER_LOGIN")')
check(L2.eval('FILTERS.CHAT_MSG_SYSTEM') is not None and L2.eval('ADDS') == 1,
      'chat47: QuestTrail loads later: its ADDON_LOADED puts the filter in, once', L2.eval('ADDS'))
g2 = L2.eval('function(t) return FILTERS.CHAT_MSG_SYSTEM(nil, "CHAT_MSG_SYSTEM", t) and true or false end')
check(g2(line) is True and g2("You are now Away.") is False, 'chat47: then the "No player named" line is kept out, any other shows')
L2.execute('TOUCHED = 0')
ok, r = L2.eval('function() return pcall(FILTERS.CHAT_MSG_SYSTEM, nil, "CHAT_MSG_SYSTEM", SECRETS) end')()
check(ok is True and r is False, 'chat47: and a secret line there: false, no error', (ok, r))
check(L2.eval('TOUCHED') == 0, 'review: the late-joined filter never touched the secret either', L2.eval('TOUCHED'))

# the cause, measured: 1.0.61's Chat.lua (chat46) threw on the same stand-in
try:
    OLD46 = subprocess.run(['git', '-C', os.path.dirname(os.path.dirname(os.path.abspath(__file__))), 'show',
                            '0bdfea212:companion/app/src/main/assets/companion/addons/WowCompanion/Chat.lua'],
                           capture_output=True, check=True).stdout.decode('utf-8')
except Exception:
    OLD46 = None
if OLD46:
    L3 = boot(["safety", "tappad"], pre=PRE)
    L3.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')(OLD46, "@Chat.lua")("WowCompanion")
    L3.execute(SECRET_PRE)
    check(L3.eval('(pcall(FILTERS.CHAT_MSG_SYSTEM, nil, "CHAT_MSG_SYSTEM", SECRETS))') is False,
          'chat46 (1.0.61): the game\'s filter threw on a secret line (the 739 / 734 reports)')

spy = [L.eval('SPY[%d]' % i) for i in range(1, int(L.eval('#SPY')) + 1)]
check(not spy, 'nothing of the game written (no binding, CVar, macro, Blizzard window)', spy)

print('\n%d passed, %d failed' % (passes, fails))
sys.exit(1 if fails else 0)

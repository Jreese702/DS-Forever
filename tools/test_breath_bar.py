"""hub81 THE BREATH BAR (the game's mirror timers), the add-on's half, off-device: the REAL Hub.lua (the world files) under
tools/wowstub.py's game.

    python -B tools/test_breath_bar.py

The user on test 1545: "The breath bar when underwater is showing on the top screen. It should show below the cast and swing bar and
flash the bottom screen red when below 25%".
Proves: (a) the tag; (b) MIRROR_TIMER_START sends one "mirror" document (type, value, max, scale, label), PAUSE marks it paused, STOP
empties it, the value moves on by the scale when the progress read is not plain, a login rescans GetMirrorTimerInfo; (c) a login
WITHOUT the app leaves the game's MirrorTimer frames as they are (hub67's rule); (d) the app's ONE restore tap ("ui" 34) hides them -
alpha 0, the mouse off - and the document says `hid`; the game's OnShow gets the 0 back; (e) a fight: /wcui reset and the hook touch
nothing (no SetAlpha, no EnableMouse, no blocked call) until PLAYER_REGEN_ENABLED, then the frames are back as they were (their own
alpha, their mouse); (f) a protected frame is never touched; (g) single screen mode drives too and the document carries our top cast
bar's box `cb`; (h) nothing of the game's written (CVar, binding, macro). Needs lupa. Exit code 1 on any failure."""
import json
import os
import re
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import ADDONS, boot_world      # noqa: E402

FAILS = []
PASSES = [0]


def check(ok, what):
    print(("PASS " if ok else "FAIL ") + what)
    if ok:
        PASSES[0] += 1
    else:
        FAILS.append(what)


HUB = open(os.path.join(ADDONS, "WowCompanionHub", "Hub.lua"), encoding="utf-8").read()
check(re.search(r'local HV = "hub100"', HUB) is not None, "a. the tag: Hub hub89 (the int/1554 merge of fix/breath-bar's hub88)")
check("hub81 THE BREATH BAR" in HUB, "a. the block's note is there")

PRE = r'''
-- the game's mirror timers' frames (made before the add-ons, as the game's own UI is); one counts every touch in a fight
MT_TOUCH, MT_MOUSE = 0, {}
local function mk(name, alpha, mouse)
    local f = CreateFrame("Frame", name, UIParent)
    f._alpha = alpha
    MT_MOUSE[name] = mouse
    rawset(f, "SetAlpha", function(self, a) if COMBAT then MT_TOUCH = MT_TOUCH + 1 end; self._alpha = a end)
    rawset(f, "EnableMouse", function(self, on) if COMBAT then MT_TOUCH = MT_TOUCH + 1 end; MT_MOUSE[name] = on and true or false end)
    rawset(f, "IsMouseEnabled", function(self) return MT_MOUSE[name] end)
    rawset(f, "IsProtected", function(self) return rawget(self, "_protected") and true or false end)
    return f
end
mk("MirrorTimerContainer", 0.9, true)
mk("MirrorTimer1", 1, false)
mk("MirrorTimer2", 1, false)
PROG = {}
function GetMirrorTimerProgress(name) return PROG[name] end
INFO = {}
function GetMirrorTimerInfo(i) local r = INFO[i]; if r then return r[1], r[2], r[3], r[4], r[5], r[6] end; return "UNKNOWN", 0, 0, 0, 0, "" end
WRITES = 0
SlashCmdList = {}                -- (the stub world has none: /wcui must be a real handler here)
local function count() WRITES = WRITES + 1 end
SetCVar = count; SetBinding = count; SetBindingClick = count; SaveBindings = count; CreateMacro = count; EditMacro = count
'''

L, errs = boot_world(pre=PRE)
check(not errs, "the world loads (%s)" % "; ".join(errs)[:300])


def sends(lua):
    return L.eval('''(function() local out = {}; local s = WowCompanion.send; WowCompanion.send = function(x) out[#out + 1] = x end
        local ok, e = pcall(function() %s end); WowCompanion.send = s; if not ok then out[#out + 1] = "ERR " .. tostring(e) end
        return out end)()''' % lua)


def mirrors(out):
    got = []
    for i in range(1, len(out) + 1):
        s = out[i]
        if isinstance(s, str) and s.startswith("ERR "):
            got.append({"err": s})
            continue
        try:
            d = json.loads(s)
        except Exception:      # noqa: BLE001
            continue
        if d.get("type") == "mirror":
            got.append(d)
    return got


def alpha(n):
    return L.eval('_G["%s"]._alpha' % n)


def mouse(n):
    return L.eval('MT_MOUSE["%s"]' % n)


# ---- (c) a login without the app: the game's frames as they were
check(alpha("MirrorTimerContainer") == 0.9 and alpha("MirrorTimer1") == 1, "c. a login without the app: the game's frames untouched")
check(L.eval('WowCompanion.hub.mt ~= nil'), "b. the block is loaded (hub.mt)")

# ---- (b) the document
d = mirrors(sends('fire("MIRROR_TIMER_START", "BREATH", 180000, 180000, -1, 0, "Breath")'))
check(len(d) == 1 and "err" not in d[0], "b. MIRROR_TIMER_START sends one mirror document (%s)" % d)
k = d[0].get("k") if d else None
check(k == [{"t": "BREATH", "v": 180000, "m": 180000, "s": -1, "l": "Breath"}], "b. its timer: type, value, max, scale, label (%s)" % k)
check(d and "hid" not in d[0], "c. no app: the document says nothing is hidden")
check(alpha("MirrorTimerContainer") == 0.9, "c. a timer starting without the app hides nothing")

L.execute('NOW = NOW + 10')
d = mirrors(sends('WowCompanion.hub.mt.emit()'))
check(d and d[0]["k"][0]["v"] == 170000, "b. no plain progress read: the value moved on by the scale (%s)" % (d and d[0]["k"]))
L.execute('PROG.BREATH = 150000')
d = mirrors(sends('WowCompanion.hub.mt.emit()'))
check(d and d[0]["k"][0]["v"] == 150000, "b. the game's progress read wins when plain (%s)" % (d and d[0]["k"]))
d = mirrors(sends('fire("MIRROR_TIMER_PAUSE", "BREATH", 1)'))
check(d and d[0]["k"][0].get("p") == 1, "b. MIRROR_TIMER_PAUSE: paused (%s)" % (d and d[0]["k"]))
d = mirrors(sends('fire("MIRROR_TIMER_PAUSE", "BREATH", 0)'))
check(d and "p" not in d[0]["k"][0], "b. unpaused again")
d = mirrors(sends('fire("MIRROR_TIMER_START", "EXHAUSTION", 60000, 60000, -1, 0, "Fatigue")'))
check(d and [x["t"] for x in d[0]["k"]] == ["BREATH", "EXHAUSTION"], "b. two at once, breath first (%s)" % (d and d[0]["k"]))
d = mirrors(sends('fire("MIRROR_TIMER_STOP", "BREATH"); fire("MIRROR_TIMER_STOP", "EXHAUSTION")'))
check(d and d[-1]["k"] == [], "b. MIRROR_TIMER_STOP: none left (%s)" % (d and d[-1]))
# a secret (not plain) value drops the timer
L.execute('WowCompanion.__isPlain = WowCompanion.isPlain')
d = mirrors(sends('fire("MIRROR_TIMER_START", "BREATH", 0/0, 180000, -1, 0, "Breath")'))
check(not d, "b. a value that is not a number sends nothing (%s)" % d)

# the resync while one runs (every 5 s), quiet with none
L.execute('PROG.BREATH = nil; fire("MIRROR_TIMER_START", "BREATH", 90000, 180000, -1, 0, "Breath")')
L.execute('NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(not d, "b. no resync a second later")
L.execute('NOW = NOW + 5')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(len(d) == 1 and d[0]["k"][0]["v"] == 84000, "b. a resync 5 s on, the value moved (%s)" % (d and d[0]["k"]))
L.execute('fire("MIRROR_TIMER_STOP", "BREATH"); NOW = NOW + 10')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(not d, "b. nothing running: no resync")

# a login / reload rescans the game's list
L.execute('INFO[1] = { "BREATH", 180000, 180000, -1, 0, "Breath" }; PROG.BREATH = 120000')
d = mirrors(sends('fire("PLAYER_ENTERING_WORLD", false, true)'))
check(d and d[-1]["k"] == [{"t": "BREATH", "v": 120000, "m": 180000, "s": -1, "l": "Breath"}], "b. a reload rescans GetMirrorTimerInfo (%s)" % (d and d[-1]))
check(alpha("MirrorTimerContainer") == 0.9, "c. the reload hides nothing without the app")

# ---- (d) the app's one restore tap
ok_tap = L.eval('(function() local ok = hwTap("ui", 34); return ok end)()')
check(ok_tap, "d. the restore cell ui 34 is on the pad")
check(alpha("MirrorTimerContainer") == 0 and alpha("MirrorTimer1") == 0 and alpha("MirrorTimer2") == 0, "d. the restore tap hides the game's frames (alpha 0)")
check(mouse("MirrorTimerContainer") is False, "d. ... the mouse off")
d = mirrors(sends('WowCompanion.hub.mt.emit()'))
check(d and d[0].get("hid") == 1, "d. the document says hid (%s)" % (d and d[0].get("hid")))
# the game shows a timer again with its alpha up: the OnShow hook puts the 0 back (out of combat)
L.execute('local f = MirrorTimer1; f._alpha = 1; f:Hide(); f:Show()')
check(alpha("MirrorTimer1") == 0, "d. OnShow: the 0 is back out of combat (%s)" % alpha("MirrorTimer1"))

# ---- (e) a fight: nothing touched
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); VIOL = {}; MirrorTimer1._alpha = 1; MirrorTimer1:Hide(); MirrorTimer1:Show()')
check(L.eval('MT_TOUCH') == 0, "e. a fight: the OnShow hook touches nothing (%s)" % L.eval('MT_TOUCH'))
# the breath block's own work in a fight (the drive dropped, applied, the tick): nothing blocked
L.execute('WowCompanion.hub.mt.reset = true; WowCompanion.hub.mt.apply(); WowCompanion.hub.mt.tick(); WowCompanion.hub.mt.reset = false')
check(L.eval('#VIOL') == 0 and L.eval('MT_TOUCH') == 0, "e. no blocked call from the breath block in the fight (%s)" % L.eval('VIOL[1]'))
L.execute('MirrorTimer1._alpha = 0')
L.execute('WowCompanion.hub.memReset()')                # (what /wcui reset runs)
check(L.eval('MT_TOUCH') == 0, "e. /wcui reset in a fight touches no mirror frame (%s)" % L.eval('MT_TOUCH'))
check(alpha("MirrorTimerContainer") == 0, "e. ... they stay hidden until the fight ends")
L.execute('NOW = NOW + 2')
sends('WowCompanion.hub.mt.tick()')
check(L.eval('MT_TOUCH') == 0, "e. the tick in a fight touches nothing")
d = mirrors(sends('COMBAT = false; fire("PLAYER_REGEN_ENABLED")'))
check(alpha("MirrorTimerContainer") == 0.9 and alpha("MirrorTimer1") == 1, "e. the fight's end: back as they were (%s, %s)" % (alpha("MirrorTimerContainer"), alpha("MirrorTimer1")))
check(mouse("MirrorTimerContainer") is True and mouse("MirrorTimer1") is False, "e. ... and their mouse as it was")
check(d and "hid" not in d[-1], "e. the document says shown again (%s)" % d)
# after the reset a tick keeps them shown (no app drive until the next restore)
L.execute('NOW = NOW + 2')
sends('WowCompanion.hub.mt.tick()')
check(alpha("MirrorTimerContainer") == 0.9, "e. after /wcui reset they stay shown")
L.execute('NOW = NOW + 5; hwTap("ui", 34)')
check(alpha("MirrorTimerContainer") == 0, "e. the next restore tap hides them again")
# the restore tap in a fight waits too
L.execute('SlashCmdList["WCUI"]("reset"); COMBAT = true; fire("PLAYER_REGEN_DISABLED"); MT_TOUCH = 0')
L.execute('NOW = NOW + 5; hwTap("ui", 34)')
check(L.eval('MT_TOUCH') == 0 and alpha("MirrorTimerContainer") == 0.9, "e. a restore tap in a fight waits (touch %s, alpha %s)" % (L.eval('MT_TOUCH'), alpha("MirrorTimerContainer")))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED")')
check(alpha("MirrorTimerContainer") == 0, "e. ... and hides at the fight's end")

# ---- (f) a protected frame is never touched
L.execute('SlashCmdList["WCUI"]("reset"); PROTECT(MirrorTimer2); MirrorTimer2._alpha = 0.5; NOW = NOW + 5; hwTap("ui", 34)')
check(alpha("MirrorTimer2") == 0.5, "f. a protected frame is left alone (%s)" % alpha("MirrorTimer2"))

# ---- (g) single screen mode drives, and carries our top cast bar's box
L.execute('SlashCmdList["WCUI"]("reset")')
check(alpha("MirrorTimerContainer") == 0.9, "g. reset: shown (%s)" % alpha("MirrorTimerContainer"))
L.execute('''WowCompanion.hub.mt.reset = false; WowCompanion.hub.mt.drive = false
    __single = true
    WowCompanion.padMap = WowCompanion.padMap or {}
    local pm = WowCompanion.padMap; pm.__single0 = pm.single; pm.single = function() return __single end
    WowCompanion.nbar = WowCompanion.nbar or {}
    local nb = WowCompanion.nbar; nb.top = nb.top or {}
    nb.top.cbAt = { x = 852, y = 700, w = 216, h = 44, cx = 960, cy = 720, kk = 1, H = 1080 }
    nb.topScreen = function() return 1920, 1080, 1 end''')
L.execute('PROG.BREATH = 100000; fire("MIRROR_TIMER_START", "BREATH", 100000, 180000, -1, 0, "Breath")')
L.execute('NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(alpha("MirrorTimerContainer") == 0, "g. single screen mode hides the game's frames")
check(d and d[-1].get("cb") == {"x": 852, "y": 700, "w": 216, "h": 44, "W": 1920, "H": 1080}, "g. the document carries our top cast bar's box (%s)" % (d and d[-1].get("cb")))
L.execute('__single = false; NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(alpha("MirrorTimerContainer") == 0.9, "g. single mode off (no restore tap): shown again")
check(d and "cb" not in d[-1], "g. ... and no cb (%s)" % (d and d[-1].get("cb")))

# ---- (i) fix/breath-bar, hub88 THE FIRST READ (the user, 2026-12-01: "When going under water it flashes at 0 seconds for a bit before
# starting its normal timer"): the game's progress read is 0 on MIRROR_TIMER_START's own frame while the timer is full
check('hub88 THE FIRST READ' in HUB and 'hub88 THE BREATH BAR NEVER STARTS AT 0' in HUB, "i. hub88's notes are there")
L.execute('fire("MIRROR_TIMER_STOP", "BREATH"); fire("MIRROR_TIMER_STOP", "EXHAUSTION"); NOW = NOW + 10')
L.execute('PROG.BREATH = 0')
d = mirrors(sends('fire("MIRROR_TIMER_START", "BREATH", 180000, 180000, -1, 0, "Breath")'))
check(d and d[-1]["k"] and d[-1]["k"][0]["v"] == 180000, "i. START with the read still 0: the event's full value goes out, never 0 (%s)" % (d and d[-1]["k"]))
L.execute('NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.emit()'))
check(d and d[0]["k"][0]["v"] == 179000, "i. the read still 0 a second on: the timer's own clock (%s)" % (d and d[0]["k"]))
L.execute('PROG.BREATH = 178500')
d = mirrors(sends('WowCompanion.hub.mt.emit()'))
check(d and d[0]["k"][0]["v"] == 178500, "i. the real read past 0 wins again (%s)" % (d and d[0]["k"]))
# pause / unpause with a 0 read in between: no 0 sent
L.execute('PROG.BREATH = 0')
d = mirrors(sends('fire("MIRROR_TIMER_PAUSE", "BREATH", 1)'))
check(d and d[0]["k"][0].get("p") == 1 and d[0]["k"][0]["v"] > 170000, "i. PAUSE with a 0 read: paused at its real value (%s)" % (d and d[0]["k"]))
L.execute('NOW = NOW + 3')
d = mirrors(sends('fire("MIRROR_TIMER_PAUSE", "BREATH", 0)'))
check(d and "p" not in d[0]["k"][0] and d[0]["k"][0]["v"] > 170000, "i. unpaused: the held value, no 0 (%s)" % (d and d[0]["k"]))
# drowning: the clock run out AND the read 0 -> 0 is real
L.execute('PROG.BREATH = 0; NOW = NOW + 200')
d = mirrors(sends('WowCompanion.hub.mt.emit()'))
check(d and d[0]["k"][0]["v"] == 0, "i. drowning (the clock out too): 0 is sent (%s)" % (d and d[0]["k"]))
d = mirrors(sends('fire("MIRROR_TIMER_STOP", "BREATH")'))
check(d and d[-1]["k"] == [], "i. STOP: none left, nothing else sent (%s)" % d)
# an event that itself says 0 (value unknown at the start): sent at 0 once, then sent again on the next 1 s tick once it reads past 0
L.execute('PROG.BREATH = 0; NOW = NOW + 10')
d = mirrors(sends('fire("MIRROR_TIMER_START", "BREATH", 0, 180000, -1, 0, "Breath")'))
check(d and d[-1]["k"][0]["v"] == 0, "i. an event of 0 with a 0 read: 0 (the app shows nothing for it) (%s)" % (d and d[-1]["k"]))
L.execute('NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(not d, "i. still 0 a second on: no extra document")
L.execute('PROG.BREATH = 177000; NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(len(d) == 1 and d[0]["k"][0]["v"] == 177000, "i. the first real read goes out on the next tick, not at the 5 s resync (%s)" % (d and d[0]["k"]))
L.execute('NOW = NOW + 1')
d = mirrors(sends('WowCompanion.hub.mt.tick()'))
check(not d, "i. ... once (the next tick quiet)")
L.execute('fire("MIRROR_TIMER_STOP", "BREATH")')
# a reload while a timer runs with the read at 0: the list's value, not 0
L.execute('INFO[1] = { "BREATH", 120000, 180000, -1, 0, "Breath" }; PROG.BREATH = 0')
d = mirrors(sends('fire("PLAYER_ENTERING_WORLD", false, true)'))
check(d and d[-1]["k"] and d[-1]["k"][0]["v"] == 120000, "i. a reload with a 0 read: GetMirrorTimerInfo's value (%s)" % (d and d[-1]["k"]))
L.execute('INFO[1] = nil; fire("MIRROR_TIMER_STOP", "BREATH"); PROG.BREATH = nil')

# ---- (j) fix/breath-bar: single screen mode's cb is the cast bar's one spot, in a fight and out of one (the Wings resting out of
# combat move only the Wings' frames: the bar's box the document carries is the same)
L.execute('__single = true; NOW = NOW + 2; fire("MIRROR_TIMER_START", "BREATH", 100000, 180000, -1, 0, "Breath")')
L.execute('NOW = NOW + 1')
out_cb = mirrors(sends('WowCompanion.hub.mt.emit()'))
L.execute('COMBAT = true; fire("PLAYER_REGEN_DISABLED"); NOW = NOW + 1')
in_cb = mirrors(sends('WowCompanion.hub.mt.emit()'))
L.execute('COMBAT = false; fire("PLAYER_REGEN_ENABLED"); fire("MIRROR_TIMER_STOP", "BREATH"); __single = false')
check(out_cb and in_cb and out_cb[0].get("cb") == in_cb[0].get("cb") == {"x": 852, "y": 700, "w": 216, "h": 44, "W": 1920, "H": 1080},
      "j. the same cast bar box out of combat and in a fight (%s / %s)" % (out_cb and out_cb[0].get("cb"), in_cb and in_cb[0].get("cb")))

# ---- (h) leave no trace
check(L.eval('WRITES') == 0, "h. no CVar, binding or macro written (%s)" % L.eval('WRITES'))
check(L.eval('#ERRS') == 0, "h. no event handler error (%s)" % (L.eval('ERRS[1]')))

print("\n%d passed, %d failure(s)" % (PASSES[0], len(FAILS)))
sys.exit(1 if FAILS else 0)

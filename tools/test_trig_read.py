"""PadMap m233 THE TRIGGER READ, SAID (fix/trig-code-mid; test 1636: "Button lights, nothing casts", WCHOLD mk=0 on every fire),
off-device: the router's read of the two triggers' axes is said, read only, on the press log - so one device read shows where the
launcher's code is lost (no axis number, a zeroed axis, a value off its whole 255th).
(1) the tag; (2) the read block sits in PRE twice (a hold / double tap place's key-down, a kept press's release) and the press's
key-down clears it first; (3) the facecast (both routers) and the keep word carry it; (4) the block run with a stub state: the word
for an exact code, a lifted code (fix/trig-code-mid's +0.25), a dead zone (0), no axis numbers (the first eight axes), no state;
(5) read only: no SetCVar / SetBinding / SetConfig / macro write in it. Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

import lupa

HERE = os.path.dirname(os.path.abspath(__file__))
PM = os.path.join(HERE, "..", "companion", "app", "src", "main", "assets", "companion", "addons", "WowCompanionSpells", "PadMap.lua")
FAILS = []


def check(ok, what, extra=None):
    print(("PASS " if ok else "FAIL ") + what + ("" if ok or extra is None else "  [%s]" % (extra,)))
    if not ok:
        FAILS.append(what)


pm = open(PM, encoding="utf-8").read()
check('local PV = "m239"' in pm and "m233 THE TRIGGER READ, SAID" in pm, "1. PadMap m233 and its note")

pre = re.search(r'local PRE = \[=\[(.*?)\]=\]', pm, re.S).group(1)
blocks = re.findall(r'\n    do\n        local ax1, ax2 = self:GetAttribute\("wc-axl"\).*?\n        self:SetAttribute\("wc-ax", w\)\n    end\n', pre, re.S)
check(len(blocks) == 2 and blocks[0] == blocks[1], "2. the read block twice in PRE, the same", len(blocks))
i_rel = pre.index('if held and down == false then')
i_ht = pre.index("        if htxt then\n")
check(pre.index(blocks[0], i_rel) - i_rel < 40, "2. at a kept press's release (first thing)")
check(pre.index(blocks[0], i_ht) - i_ht < 40, "2. at a hold / double tap place's key-down (first thing)")
check('if down then self:SetAttribute("wc-ax", nil) end' in pre and pre.index('if down then self:SetAttribute("wc-ax", nil) end') < i_ht,
      "2. a key-down clears the last read first")

check(pm.count('ax = (down or hk == "rel") and TS(function() return b:GetAttribute("wc-ax") end) or nil }))') == 2,
      "3. both routers' facecasts carry it (key-down, kept release)")
check('ax = TS(function() return b:GetAttribute("wc-ax") end) }))' in pm, "3. the keep word carries it")

L = lupa.LuaRuntime()
run = L.execute('''
local body = ...
local f = assert(load("local self = ...\\n" .. body, "axw", "t", setmetatable({ floor = math.floor, type = type,
    GetGamePadState = function() return STATE end }, { __index = function(_, k) return rawget(_G, k) end })))
return function(attrs, state)
    STATE = state
    local self = { a = attrs }
    function self:GetAttribute(k) return self.a[k] end
    function self:SetAttribute(k, v) self.a[k] = v end
    f(self)
    return self.a["wc-ax"]
end''', blocks[0])


def word(axl, axr, hmc, axes):
    a = L.table_from({"wc-axl": axl, "wc-axr": axr, "wc-hmc": hmc}) if axl or axr else L.table_from({"wc-hmc": hmc})
    st = None if axes is None else L.table_from({"axes": L.table_from(axes)})
    r = run(a, st)
    # lupa runs Lua 5.5, which says a whole float as "6.0"; the game's 5.1 says "6"
    return None if r is None else re.sub(r"(?<=\d)\.0(?=[/,]|$)", "", r)


w = word(5, 6, 6, [0, 0, 0, 0, 6 / 255, 6 / 255])
check(w == "L5:6/R6:6/c6/h6", "4. an exact code: L5:6/R6:6/c6/h6", w)
w = word(5, 6, 6, [0, 0, 0, 0, 6.25 / 255, 6.25 / 255])
check(w == "L5:6.3/R6:6.3/c6/h6", "4. the lifted code reads whole: c6", w)
w = word(5, 6, 6, [0, 0, 0, 0, 0, 0])
check(w == "L5:0/R6:0/c-/h6", "4. a dead zone: zeros, no code", w)
w = word(5, 6, 6, [0, 0, 0, 0, 40.5 / 255, 0])
check(w == "L5:40.5/R6:0/c-/h6", "4. off its whole 255th: the value, no code", w)
w = word(None, None, 6, [0.1, -0.2, 0, 0, 0.0235, 0.0235, 1])
check(w == "L-/R-/c-/h6/a25.5,-51,0,0,6,6,255", "4. no axis numbers: the first axes said", w)
w = word(5, 6, 6, None)
check(w == "none", "4. no controller state: none", w)

for bad in ("SetCVar", "SetBinding", "SetConfig", "SetOverrideBinding", "EditMacro", "CreateMacro"):
    check(bad not in blocks[0], "5. read only: no %s" % bad)

print("\n%d failure(s)" % len(FAILS))
sys.exit(1 if FAILS else 0)

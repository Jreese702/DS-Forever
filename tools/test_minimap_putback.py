"""Map.lua mh1, THE HIDDEN MINIMAP IN FIGHTS AND ITS PUT-BACK HOOKS (a player, 2026-12-15: "I have the mini map disabled on the top
screen but it still shows the layout of the quest area on my top screen"; the user's pick: fix + log it). The REAL Safety / TapPad /
Map files under tools/wowstub.py's stubbed game, Lua 5.1 as the game's, with a stub Minimap widget that keeps what each setter last
took.

    python tools/test_minimap_putback.py

Checks: the hub's hide sets the transparent mask, the three rings and icon scale 0; while it stands and no peek is on, a mask / ring
the game puts back is made transparent again at once by the post-hooks, in a fight too, counted by setter and in / out of a fight,
with no loop (our own calls never counted, never re-entered); the 1 s tick re-says the rings (a ring reset that went past the
setters is repaired), in fights too; the cluster's alpha hide and showMinimap stay refused in a fight; shown again, nothing is put
back; a setter that throws never breaks the tick; the map document carries mmpb / mmv beside mmk / mmg. Exit code 1 on a failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import boot   # noqa: E402

PRE = r'''
SETS = {}                                  -- every setter call: { name, value, combat }
MM = { mask = "round", q = 533893, t = 1117898, a = 533890, icons = 1 }
local function rec(name, field)
    return function(self, v)
        if MM.throw == name then error("setter threw") end
        SETS[#SETS + 1] = { name = name, v = v, c = COMBAT }
        MM[field] = v
    end
end
Minimap = setmetatable({ a = {}, refs = {}, hooks = {}, scripts = {}, wraps = {}, clicks = {}, _name = "Minimap" }, Frame)
Minimap.SetMaskTexture = rec("SetMaskTexture", "mask")
Minimap.SetQuestBlobRingTexture = rec("SetQuestBlobRingTexture", "q")
Minimap.SetTaskBlobRingTexture = rec("SetTaskBlobRingTexture", "t")
Minimap.SetArchBlobRingTexture = rec("SetArchBlobRingTexture", "a")
Minimap.SetIconScale = rec("SetIconScale", "icons")
CLUSTER_ALPHA = 1
MinimapCluster = setmetatable({ a = {}, refs = {}, hooks = {}, scripts = {}, wraps = {}, clicks = {}, _name = "MinimapCluster" }, Frame)
function MinimapCluster:SetAlpha(v) CLUSTER_ALPHA = v end
C_Map = { GetBestMapForUnit = function() return 1429 end, GetPlayerMapPosition = function() return nil end,
          GetMapInfo = function() return { name = "Elwynn Forest", mapType = 3 } end }
'''

fails = []


def chk(name, ok, got=''):
    print(("ok   " if ok else "FAIL ") + name + ("" if ok else "  got: %s" % (got,)))
    if not ok:
        fails.append(name)


def fresh():
    L = boot(["safety", "tappad", "maproom"], pre=PRE)
    L.execute('fire("ADDON_LOADED", "WowCompanion"); fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')
    return L


def collect(L):
    """the map document (the other files' helpers collectMap calls, stubbed: Coords is not loaded here)"""
    L.execute('local W = WowCompanion; W.zoneRect = W.zoneRect or function() end')
    return L.eval('WowCompanion.collectMap()')


def mm(L, k):
    return L.eval('MM["%s"]' % k)


def pb(L, k, fight):
    return int(L.eval('WowCompanion.mmHide.pb["%s"][%d]' % (k, 2 if fight else 1)))


def nsets(L):
    return int(L.eval('#SETS'))


def all_off(L):
    return all(mm(L, k) == 533894 for k in ("mask", "q", "t", "a"))


def run():
    L = fresh()
    chk("the hooks are on the widget's four setters", L.eval('WowCompanion.mmHide.hooked') is True)
    ok = L.eval('(WowCompanion.hideMinimap())')
    chk("A: the hide takes out of a fight", ok is True)
    chk("A: the mask and the three rings transparent, icons 0", all_off(L) and mm(L, "icons") == 0,
        [mm(L, k) for k in ("mask", "q", "t", "a", "icons")])
    chk("A: the cluster's alpha 0", L.eval('CLUSTER_ALPHA') == 0)
    chk("A: our own calls are no put-backs", all(pb(L, k, f) == 0 for k in "kqta" for f in (False, True)))

    # B: the game puts its round mask back in a fight: transparent again at once, counted in-fight, no loop
    L.execute('COMBAT = true')
    n0 = nsets(L)
    L.execute('Minimap:SetMaskTexture("ui-hud-minimap-frame-generic-mask")')
    chk("B: in a fight the game's mask is put back at once", mm(L, "mask") == 533894, mm(L, "mask"))
    chk("B: ... one put-back (the game's call + ours, no loop)", nsets(L) - n0 == 2, nsets(L) - n0)
    chk("B: ... counted as the mask, in a fight", pb(L, "k", True) == 1 and pb(L, "k", False) == 0)

    # C: each ring put back in a fight, counted by setter
    for name, key in (("SetQuestBlobRingTexture", "q"), ("SetTaskBlobRingTexture", "t"), ("SetArchBlobRingTexture", "a")):
        L.execute('Minimap:%s(%d)' % (name, 533893))
        chk("C: %s in a fight is put back" % name, mm(L, key) == 533894, mm(L, key))
        chk("C: ... counted as %s in a fight" % key, pb(L, key, True) == 1 and pb(L, key, False) == 0)
    L.execute('Minimap:SetMaskTexture(533894)')
    chk("C: a transparent picture set by someone else is no put-back", pb(L, "k", True) == 1)

    # D: the 1 s tick says the rings again (a reset past the setters), in a fight too
    L.execute('MM.q = 533893; MM.mask = "round"; NOW = NOW + 1.5; WowCompanion.mmp.tick()')
    chk("D: the tick in a fight puts the ring and the mask back", mm(L, "q") == 533894 and mm(L, "mask") == 533894,
        (mm(L, "q"), mm(L, "mask")))
    chk("D: ... no put-back counted for our own tick", pb(L, "q", True) == 1 and pb(L, "k", True) == 1)
    L.execute('MM.t = 1117898; NOW = NOW + 0.3; WowCompanion.mmp.tick()')
    chk("D: the tick keeps its 1 s throttle", mm(L, "t") == 1117898)
    L.execute('NOW = NOW + 1.0; WowCompanion.mmp.tick()')
    chk("D: ... and says it after the second", mm(L, "t") == 533894)

    # E: the alpha hide / show stay refused in a fight
    ok = L.eval('(WowCompanion.showMinimap())')
    chk("E: showMinimap refused in a fight", ok is False and L.eval('CLUSTER_ALPHA') == 0 and all_off(L))
    chk("E: nothing blocked, no error", int(L.eval('#VIOL')) == 0 and int(L.eval('#ERRS')) == 0, (L.eval('VIOL[1]'), L.eval('ERRS[1]')))

    # F: out of a fight, put-backs count as out of a fight
    L.execute('COMBAT = false; Minimap:SetQuestBlobRingTexture(533893)')
    chk("F: out of a fight the ring is put back", mm(L, "q") == 533894)
    chk("F: ... counted out of a fight", pb(L, "q", False) == 1 and pb(L, "q", True) == 1)

    # G: the map document carries the counts
    d = collect(L)
    chk("G: the map document says mmk / mmg / mmv", d and d['mmk'] == 1 and d['mmg'] == 3 and d['mmv'] == "mh1",
        d and (d['mmk'], d['mmg'], d['mmv']))
    pbd = d and d['mmpb']
    chk("G: ... and mmpb (k / kc / q / qc ...)", pbd is not None and pbd['kc'] == 1 and pbd['q'] == 1 and pbd['qc'] == 1
        and pbd['tc'] == 1 and pbd['ac'] == 1 and pbd['k'] == 0, pbd and dict(pbd))

    # H: shown again: the game's own pictures stay, nothing put back
    ok = L.eval('(WowCompanion.showMinimap())')
    chk("H: shown again", ok is True and L.eval('CLUSTER_ALPHA') == 1 and mm(L, "mask") == "ui-hud-minimap-frame-generic-mask"
        and mm(L, "q") == 533893, (mm(L, "mask"), mm(L, "q")))
    L.execute('Minimap:SetMaskTexture("round2"); COMBAT = true; Minimap:SetArchBlobRingTexture(1); NOW = NOW + 2; WowCompanion.mmp.tick()')
    chk("H: ... a setter while shown is left alone (and the tick says nothing)", mm(L, "mask") == "round2" and mm(L, "a") == 1)
    chk("H: ... no new put-back counted", pb(L, "k", False) == 0 and pb(L, "a", True) == 1)
    d = collect(L)
    chk("H: ... the map document drops mmpb while shown", d and d['mmpb'] is None and d['mmk'] is None)
    L.execute('COMBAT = false')

    # I: a setter that throws never breaks the tick, the hook or the busy flag
    L = fresh()
    L.execute('WowCompanion.hideMinimap(); MM.throw = "SetQuestBlobRingTexture"; MM.mask = "x"; NOW = NOW + 2')
    ok = L.eval('(pcall(WowCompanion.mmp.tick))')
    chk("I: a throwing ring setter: the tick still runs", ok is True and mm(L, "mask") == 533894)
    chk("I: ... the busy flag is down again", L.eval('WowCompanion.mmHide.busy') is False)
    L.execute('MM.throw = nil; Minimap:SetQuestBlobRingTexture(533893)')
    chk("I: ... and the hook still puts a ring back after it", mm(L, "q") == 533894)
    chk("I: no error reached the frame", int(L.eval('#ERRS')) == 0, L.eval('ERRS[1]'))

    # J: before any hide: a setter is the game's own, nothing put back
    L = fresh()
    L.execute('Minimap:SetMaskTexture("round"); Minimap:SetQuestBlobRingTexture(533893)')
    chk("J: not hidden: nothing put back", mm(L, "mask") == "round" and mm(L, "q") == 533893 and pb(L, "k", False) == 0)


run()
print("%d failure(s)" % len(fails))
sys.exit(1 if fails else 0)

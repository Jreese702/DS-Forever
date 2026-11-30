"""ISSUE 636 (a Druid, 1.0.43: "Per-form In-combat icons are wrong on the Home bar"), the app's source of truth, off-device: the REAL
add-on files under tools/test_form_fight.py's world (tools/wowstub.py, a Druid with Bear Form = form 1 and Cat Form = form 2), set up
as the report's steps say, then

  - the padmap documents the app reads (in Bear Form in a fight; the caster in a fight; Bear Form out of combat), and
  - what EACH press casts there (the router's own key-down: its kind and macrotext), by set and position,

written to dsforever/src/test/resources/form-fixtures/issue636_druid.json for HomeFightFace's tests (HomeFightFaceFormLayersTest):
every Home picture must be the spell the press casts.

    python -B tools/dump_form_fight_fixture.py [--check]

--check: compare with the file in the tree instead of writing it (exit 1 when it differs). Needs lupa."""
import json
import os
import re
import sys

from lupa import lua51 as lupa

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from wowstub import GAME, SRC, F  # noqa: E402
PARTY = open(os.path.join(ROOT, "tools", "test_party.py"), encoding="utf-8").read()
WORLD_HELPERS = re.search(r"\nWORLD_HELPERS = r'''(.*?)'''", PARTY, re.S).group(1)
FORMT = open(os.path.join(ROOT, "tools", "test_form_fight.py"), encoding="utf-8").read()
EXTRA = re.search(r"\nEXTRA = r'''(.*?)'''", FORMT, re.S).group(1)
AFTER = re.search(r"\nAFTER = r'''(.*?)'''", FORMT, re.S).group(1)
OUT = os.path.join(ROOT, "dsforever", "src", "test", "resources", "form-fixtures", "issue636_druid.json")

# two more of the Druid's spells (book slots 7 / 8) for the report's ZR + X and ZR + Up
MORE = r'''
SPELLNAME[779] = "Swipe"; SPELLNAME[99] = "Demoralizing Roar"
BOOK[7] = 779; BOOK[8] = 99
-- the spell's icon by name (the stub has none: every picture would be 0), 130000 + its id as GetSpellTexture says
C_Spell.GetSpellInfo = function(n)
    for id, nm in pairs(SPELLNAME) do if nm == n or id == n then return { spellID = id, name = nm, iconID = 130000 + id } end end
end
'''
# the key-down's spell when the press is a face's own fight spell (kind "fight": the secure button's `spell` attribute)
KEYX = r'''
function keyx(k, lt, rt)
    trig(lt, rt)
    press(k, true)
    local a = BIND[k]
    local name = a and a:match("^CLICK ([%w_]+):")
    local b = name and rawget(_G, name)
    local kind, mt, sp = b and b.a["wc-kind"], b and b.a["macrotext"], b and b.a["spell"]
    press(k, false)
    trig(false, false)
    return a, kind, mt, sp
end
'''
BEAR, CAT = 5487, 768
IDS = {"Wrath": 5176, "Shred": 5221, "Claw": 1082, "Maul": 6807, "Mangle": 33917, "Moonfire": 8921, "Swipe": 779,
       "Demoralizing Roar": 99}
# the game's keys by position (1-4 the D-pad Left / Up / Right / Down as PadMap numbers them, 5 X, 6 Y, 7 B, 8 A)
KEYS = {1: "PADDLEFT", 2: "PADDUP", 3: "PADDRIGHT", 4: "PADDDOWN", 5: "PAD3", 6: "PAD4", 8: "PAD1"}
TRIG = {1: (False, False), 2: (True, False), 3: (False, True), 4: (True, True)}


def boot():
    L = lupa.LuaRuntime(unpack_returned_tuples=True)
    L.execute(GAME)
    L.execute(EXTRA)
    L.execute(MORE)
    load = L.eval('function(src, name) local f, e = loadstring(src, name); if not f then error(e) end; return f end')
    for k in ("safety", "tappad", "book", "padmap", "padtabctl"):
        load(SRC[k], '@' + os.path.basename(F[k]))(os.path.basename(F[k]))
    L.execute(WORLD_HELPERS)
    L.execute('fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); runTimers(NOW + 10)')
    L.execute(AFTER)
    L.execute(KEYX)
    L.execute('driveAll(); WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
    return L


def last(L, typ):
    for i in range(int(L.eval('#SENT')), 0, -1):
        try:
            d = json.loads(L.eval('SENT[%d]' % i))
        except Exception:
            continue
        if isinstance(d, dict) and d.get('type') == typ:
            return d
    return None


def padmap(L):
    L.execute('WowCompanion.padMap.emit(true); runTimers(NOW + 1)')
    return last(L, 'padmap')


def casts(L):
    """set:pos -> the spell id the press casts (its /cast line), or 0: the press is not one of ours (the game's own button)"""
    out = {}
    for st, (lt, rt) in TRIG.items():
        for pos, k in KEYS.items():
            a, kind, mt, sp = tuple(L.eval('keyx')(k, lt, rt))
            spell = 0
            if kind == "fight":
                spell = int(sp) if isinstance(sp, (int, float)) else IDS.get(str(sp), -1)
            elif kind == "slotfight" and mt:
                m = re.search(r"/cast (?:\[[^\]]*\]\s*)?([^\n;]+)\s*$", mt)
                spell = IDS.get(m.group(1).strip(), -1) if m else -1
            out["%d:%d" % (st, pos)] = spell
    return out


def main():
    W = boot()
    pm = 'WowCompanion.padMap'
    errs = list(W.eval('ERRS').values())
    assert errs == [] and W.eval('#SNIPERR') == 0, errs[:2]
    ok = []
    # the caster: Y fights with Wrath (book 1), the bare D-pad Up with Moonfire (6), ZR + X with Wrath (1), ZR + A with Moonfire (6)
    ok.append(W.eval(pm + '.putCombatFace(6, 1)'))
    ok.append(W.eval(pm + '.putCombat(1, 1, 2, 6)'))
    ok.append(W.eval(pm + '.putCombat(1, 3, 5, 1)'))
    ok.append(W.eval(pm + '.putCombat(1, 3, 8, 6)'))
    # Bear Form's own (the report: "Bare set: set X to Maul and Up to another spell. Hold ZR: set X to Swipe and Up to another spell")
    ok.append(W.eval(pm + '.putCombatForm(%d, 5, 4)' % BEAR))          # bare X: Maul
    ok.append(W.eval(pm + '.putCombatForm(%d, 2, 5)' % BEAR))          # bare Up: Mangle
    ok.append(W.eval(pm + '.putCombatForm(%d, 5, 7, 3)' % BEAR))       # ZR + X: Swipe
    ok.append(W.eval(pm + '.putCombatForm(%d, 2, 8, 3)' % BEAR))       # ZR + Up: Demoralizing Roar
    assert all(x is True for x in ok), ok
    W.execute('fire("PLAYER_REGEN_ENABLED"); runTimers(NOW + 2)')
    W.execute('shift(1)')
    rest = padmap(W)
    W.execute('UNITS.target = { alive = true, foe = true, name = "Boar" }')
    W.execute('fightOn(); runTimers(NOW + 1)')
    bear = padmap(W)
    bear_casts = casts(W)
    W.execute('shift(0); runTimers(NOW + 1)')
    caster = padmap(W)
    caster_casts = casts(W)
    W.execute('fightOff(); shift(0)')
    assert list(W.eval('ERRS').values()) == [] and W.eval('#SNIPERR') == 0 and W.eval('#VIOL') == 0
    doc = {
        "why": "issue 636: the real add-on (PadMap " + bear.get("v", "?") + ") under tools/test_form_fight.py's world; "
               "written by tools/dump_form_fight_fixture.py. casts: set:pos -> the spell id the press casts (0 = the game's own button)",
        "ids": IDS,
        "bearFight": {"padmap": bear, "casts": bear_casts},
        "casterFight": {"padmap": caster, "casts": caster_casts},
        "bearRest": {"padmap": rest},
    }
    text = json.dumps(doc, indent=1, sort_keys=True) + "\n"
    if "--check" in sys.argv:
        same = os.path.exists(OUT) and open(OUT, encoding="utf-8").read() == text
        print("fixture " + ("matches" if same else "DIFFERS") + ": " + OUT)
        sys.exit(0 if same else 1)
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8", newline="\n") as f:
        f.write(text)
    print("wrote " + OUT)
    print("bear casts: " + json.dumps(bear_casts, sort_keys=True))
    print("caster casts: " + json.dumps(caster_casts, sort_keys=True))


main()

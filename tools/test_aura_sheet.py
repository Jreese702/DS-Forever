"""THE AURA SHEET's add-on fields (WowCompanionCharacter/Auras.lua a10; the user 2026-12-03: "its really hard to see what im doing in it
and get a good basis of what I am looking at" - their pick: the buffs grouped as yours / from others / weapon enchants / food & flasks),
off-device:

    python tools/test_aura_sheet.py

Runs Auras.lua alone on test_aura_container.py's stub (STUB2), with buffs that carry the game's own isFromPlayerOrPlayerPet and the
game's spell names (C_Spell.GetSpellName) for Well Fed / Food / Drink. Checks: `me` = the game's answer (true / false), absent when the
game does not say or hides it; `k` = "food" for the game's Well Fed / Food / Drink names (a longer Well Fed name too), "flask" for a
flask's or a phial's name (FLASK_WORDS), nothing else for any other buff; no `me` / `k` on a debuff; the tooltip keeps more than the old
8 lines (TIP_LINES); in a fight still nothing is read (a8).

Needs lupa. Exit code 1 on any failure."""
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import test_aura_container as tac  # noqa: E402
import test_compass as tc  # noqa: E402

DATA = r'''
local SEC = WowCompanion.SECRET
local B = {
  { auraInstanceID = 11, name = "Power Word: Fortitude", icon = 1, duration = 3600, expirationTime = 4000, isFromPlayerOrPlayerPet = false },
  { auraInstanceID = 12, name = "Lightning Shield", icon = 2, duration = 600, expirationTime = 1500, isFromPlayerOrPlayerPet = true },
  { auraInstanceID = 13, name = "Well Fed", icon = 3, duration = 3600, expirationTime = 4000, isFromPlayerOrPlayerPet = true },
  { auraInstanceID = 14, name = "Hearty Well Fed", icon = 4, duration = 3600, expirationTime = 4000, isFromPlayerOrPlayerPet = true },
  { auraInstanceID = 15, name = "Flask of Tempered Swiftness", icon = 5, duration = 3600, expirationTime = 4000, isFromPlayerOrPlayerPet = true },
  { auraInstanceID = 16, name = "Phial of Elemental Chaos", icon = 6, duration = 3600, expirationTime = 4000 },
  { auraInstanceID = 17, name = "Drink", icon = 7, duration = 20, expirationTime = 1015, isFromPlayerOrPlayerPet = true },
  { auraInstanceID = 18, name = "Unflasked Courage", icon = 8, duration = 0, expirationTime = 0, isFromPlayerOrPlayerPet = SEC },
}
local D = { { auraInstanceID = 21, name = "Rend", icon = 9, duration = 15, expirationTime = 1010, dispelName = "Magic", isFromPlayerOrPlayerPet = false } }
local function L(f) return f == "HELPFUL" and B or D end
C_UnitAuras = {
    GetAuraDataByIndex = function(u, i, f) READS.aura = READS.aura + 1; return L(f)[i] end,
    GetUnitAuraInstanceIDs = function(u, f) READS.aura = READS.aura + 1; local o = {}; for _, a in ipairs(L(f)) do o[#o + 1] = a.auraInstanceID end; return o end,
    GetAuraDataByAuraInstanceID = function(u, id) READS.aura = READS.aura + 1; for _, a in ipairs(B) do if a.auraInstanceID == id then return a end end; for _, a in ipairs(D) do if a.auraInstanceID == id then return a end end end,
}
local LONG = { { leftText = "name" } }
for i = 1, 14 do LONG[#LONG + 1] = { leftText = "Line " .. i .. " of a long tooltip." } end
C_TooltipInfo = { GetUnitBuffByAuraInstanceID = function() READS.tip = READS.tip + 1; return { lines = LONG } end,
                  GetUnitDebuffByAuraInstanceID = function() READS.tip = READS.tip + 1; return { lines = {} } end }
SPELLS = { [19705] = "Well Fed", [433] = "Food", [430] = "Drink" }
C_Spell = { GetSpellName = function(id) return SPELLS[id] end }
'''


def main():
    fails = []

    def chk(name, ok, got=''):
        print(("PASS " if ok else "FAIL ") + name + ((" -> " + str(got)) if got != '' and not ok else ''))
        if not ok:
            fails.append(name)

    L = tc.lupa.LuaRuntime()
    L.execute(tac.STUB2)
    # SECRET values: the stub's isPlain says every value is plain; the sheet's test marks the sentinel itself as not plain
    L.execute('WowCompanion.isPlain = function(v) return v ~= WowCompanion.SECRET end')
    L.execute(DATA)
    G = L.globals()
    src = open(os.path.join(tac.ADDONS, "WowCompanionCharacter", "Auras.lua"), encoding="utf-8").read()
    L.execute(src)
    W = G.WowCompanion.auras
    chk("Auras.lua a10", W.version == "a10", W.version)
    W.emit(True)
    d = G.LASTDOC
    b = {a.id: a for a in tac.lst(d.b)}
    chk("eight buffs sent", len(b) == 8, len(b))
    chk("me: the game's answer - another's buff false, yours true", b[11].me is False and b[12].me is True, (b[11].me, b[12].me))
    chk("me: absent when the game does not say (no field) or hides it (secret)", b[16].me is None and b[18].me is None, (b[16].me, b[18].me))
    kinds = {i: b[i].k for i in b}
    chk("k: food for the game's Well Fed, a longer Well Fed and Drink", kinds[13] == "food" and kinds[14] == "food" and kinds[17] == "food", kinds)
    chk("k: flask for a flask's and a phial's name", kinds[15] == "flask" and kinds[16] == "flask", kinds)
    chk("k: nothing for any other buff (a word inside another word is not a flask)", kinds[11] is None and kinds[12] is None and kinds[18] is None, kinds)
    dd = tac.lst(d.d)
    chk("a debuff carries no me / k", len(dd) == 1 and dd[0].me is None and dd[0].k is None, [(a.me, a.k) for a in dd])
    tip = tac.lst(b[12].tip)
    chk("the tooltip keeps every line of a long one (14, was cut at 7)", len(tip) == 14, len(tip))
    r0 = G.NREADS()
    G.FIGHT = "event"
    G.EV("PLAYER_REGEN_DISABLED")
    df = tac.auras(G)[-1]
    chk("in a fight: hidden, nothing read (a8 unchanged)", df.hide is True and len(tac.lst(df.b)) == 0 and G.NREADS() == r0, dict(G.READS))
    print("failed: %d" % len(fails))
    sys.exit(1 if fails else 0)


if __name__ == "__main__":
    main()

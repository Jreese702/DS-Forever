"""feat/professions-pass END TO END: MAKE SPACE BEFORE A CRAFT (Professions p29, Interact i182 / capture v23, Bags bags-de3). The user,
2026-12-07: "when inventory is full it breaks the menu a bit, we need to make a smare inventory management for if I go to craft and there
isnt enough space ton then prompt the make inventory space screen and then go on to craft after the space it made" and "speaking of the
invendory space screen, I want to make an optional button at the top of it to swap to disenchant if its available on the charactor to
disenchant for space". The REAL Professions.lua, Interact.lua and Bags.lua (+ the world's other files) under tools/wowstub.py's STRICT game:

  - the Professions room holds (its page), Leatherworking open, a recipe selected, the bags FULL: Create (make:1) casts NOTHING; the ack
    says "bags full" with space = true; Make Space holds over the room (holder npc, under professions, doc.craft with the bags and the recipe);
  - the Disenchant button: only when Disenchant is known (doc.craft.de, its iact cell); Up from the grid's top row reaches it; A on it ends
    Make Space with "de" - the room holds again (rel by "resume") and its ack op "space" says res "de";
  - ctl space (back from the Disenchant grid) with the bags still full: Make Space again;
  - A held 1 s on a tile: the delete (Bags' bagsDestroy), then Make Space ends with "room": the room holds again, ack space ok res "room" -
    and STILL NO CraftRecipe (one hardware press per protected cast: the player's next A crafts); then Create crafts once;
  - B on Make Space: back to the room (res "back"), nothing crafted, and that B never reaches the room as its own B;
  - the bags full and the Disenchant spell unknown: no button (no de, no cell);
  - the game's own refusal for room ("Inventory is full.") ends `busy` at once (the old breakage: PROF_LUA=<old file> shows it);
  - no lockdown breach, no spied call, no handle / snippet / Lua error.

    python -B tools/test_prof_space_world.py
"""
import os
import sys

from wowstub import ADDONS, ADDON_OF, F, SRC, WORLD_FILES, boot_world, docs

fails = passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' and not ok else ''))
    if ok:
        passes += 1
    else:
        fails += 1


for _k, (_d, _f) in {"bags": ("WowCompanion", "Bags.lua"), "spellsroom": ("WowCompanionSpells", "Spells.lua"),
                     "prof": ("WowCompanionProfessions", "Professions.lua")}.items():
    F[_k] = os.path.join(ADDONS, _d, _f)
    if _k == "prof" and os.environ.get("PROF_LUA"):     # the breakage: PROF_LUA=<HEAD's Professions.lua> runs the test against it
        F[_k] = os.environ["PROF_LUA"]
    SRC[_k] = open(F[_k], encoding="utf-8").read()
    ADDON_OF[_k] = _d
FILES = tuple(list(WORLD_FILES[:2]) + ["bags"] + list(WORLD_FILES[2:7]) + ["spellsroom"] + list(WORLD_FILES[7:]) + ["prof"])
LOGIN = ('for _, a in ipairs({ "WowCompanion", "WowCompanionQuests", "WowCompanionHub", "WowCompanionInteract", "WowCompanionSpells", '
         '"WowCompanionProfessions" }) do fire("ADDON_LOADED", a) end; fire("PLAYER_LOGIN"); fire("PLAYER_ENTERING_WORLD", true, false); '
         'runTimers(NOW + 10)')

PRE = r'''
mkwin("LootFrame", false); mkwin("StaticPopup1", false); mkwin("ProfessionsFrame", true)
CreateFrame("Frame", "GamepadPersistentInputLegend", UIParent); CreateFrame("Frame", "GameTooltip", UIParent)
ERR_INV_FULL = "Inventory is full."
local function fallback(t) return setmetatable(t, { __index = function() return STUB end }) end
-- Disenchant known or not (the test sets it); Leatherworking open
DEKNOWN = true
C_SpellBook = fallback({ ContainsAnyDisenchantSpell = function() return DEKNOWN end })
function IsPlayerSpell() return DEKNOWN end
function IsSpellKnown() return DEKNOWN end
function GetProfessions() return 1, nil end
function GetProfessionInfo(i) if i == 1 then return "Leatherworking", 1, 60, 75, 1, 0, 165 end end
function UnitCastingInfo() return nil end
function UnitChannelInfo() return nil end
function SpellIsTargeting() return false end
-- THE BACKPACK, FULL: 16 grey / white junk items; a slot deleted is empty (BAGS[0][s] = nil)
BAGS = { [0] = {} }
for s = 1, 16 do BAGS[0][s] = { itemID = 7200 + s, stackCount = 1, quality = (s % 2), iconFileID = 1 } end
local function free(b) local n = 0; for s = 1, 16 do if b == 0 and not BAGS[0][s] then n = n + 1 end end; return n end
C_Container = fallback({
    GetContainerNumSlots = function(b) if b == 0 then return 16 end return 0 end,
    GetContainerNumFreeSlots = function(b) if b == 0 then return free(0), 0 end return 0, 0 end,
    GetContainerItemID = function(b, s) local it = b == 0 and BAGS[0][s]; return it and it.itemID or nil end,
    GetContainerItemInfo = function(b, s) local it = b == 0 and BAGS[0][s]; if it then return { itemID = it.itemID, stackCount = it.stackCount, quality = it.quality, iconFileID = 1 } end end,
    GetContainerItemLink = function() return nil end, PickupContainerItem = function() end,
    GetBagName = function(b) if b == 0 then return "Backpack" end end,
})
C_Item = fallback({
    GetItemNameByID = function(id) return "Item " .. id end, GetItemIconByID = function() return 136000 end,
    GetItemQualityByID = function() return 1 end, GetItemMaxStackSizeByID = function(id) if id == 2300 then return 1 end return 20 end,
    GetItemFamily = function() return 0 end, GetItemInfo = function(id) return "Item " .. id end,
    GetItemInfoInstant = function(id) return id end, RequestLoadItemDataByID = function() end,
})
-- THE PROFESSION: Leatherworking, one recipe (Light Armor Kit, item 2300), five can be made; CraftRecipe recorded
CRAFTS = {}
C_TradeSkillUI = fallback({
    GetAllRecipeIDs = function() return { 2152 } end,
    GetRecipeInfo = function(id) if id == 2152 then return { learned = true, name = "Light Armor Kit", categoryID = 1, icon = 2, relativeDifficulty = 1,
        numSkillUps = 1, maxTrivialLevel = 70, itemLevel = 5, canCreateMultiple = true, disabled = false } end end,
    IsRecipeInSkillLine = function() return true end,
    GetCraftableCount = function() return 5 end,
    IsRecipeTracked = function() return false end,
    GetRecipeRequirements = function() return {} end,
    GetRecipeCooldown = function() return 0 end,
    GetRecipeDescription = function() return "" end,
    GetRecipeSchematic = function() return { outputItemID = 2300, quantityMin = 1, quantityMax = 1, reagentSlotSchematics = {} } end,
    IsTradeSkillReady = function() return true end,
    IsTradeSkillLinked = function() return false end, IsTradeSkillGuild = function() return false end, IsNPCCrafting = function() return false end,
    GetBaseProfessionInfo = function() return { professionID = 165, professionName = "Leatherworking", skillLevel = 60, maxSkillLevel = 75 } end,
    GetChildProfessionInfo = function() return { professionID = 0 } end,
    CanTradeSkillShowCraftingUI = function() return true end,
    GetRemainingRecasts = function() return 0 end,
    CraftRecipe = function(rid, n) CRAFTS[#CRAFTS + 1] = { rid, n } end,
})
function Frame:SetPropagateKeyboardInput(on) self._prop = on and true or false end
function hwPad(key, down)
    local g = rawget(_G, "WowCompanionInteractGrab")
    local fn = g and g._shown ~= false and g.scripts[down and "OnGamePadButtonDown" or "OnGamePadButtonUp"]
    if not fn then return hwEdge(key, down) end
    g._prop = true
    fn(g, key)
    if g._prop then return hwEdge(key, down) end
    return "frame"
end
'''


def world(de=True):
    L, errs = boot_world(files=FILES, pre=PRE + ('' if de else 'DEKNOWN = false\n'), login=LOGIN)
    L.execute('LOADERRS = {}')
    for e in errs:
        L.eval('function(s) LOADERRS[#LOADERRS + 1] = s end')(e)
    L.execute('__IN.ACT.trust(); advance(1); __IN.N.setMode(true); advance(1)')
    # the delete Make Space runs (Bags' WC.bagsDestroy has its own tests): the slot empties as the game's would
    L.execute('DELS = {}; WowCompanion.bagsDestroy = function(bag, sl, id) DELS[#DELS + 1] = { bag, sl, id }; '
              'if BAGS[bag] and BAGS[bag][sl] and BAGS[bag][sl].itemID == id then BAGS[bag][sl] = nil; return true end; return false, "gone" end')
    L.execute('fire("TRADE_SKILL_SHOW"); advance(1)')
    rtap(L, "prof", slot(L, "profctl", "page"))      # the room holds for its page (the app's entry)
    return L


def slot(L, ns, key):
    return L.eval('WowCompanion.pad.slotFor')(ns, key)


def rtap(L, row, col):
    L.eval('hwTap')(row, col)
    L.execute('advance(0.4)')


def pad(L, key, hold=0.0):
    L.eval('hwPad')(key, True)
    if hold:
        L.execute('advance(%f)' % hold)
    L.eval('hwPad')(key, False)
    L.execute('advance(0.4)')


def last(L, typ):
    d = docs(L, 0, typ)
    return d[-1] if d else {}


def ack(L, op):
    for d in reversed(docs(L, 0, 'profack')):
        if d.get('op') == op:
            return d
    return {}


def nacks(L, op):
    return len([d for d in docs(L, 0, 'profack') if d.get('op') == op])


def holder(L):
    return L.eval('WowCompanion.capture.state().holder')


def under(L):
    return L.eval('WowCompanion.capture.state().under')


def lst(L, expr):
    t = L.eval(expr)
    return [] if t is None else list(t.values())


def clean(L):
    return {k: v for k, v in (("VIOL", lst(L, 'VIOL')), ("SPY", lst(L, 'SPY')), ("HANDLEERR", lst(L, 'HANDLEERR')),
                              ("SNIPERR", lst(L, 'SNIPERR')), ("ERRS", lst(L, 'ERRS')), ("LOADERRS", lst(L, 'LOADERRS'))) if v}


def select_recipe(L):
    rec = last(L, 'profrec').get('p') or {}
    r = [x for x in rec.get('r', []) if x.get('id') == 2152]
    if not r or r[0].get('slot') is None:
        return False
    rtap(L, "profsel", r[0]['slot'])
    return ack(L, 'select').get('ok') is True


def crafts(L):
    return int(L.eval('#CRAFTS'))


def craft_doc(L):
    return (last(L, 'interact').get('craft')) or {}


# ---------------------------------------------------------------- 1. full bags: Create opens Make Space, never the craft
W = world()
check(holder(W) == 'professions', "the Professions room holds the controller (its page)", holder(W))
check(select_recipe(W), "Light Armor Kit selected through the select row")
rtap(W, "prof", slot(W, "profctl", "make:1"))
a = ack(W, 'make')
check(crafts(W) == 0, "bags full: Create cast NOTHING (no CraftRecipe)", crafts(W))
check(a.get('ok') is False and a.get('why') == 'bags full' and a.get('space') is True and a.get('need') == 1,
      "the ack: refused 'bags full', space = true, need 1", a)
cd = craft_doc(W)
check(holder(W) == 'npc' and under(W) == 'professions', "Make Space holds OVER the room (holder npc, under professions)", (holder(W), under(W)))
check(cd.get('space') is not None and len(cd['space'].get('bags', [])) == 1 and len(cd['space']['bags'][0].get('items', [])) == 16,
      "doc.craft: Make Space's bags (the backpack's 16 items)", cd.get('space'))
check(cd.get('title') == 'Light Armor Kit' and cd.get('name') == 'Item 2300' and cd.get('prof') == 'Leatherworking',
      "doc.craft names the recipe, what it makes and the profession", {k: cd.get(k) for k in ('title', 'name', 'prof')})
check(cd.get('de') is True and isinstance((cd['space'].get('act') or {}).get('de'), int),
      "Disenchant known: the button (de) with its iact cell", cd.get('de'))
check(last(W, 'interact').get('under') == 'professions', "the interact document says under = professions", last(W, 'interact').get('under'))

# ---------------------------------------------------------------- 2. the Disenchant button: Up from the top row, A
nav = (last(W, 'interact').get('nav') or {})
check(str(nav.get('cur', '')).startswith('bag 0 1 '), "the cursor starts on the first tile", nav.get('cur'))
pad(W, "PADDUP")
check((last(W, 'interact').get('nav') or {}).get('cur') == 'lootde', "Up from the top row: the Disenchant button",
      (last(W, 'interact').get('nav') or {}).get('cur'))
pad(W, "PADDDOWN")
check(str((last(W, 'interact').get('nav') or {}).get('cur', '')).startswith('bag 0 '), "Down from it: back onto the grid",
      (last(W, 'interact').get('nav') or {}).get('cur'))
pad(W, "PADDUP")
n0 = nacks(W, 'space')
pad(W, "PAD1")
a = ack(W, 'space')
check(nacks(W, 'space') == n0 + 1 and a.get('ok') is False and a.get('res') == 'de',
      "A on Disenchant: Make Space ends, the room's ack space res 'de'", a)
check(holder(W) == 'professions' and under(W) is None and not craft_doc(W), "the room holds again, no Make Space",
      (holder(W), under(W), craft_doc(W)))
check((last(W, 'interact').get('rel') or {}).get('by') == 'resume', "released by 'resume' (never 'B': the app stays)", last(W, 'interact').get('rel'))
check(crafts(W) == 0, "still nothing crafted", crafts(W))

# ---------------------------------------------------------------- 3. back from the Disenchant grid, still full: ctl space = Make Space again
rtap(W, "prof", slot(W, "profctl", "space"))
check(holder(W) == 'npc' and under(W) == 'professions' and craft_doc(W).get('space') is not None,
      "ctl space with the bags still full: Make Space again", (holder(W), under(W)))
check(ack(W, 'space').get('why') == 'bags full' and ack(W, 'space').get('space') is True, "its ack: bags full, space up", ack(W, 'space'))

# ---------------------------------------------------------------- 4. A held 1 s on a tile: the delete, then back to the recipe - NOT the craft
pad(W, "PAD1", hold=1.1)
check(lst(W, 'DELS') and W.eval('DELS[1][1]') == 0 and W.eval('DELS[1][2]') == 1, "A held 1 s on the first tile: the delete",
      W.eval('#DELS'))
W.execute('advance(1)')
a = ack(W, 'space')
check(a.get('ok') is True and a.get('res') == 'room', "the slot made: the room's ack space ok, res 'room'", a)
check(holder(W) == 'professions' and under(W) is None, "the room holds again (its recipe, Create ready)", (holder(W), under(W)))
check(crafts(W) == 0, "THE SPACE MADE CASTS NOTHING (one hardware press per protected cast: the player's A crafts)", crafts(W))
rtap(W, "prof", slot(W, "profctl", "make:1"))
check(crafts(W) == 1 and W.eval('CRAFTS[1][1]') == 2152 and ack(W, 'make').get('ok') is True,
      "the player's next Create: CraftRecipe once", crafts(W))
check(clean(W) == {}, "no lockdown breach, no spied call, no handle / snippet / Lua error", clean(W))

# ---------------------------------------------------------------- 5. B on Make Space: back to the recipe, nothing crafted, B not the room's
W = world()
select_recipe(W)
W.execute('PRESSES = 0; local f = WowCompanion.send; WowCompanion.send = function(s) if type(s) == "string" and s:find(\'"profpad"\', 1, true) then PRESSES = PRESSES + 1 end; return f(s) end')
rtap(W, "prof", slot(W, "profctl", "make:1"))
check(holder(W) == 'npc' and under(W) == 'professions', "[B] Make Space up", (holder(W), under(W)))
pad(W, "PAD2")
check(ack(W, 'space').get('res') == 'back' and holder(W) == 'professions' and under(W) is None and crafts(W) == 0,
      "[B] B: back to the room (res 'back'), nothing crafted", (ack(W, 'space'), holder(W)))
check(W.eval('PRESSES') == 0, "[B] that B never reached the room as its own B (no profpad)", W.eval('PRESSES'))
check(clean(W) == {}, "[B] no lockdown breach, no spied call, no handle / snippet / Lua error", clean(W))

# ---------------------------------------------------------------- 6. Disenchant unknown: no button
W = world(de=False)
select_recipe(W)
rtap(W, "prof", slot(W, "profctl", "make:1"))
cd = craft_doc(W)
check(cd.get('space') is not None and cd.get('de') is None and (cd['space'].get('act') or {}).get('de') is None,
      "[no DE] Make Space without the Disenchant button (no de, no cell)", cd.get('de'))
pad(W, "PADDUP")
check((last(W, 'interact').get('nav') or {}).get('cur') != 'lootde', "[no DE] Up from the top row goes nowhere new",
      (last(W, 'interact').get('nav') or {}).get('cur'))
check(clean(W) == {}, "[no DE] no lockdown breach, no spied call, no handle / snippet / Lua error", clean(W))

# ---------------------------------------------------------------- 7. room enough: Create crafts at once, no Make Space
W = world()
W.execute('BAGS[0][16] = nil')
select_recipe(W)
rtap(W, "prof", slot(W, "profctl", "make:1"))
check(crafts(W) == 1 and holder(W) == 'professions' and not craft_doc(W), "[room] a free slot: Create crafts, no Make Space",
      (crafts(W), holder(W)))

# ---------------------------------------------------------------- 8. THE BREAKAGE: a craft the game refuses for room ("Inventory is full.")
# (the bags looked roomy - a slot taken meanwhile - or, before p29, no room check at all): CraftRecipe returns with no error and no cast
# comes. Before p29 `busy` stayed: every Create "already crafting", the crafting bar, B = the craft's cancel, for a minute. Now busy ends
# at once and Make Space comes up for what was left.
W = world()
W.execute('BAGS[0][16] = nil')
select_recipe(W)
rtap(W, "prof", slot(W, "profctl", "make:1"))
W.execute('BAGS[0][16] = { itemID = 7299, stackCount = 1, quality = 0, iconFileID = 1 }')      # the slot gone: the game refuses
W.execute('fire("UI_ERROR_MESSAGE", 3, ERR_INV_FULL); advance(0.5)')
n = nacks(W, 'make')
rtap(W, "prof", slot(W, "profctl", "make:1"))
a = ack(W, 'make')
check(nacks(W, 'make') == n + 1 and a.get('why') != 'already crafting',
      "[refused] after the game's 'Inventory is full.' the next Create is NOT 'already crafting'", a)
check(holder(W) == 'npc' and under(W) == 'professions', "[refused] Make Space is up for the refused craft", (holder(W), under(W)))
check(crafts(W) == 1, "[refused] only the one (refused) CraftRecipe the player pressed for", crafts(W))

# ---------------------------------------------------------------- 9. p35 (issue 771): COOKING A BAG FULL OF MEAT. The slots the reagents
# leave count: one meat makes one meal, both stack to 20; 14 full stacks of meat and 2 free slots = all 280 at once ("on my pc I need as
# little as 2 inventory spaces free to cook ~900 items"). Before: 280 meals "need" 14 slots, so Create All opened Make Space.
COOK = '''C_TradeSkillUI.GetRecipeSchematic = function() return { outputItemID = 2301, quantityMin = 1, quantityMax = 1, reagentSlotSchematics = {
    { reagentType = 1, required = true, quantityRequired = %d, reagents = { { itemID = 2672 } } } } } end
C_TradeSkillUI.GetCraftableCount = function() return %d end'''


def cook(stacks, junk, need, can):
    """a kitchen: [stacks] of meat (their sizes), [junk] slots of other things, [need] meat a meal, [can] meals can be made"""
    w = world()

    w.execute(COOK % (need, can))
    w.execute('for s = 1, 16 do BAGS[0][s] = nil end')
    for k, n in enumerate(stacks):
        w.execute('BAGS[0][%d] = { itemID = 2672, stackCount = %d, quality = 1, iconFileID = 1 }' % (k + 1, n))
    for k in range(junk):
        w.execute('BAGS[0][%d] = { itemID = 7300, stackCount = 1, quality = 1, iconFileID = 1 }' % (16 - k))
    w.execute('fire("TRADE_SKILL_LIST_UPDATE"); fire("BAG_UPDATE_DELAYED"); advance(1)')
    select_recipe(w)
    rtap(w, "prof", slot(w, "profctl", "all"))
    return w


for stacks, junk, need, can, ok, short, what in (
        ([20] * 14, 0, 1, 280, True, 0, "14 stacks of meat, 2 slots free: all 280 at once"),
        ([20] * 14, 1, 1, 280, True, 0, "1 slot free is enough too: a stack of meat is gone when the first 20 meals are"),
        ([20] * 14, 2, 1, 280, False, 1, "no slot free: Make Space, 1 slot"),
        ([20] * 14, 1, 2, 140, True, 0, "2 meat a meal: 140 with 1 slot free"),
        ([5], 14, 1, 5, True, 0, "a few in one free slot"),
):
    W = cook(stacks, junk, need, can)
    a = ack(W, 'all')
    if ok:
        check(crafts(W) == 1 and a.get('ok') is True and a.get('n') == can, "[cook] " + what, (crafts(W), a))
    else:
        check(crafts(W) == 0 and a.get('why') == 'bags full' and a.get('need') == short, "[cook] " + what, (crafts(W), a))

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

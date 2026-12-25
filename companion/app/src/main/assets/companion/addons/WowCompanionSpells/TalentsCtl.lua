-- WowCompanionSpells / TalentsCtl.lua
-- The TALENTS room's controller half: where the cursor is, and what the eight buttons do there (UI Art's SPEC, section 6,
-- wow-companion-design/talents/SPEC.md; the user's picks "A, one school at a time" and "See and learn").
--
-- It holds NO controller of its own: the Spellbook's guest of the shared capture (Book.lua) holds it for the whole Spells room, and
-- while the room shows its Talents page it hands every press here first. press(key) answers true when it used the press, false to
-- let Book.lua do its own (B = hand the controller back, and the app goes Home).
--
-- WHERE THE CURSOR LIVES: the spec tabs, the school tabs, the grid, and the foot under the grid (Undo, Apply).
--   grid     the D-pad goes to the NEAREST talent in the pressed direction (the game's own gamepad rule), empty cells skipped. Up with
--            no talent above: the school tabs; Down with no talent below: the foot. A = Add Point, Y = Remove (a point NOT APPLIED YET only),
--            X = Apply from anywhere.
--   schools  Left / Right OPEN the tab the cursor lands on (c4, the user 2026-10-07: "the character tabs auto open to the tab that the
--            cursor is on- I REALLY like this and want to make the other tabs consistent with this behavior"; the cursor stays on the tab;
--            no game action: the room's own view); A goes into it (its first talent); Down back to the grid; Up the spec tabs.
--   specs    A on Primary / Secondary switches to that spec (issue 694; out of a fight, both learned); Down back to the school tabs.
-- NO DOOR (the user 2026-09-30: Talents gets its own button on the bar, "remove the buttons for the spells and talents in those rooms").
--          c5 (2026-12-08): except the LEGACY door, the specs' third place (the user's pick "a door in the Talents room").
--   foot     Left / Right: Undo, Apply (c8: no Reset, applied points only come out at a trainer); A presses the lit one; Up back to the talent it came from.
-- THE TWO BOXES: Apply ("Apply these talent changes?", the list is the app's) and Undo (the game's own "You will lose any pending
-- changes if you continue."): A confirms, B cancels, nothing else does anything. Apply = the ONE game action (CommitConfig); until the
-- game answers, every action is grey (`busy`).
--
-- Nothing here touches a game window or runs the game's UI code: it moves a cursor and calls WC.talents (Talents.lua), whose actions
-- are each one C_Traits call.

local ADDON = ...
local WC = _G.WowCompanion
if type(WC) ~= "table" or type(WC.send) ~= "function" or type(WC.encode) ~= "function" then return end

local CV = "c9"                 -- bump on every change (c9: a press with no talent chosen on the school on show only places the cursor; c8: the foot is Undo and Apply, no Reset; c7: back(), the page entered again after a loot or NPC window keeps its place; c6: the Legacy page stages in a fight, Apply refused; c5: the Legacy block at the end, feat/legacy-room)
local PX, PY = 160, 116         -- the room's pitch (SPEC 2): the nearest talent is measured in the room's own pixels
local FOOT = { "undo", "apply" }  -- on the wire Undo stays 1 and Apply 3, as before c8: an app of either age draws the cursor on the right one

local tc = { focus = "grid", tab = 1, spec = 1, foot = 1, box = nil, from = nil, note = nil }

local function T() return type(WC.talents) == "table" and WC.talents or nil end
local function inCombat()
    local ok, v = pcall(function() return InCombatLockdown() end)
    return ok and v == true
end

-- the game's talent button is still disabled (no talent point earned yet): the page is greyed, the controller moves nothing on it (B still
-- leaves, Home); the room shows NO cursor then (the user 2026-09-30: "Greyed out until its actually available in the game")
local function locked()
    local t = T()
    return t ~= nil and type(t.locked) == "function" and t.locked() == true
end

local function report(note)
    tc.note = note or tc.note
    local t = T()
    WC.send(WC.encode({ type = "talentsctl", v = CV, c = {
        focus = tc.focus, tab = tc.tab, spec = tc.spec, foot = tc.foot == 1 and 1 or 3, box = tc.box,
        busy = t and t.busy() or nil, lock = locked() or nil, note = tc.note } }))
    WC.push()
end

-- the talents of the school on screen, placed on the grid
local function schoolNodes()
    local t = T()
    if not t then return {} end
    local out, s = {}, t.school()
    for _, n in ipairs(t.nodes()) do
        if n.g == s and n.c and n.r then out[#out + 1] = n end
    end
    return out
end

local function byId(id)
    local t = T()
    if not (t and id) then return nil end
    for _, n in ipairs(t.nodes()) do if n.id == id then return n end end
end

-- the first talent of the school on screen: the top row, then the left
local function firstOfSchool()
    local best
    for _, n in ipairs(schoolNodes()) do
        if not best or n.r < best.r or (n.r == best.r and n.c < best.c) then best = n end
    end
    return best
end

-- the nearest talent from `cur` in a D-pad direction: strictly that way, scored by the distance along the direction plus twice the
-- distance across it (so a talent straight ahead wins over a closer one off to the side)
local DIRS = { PADDUP = { 0, -1 }, PADDDOWN = { 0, 1 }, PADDLEFT = { -1, 0 }, PADDRIGHT = { 1, 0 } }
local function nearest(cur, key)
    local d = DIRS[key]
    if not (d and cur) then return nil end
    local best, bestScore
    for _, n in ipairs(schoolNodes()) do
        if n.id ~= cur.id then
            local dx, dy = (n.c - cur.c) * PX, (n.r - cur.r) * PY
            local along = dx * d[1] + dy * d[2]
            if along > 0 then
                local across = math.abs(dx * d[2]) + math.abs(dy * d[1])
                local score = along + 2 * across
                if not bestScore or score < bestScore or (score == bestScore and n.id < best.id) then best, bestScore = n, score end
            end
        end
    end
    return best
end

-- the cursor's talent; when there is none (a new school, a talent gone after a change), the school's first, and true: placed there just now
local function cursorNode()
    local t = T()
    local n = t and byId(t.selected())
    if n and n.g == (t and t.school()) then return n end
    local first = firstOfSchool()
    if first and t then t.select(first.id) end
    return first, first ~= nil
end

local function canEditNow() local t = T(); return t and not inCombat() and not t.busy() end

local function openApply()
    local t = T()
    if not (canEditNow() and t.staged()) then return false end
    tc.box = "apply"
    return true
end

local function openUndo()
    local t = T()
    if not (canEditNow() and t.staged()) then return false end
    tc.box = "undo"
    return true
end

-- ---------------------------------------------------------------- presses

local function pressBox(key)
    local t = T()
    if key == "PAD1" then
        local box = tc.box
        tc.box = nil
        if box == "apply" and t then t.apply() elseif box == "undo" and t then t.undo() end
        report(box == "apply" and "applying" or "undone")
    elseif key == "PAD2" then
        tc.box = nil
        report("box-cancel")
    end
    return true                     -- nothing else does anything while a box is open
end

local function pressGrid(key)
    local t = T()
    local cur, placed = cursorNode()
    -- c9: no talent chosen on the school on show (L / R or a finger changed it) and the app shows no cursor: the first press only places
    -- it. A went on to put a point on a talent nobody had chosen.
    if placed and (DIRS[key] or key == "PAD1" or key == "PAD4") then report("place") return true end
    if DIRS[key] then
        local nxt = nearest(cur, key)
        if nxt then t.select(nxt.id); report("move")
        elseif key == "PADDUP" then tc.focus, tc.tab = "schools", t.school(); report("to-schools")
        elseif key == "PADDDOWN" then tc.focus, tc.foot, tc.from = "foot", 1, cur and cur.id or nil; report("to-foot")
        end
        return true
    end
    if key == "PAD1" then                                       -- A: Add Point, when the talent can take one
        if cur and cur.cp and canEditNow() then t.add(); report("add") end
        return true
    end
    if key == "PAD4" then                                       -- Y: Remove, a point not applied yet only (SPEC 6.3: nothing otherwise)
        if cur and canEditNow() and t.removable() then t.remove(); report("remove") end
        return true
    end
    return false
end

local function pressSchools(key)
    local t = T()
    local count = math.max(1, t.schools())
    if key == "PADDLEFT" or key == "PADDRIGHT" then
        -- c4: the landing opens the school (once per landing: the wall opens nothing)
        local to = key == "PADDLEFT" and math.max(1, tc.tab - 1) or math.min(count, tc.tab + 1)
        if to ~= tc.tab then
            tc.tab = to
            t.showSchool(to)
            report("tab")
        end
    elseif key == "PADDDOWN" then tc.focus = "grid"; cursorNode(); report("to-grid")   -- c4: on a talent of the school on show
    elseif key == "PADDUP" then tc.focus = "specs"; report("to-specs")
    elseif key == "PAD1" then
        t.showSchool(tc.tab)
        local first = firstOfSchool()
        if first then t.select(first.id) end
        tc.focus = "grid"
        report("school")
    else return false end
    return true
end

-- c5 (feat/legacy-room; the user's pick "a door in the Talents room"): a third place right of the two specs, the LEGACY door: A there
-- moves the Spells room to its Legacy page (the controller kept; Book.lua b104). No game action.
local function pressSpecs(key)
    if key == "PADDLEFT" then tc.spec = math.max(1, tc.spec - 1); report("spec")
    elseif key == "PADDRIGHT" then tc.spec = math.min(type(WC.legacy) == "table" and 3 or 2, tc.spec + 1); report("spec")
    elseif key == "PADDDOWN" then tc.focus = "schools"; report("to-schools")
    elseif key == "PAD1" and tc.spec == 3 then
        if type(WC.spellsRoom) == "table" then WC.spellsRoom.setPage("legacy") end
        return true
    elseif key == "PAD1" and (tc.spec == 1 or tc.spec == 2) then
        -- issue 694: A on Primary / Secondary switches to that spec (WC.talents.spec: out of a fight, two specs learned, no staged
        -- changes; the game's own spec switch, ONE call per press)
        local t = T()
        if t and type(t.spec) == "function" then t.spec(tc.spec) end
        return true
    elseif key == "PAD1" or key == "PADDUP" then return true
    else return false end
    return true
end

local function pressFoot(key)
    local t = T()
    if key == "PADDLEFT" then tc.foot = math.max(1, tc.foot - 1); report("foot")
    elseif key == "PADDRIGHT" then tc.foot = math.min(#FOOT, tc.foot + 1); report("foot")
    elseif key == "PADDUP" then
        tc.focus = "grid"
        local back = byId(tc.from)
        if back and back.g == t.school() then t.select(back.id) end   -- not a talent of a school no longer on show
        report("to-grid")
    elseif key == "PAD1" then
        local what = FOOT[tc.foot]
        if what == "undo" then if openUndo() then report("box-undo") end
        elseif what == "apply" then if openApply() then report("box-apply") end end
    else return false end
    return true
end

WC.talentsCtl = {
    version = 1,
    -- the Talents page comes up: the tree is sent, the cursor stands on a talent
    -- LATER item 19 (the user 2026-09-30): the page opens with the cursor ON the selected school's tab; Down reaches the talents
    enter = function()
        local t = T()
        tc.focus, tc.box, tc.from = "schools", nil, nil
        if t then
            t.setOpen(true)
            tc.tab = t.school()
            cursorNode()
        end
        report("enter")
    end,
    -- the page goes away (the Spellbook page, Home, the controller lost): no box stays open
    leave = function()
        local t = T()
        tc.box = nil
        tc.was = { focus = tc.focus, spec = tc.spec, foot = tc.foot, from = tc.from }
        if t then t.setOpen(false) end
        report("leave")
    end,
    -- c7 (Book b113): right after enter(), the cursor where it was as the page lost the controller
    back = function()
        local w = tc.was
        tc.was = nil
        if not w or w.focus == "specs" then return end      -- the spec row: one stray A there would switch the character's spec
        tc.focus, tc.spec, tc.foot, tc.from = w.focus, w.spec, w.foot, w.from
        report("enter-back")
    end,
    boxOpen = function() return tc.box ~= nil end,
    state = function() return tc end,
    -- one press of the eight; true = used here, false = Book.lua's own (B: back to Home)
    press = function(key)
        if not T() then return false end
        if locked() then return key ~= "PAD2" end               -- greyed: every press is swallowed, B leaves (Home)
        if tc.box then return pressBox(key) end
        if key == "PAD2" then return false end
        if key == "PAD3" then                               -- X: Apply, from anywhere
            if openApply() then report("box-apply") end
            return true
        end
        if tc.focus == "grid" then return pressGrid(key)
        elseif tc.focus == "schools" then return pressSchools(key)
        elseif tc.focus == "specs" then return pressSpecs(key)
        elseif tc.focus == "foot" then return pressFoot(key) end
        return false
    end,
    -- a touch opened or answered a box (the app's own buttons): keep the controller's view in step
    closeBox = function() if tc.box then tc.box = nil; report("box-closed") end end,
}

-- an Apply or Undo answered by TOUCH (the pad's columns 5 / 4, after the app's own box) closes the controller's box as well
if type(WC.talents) == "table" and type(hooksecurefunc) == "function" then
    for _, name in ipairs({ "apply", "undo" }) do
        if type(WC.talents[name]) == "function" then
            hooksecurefunc(WC.talents, name, function() WC.talentsCtl.closeBox() end)
        end
    end
    -- a FINGER's choice moves the cursor with it (the cursor may stand on the school tabs since item 19): a talent picked by touch puts it on
    -- the talents, a school shown by touch puts the school cursor there
    if type(WC.talents.pick) == "function" then
        hooksecurefunc(WC.talents, "pick", function()
            local t = T()
            if t and t.isOpen and t.isOpen() and tc.focus ~= "grid" and not tc.box then tc.focus = "grid"; report("to-grid-touch") end
        end)
    end
    if type(WC.talents.showSchool) == "function" then
        hooksecurefunc(WC.talents, "showSchool", function()
            local t = T()
            if t and t.school and tc.tab ~= t.school() then tc.tab = t.school(); report("school-touch") end
        end)
    end
end

-- ================================================================ THE LEGACY ROOM'S CONTROLLER HALF (c5-c6, feat/legacy-room, Set 498)
-- The Spells room's guest (Book.lua) holds the controller; while it shows its LEGACY page it hands every press here first (as the Talents
-- page's to WC.talentsCtl above). press(key) answers true when it used the press, false to let Book.lua do its own (B: Home).
-- WHERE THE CURSOR LIVES (the user's picks: "Own room", Trees / Challenges / Rewards):
--   sections  the three tabs across the top: Left / Right OPEN the tab the cursor lands on (c4's rule, the user 2026-10-07); Down enters it
--   TREES     trees (the three tree tabs: Left / Right open one) -> grid (the D-pad goes to the NEAREST talent, the Talents room's rule;
--             A Add Point, Y Remove, X Apply from anywhere on the page) -> foot (Undo, Apply; A presses the lit one)
--   CHALLENGES cats (Up / Down the category rows; A opens a parent / shows a leaf; Right the list) <-> list (Up / Down the challenges)
--   REWARDS   cards (Left / Right the track's cards; display only: the room says what each one is)
-- THE TWO BOXES (Apply "Apply these Legacy changes?", Undo the game's "You will lose any pending changes if you continue."): A confirms,
-- B cancels, nothing else. Each game action is ONE WC.legacy call (one C_Traits call). IN A FIGHT (c6, the user's pick 2026-12-08:
-- "Allow staging, block Apply"): Add, Remove (a point not yet applied, never another) and Undo still go; Apply is refused there with
-- the combat answer (Home's red pulse), so its box does not open.
local function legacyCtlMain()
    local LCV = "c8"                  -- c8: the first press on a tree with no talent chosen only places the cursor; c7: the foot is Undo and Apply, no Reset
    local PX, PY = 160, 116
    local FOOT = { "undo", "apply" }          -- on the wire 1 and 3, as the Talents page's
    local lc = { focus = "sections", sec = 1, foot = 1, box = nil, from = nil, row = 1, item = 1, card = 1, tree = 1, note = nil }

    local function L() return type(WC.legacy) == "table" and WC.legacy or nil end
    local function fight() local ok, v = pcall(function() return InCombatLockdown() end); return ok and v == true end
    local function locked() local l = L(); return l ~= nil and l.locked() == true end

    local function report(note)
        lc.note = note or lc.note
        local l = L()
        WC.send(WC.encode({ type = "legacyctl", v = LCV, c = {
            focus = lc.focus, sec = lc.sec, foot = lc.foot == 1 and 1 or 3, box = lc.box, row = lc.row, item = lc.item, card = lc.card, tree = lc.tree,
            busy = l and l.busy() or nil, lock = locked() or nil, note = lc.note } }))
        WC.push()
    end

    local function treeNodes()
        local l = L()
        if not l then return {} end
        local out, t = {}, l.tree()
        for _, n in ipairs(l.nodes()) do if n.t == t and n.c and n.r then out[#out + 1] = n end end
        return out
    end
    local function byId(id) for _, n in ipairs(treeNodes()) do if n.id == id then return n end end end
    local function first()
        local best
        for _, n in ipairs(treeNodes()) do
            if not best or n.r < best.r or (n.r == best.r and n.c < best.c) then best = n end
        end
        return best
    end
    local DIRS = { PADDUP = { 0, -1 }, PADDDOWN = { 0, 1 }, PADDLEFT = { -1, 0 }, PADDRIGHT = { 1, 0 } }
    local function nearest(cur, key)
        local d = DIRS[key]
        if not (d and cur) then return nil end
        local best, bestScore
        for _, n in ipairs(treeNodes()) do
            if n.id ~= cur.id then
                local dx, dy = (n.c - cur.c) * PX, (n.r - cur.r) * PY
                local along = dx * d[1] + dy * d[2]
                if along > 0 then
                    local score = along + 2 * (math.abs(dx * d[2]) + math.abs(dy * d[1]))
                    if not bestScore or score < bestScore or (score == bestScore and n.id < best.id) then best, bestScore = n, score end
                end
            end
        end
        return best
    end
    local function cursorNode()
        local l = L()
        local n = l and byId(l.selected())
        if n then return n end
        local f = first()
        if f and l then l.select(f.id) end
        return f, f ~= nil                      -- true: placed there just now
    end
    -- staging (Add, Remove, Undo) goes in a fight too; Apply does not
    local function canEditNow() local l = L(); return l and not l.busy() end
    local function openBox(which)
        local l = L()
        if which == "apply" and l and fight() then
            if type(WC.spellsRefusedCombat) == "function" then WC.spellsRefusedCombat() end
            return false
        end
        if not (l and canEditNow() and l.staged()) then return false end
        lc.box = which
        return true
    end

    local function pressBox(key)
        local l = L()
        if key == "PAD1" then
            local box = lc.box
            lc.box = nil
            if box == "apply" and l then l.apply() elseif box == "undo" and l then l.undo() end
            report(box == "apply" and "applying" or "undone")
        elseif key == "PAD2" then
            lc.box = nil
            report("box-cancel")
        end
        return true
    end

    local function toSection(k)
        local l = L()
        if not l or k == lc.sec then return end
        lc.sec = k
        l.showSection(k)
        report("section")
    end

    local function pressSections(key)
        if key == "PADDLEFT" then toSection(math.max(1, lc.sec - 1))
        elseif key == "PADDRIGHT" then toSection(math.min(3, lc.sec + 1))
        elseif key == "PADDDOWN" or key == "PAD1" then
            if lc.sec == 1 then lc.focus = "trees"
            elseif lc.sec == 2 then lc.focus = "cats"; lc.row = math.max(1, lc.row)
            else lc.focus = "cards" end
            report("enter-section")
        else return key ~= "PAD2" end
        return true
    end

    local function pressTrees(key)
        local l = L()
        if key == "PADDLEFT" or key == "PADDRIGHT" then
            local to = key == "PADDLEFT" and math.max(1, lc.tree - 1) or math.min(l.trees(), lc.tree + 1)
            if to ~= lc.tree then lc.tree = to; l.showTree(to); report("tree") end
        elseif key == "PADDUP" then lc.focus = "sections"; report("to-sections")
        elseif key == "PADDDOWN" or key == "PAD1" then lc.focus = "grid"; cursorNode(); report("to-grid")
        else return key ~= "PAD2" end
        return true
    end

    local function pressGrid(key)
        local l = L()
        local cur, placed = cursorNode()
        -- c8: another tree by finger leaves no talent chosen: the first press only places the cursor (as the Talents page's)
        if placed and (DIRS[key] or key == "PAD1" or key == "PAD4") then report("place") return true end
        if DIRS[key] then
            local nxt = nearest(cur, key)
            if nxt then l.select(nxt.id); report("move")
            elseif key == "PADDUP" then lc.focus = "trees"; report("to-trees")
            elseif key == "PADDDOWN" then lc.focus, lc.foot, lc.from = "foot", 1, cur and cur.id or nil; report("to-foot") end
            return true
        end
        if key == "PAD1" then
            if cur and cur.cp then
                if canEditNow() then l.add(); report("add") end
            end
            return true
        end
        if key == "PAD4" then
            if cur and canEditNow() and l.removable() then l.remove(); report("remove") end
            return true
        end
        return false
    end

    local function pressFoot(key)
        local l = L()
        if key == "PADDLEFT" then lc.foot = math.max(1, lc.foot - 1); report("foot")
        elseif key == "PADDRIGHT" then lc.foot = math.min(#FOOT, lc.foot + 1); report("foot")
        elseif key == "PADDUP" then
            lc.focus = "grid"
            local back = byId(lc.from)
            if back then l.select(back.id) end
            report("to-grid")
        elseif key == "PAD1" then
            local what = FOOT[lc.foot]
            if what == "undo" then if openBox("undo") then report("box-undo") end
            elseif what == "apply" then if openBox("apply") then report("box-apply") end end
        else return false end
        return true
    end

    local function pressCats(key)
        local l = L()
        local rows = l.rows()
        if key == "PADDUP" then
            if lc.row <= 1 then lc.focus = "sections" else lc.row = lc.row - 1 end
            report("cat-move")
        elseif key == "PADDDOWN" then lc.row = math.min(math.max(1, #rows), lc.row + 1); report("cat-move")
        elseif key == "PAD1" then
            if rows[lc.row] then
                local id = rows[lc.row].id
                l.pickCat(lc.row - 1)
                for i, r in ipairs(l.rows()) do if r.id == id then lc.row = i end end   -- a fold moves the rows: stay on the same one
                lc.item = 1
                report("cat")
            end
        elseif key == "PADDRIGHT" then if l.achCount() > 0 then lc.focus, lc.item = "list", 1; report("to-list") end
        else return key ~= "PAD2" end
        return true
    end

    local function pressList(key)
        local l = L()
        local n = l.achCount()
        if key == "PADDUP" then if lc.item <= 1 then lc.focus = "sections" else lc.item = lc.item - 1 end; report("item")
        elseif key == "PADDDOWN" then lc.item = math.min(math.max(1, n), lc.item + 1); report("item")
        elseif key == "PADDLEFT" then lc.focus = "cats"; report("to-cats")
        else return key ~= "PAD2" end
        return true
    end

    local function pressCards(key)
        local l = L()
        local n = math.max(1, l.rewardCount())
        if key == "PADDLEFT" then lc.card = math.max(1, lc.card - 1); report("card")
        elseif key == "PADDRIGHT" then lc.card = math.min(n, lc.card + 1); report("card")
        elseif key == "PADDUP" then lc.focus = "sections"; report("to-sections")
        else return key ~= "PAD2" end
        return true
    end

    WC.legacyCtl = {
        version = 1,
        -- the Legacy page comes up: its document is sent, the cursor stands on the section tabs (item 19's rule)
        enter = function()
            local l = L()
            lc.focus, lc.box, lc.from = "sections", nil, nil
            if l then l.setOpen(true); lc.sec, lc.tree = l.section(), l.tree() end
            report("enter")
        end,
        leave = function()
            local l = L()
            lc.box = nil
            if l then l.setOpen(false) end
            report("leave")
        end,
        boxOpen = function() return lc.box ~= nil end,
        state = function() return lc end,
        press = function(key)
            local l = L()
            if not l then return false end
            if locked() then return key ~= "PAD2" end           -- greyed until Legacy is unlocked: B still leaves (Home)
            if lc.box then return pressBox(key) end
            if key == "PAD2" then return false end
            if key == "PAD3" and lc.sec == 1 then              -- X: Apply, from anywhere on the Trees page
                if openBox("apply") then report("box-apply") end
                return true
            end
            if lc.focus == "sections" then return pressSections(key)
            elseif lc.focus == "trees" then return pressTrees(key)
            elseif lc.focus == "grid" then return pressGrid(key)
            elseif lc.focus == "foot" then return pressFoot(key)
            elseif lc.focus == "cats" then return pressCats(key)
            elseif lc.focus == "list" then return pressList(key)
            elseif lc.focus == "cards" then return pressCards(key) end
            return false
        end,
        closeBox = function() if lc.box then lc.box = nil; report("box-closed") end end,
    }

    -- a FINGER's choice moves the cursor with it (the app's touch on a tab, a tree, a talent, a category), and Apply / Undo by touch
    -- close the controller's box as well
    local l = L()
    if l and type(hooksecurefunc) == "function" then
        hooksecurefunc(l, "apply", function() WC.legacyCtl.closeBox() end)
        hooksecurefunc(l, "undo", function() WC.legacyCtl.closeBox() end)
        hooksecurefunc(l, "showSection", function(k)
            if type(k) == "number" and k >= 1 and k <= 3 and (lc.sec ~= k) then lc.sec = k; lc.focus = "sections"; report("section-touch") end
        end)
        hooksecurefunc(l, "showTree", function(i)
            if type(i) == "number" and lc.tree ~= i then lc.tree = i; if lc.focus ~= "grid" then lc.focus = "trees" end; report("tree-touch") end
        end)
        hooksecurefunc(l, "select", function()
            if l.isOpen() and lc.focus ~= "grid" and not lc.box and lc.sec == 1 then lc.focus = "grid"; lc.tree = l.tree(); report("to-grid-touch") end
        end)
    end
end
legacyCtlMain()

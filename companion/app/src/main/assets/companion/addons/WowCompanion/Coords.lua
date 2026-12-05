-- WowCompanion / Coords.lua
-- The bridge between the bundled static POI dataset (WORLD coordinates, straight out of the
-- 3.3.5a world DB) and the bottom-screen map (NORMALISED uiMap coordinates, 0..1).
--
-- AXES -- get this right or the map is silently mirrored:
--   WORLD space (UnitPosition, and the DB's position_x/position_y):
--       +x = NORTH      +y = WEST      units are yards
--   NORMALISED uiMap space (C_Map.GetPlayerMapPosition, quest/POI/taxi positions):
--       (0,0) = top-left = NORTH-WEST corner
--       +x = EAST       +y = SOUTH     unitless 0..1
--   So the two spaces are SWAPPED *and* both signs are FLIPPED:
--       normalised x  <-  -world y        (west -> east)
--       normalised y  <-  -world x        (north -> south)
--
-- The rect comes from the LIVE client, so it is always correct for whatever map art this
-- build ships -- we never bake rects offline and hope they still match.
--   VERIFIED PRESENT: C_Map.GetWorldPosFromMapPos(uiMapID, mapPosition)
--                       -> continentID, worldPosition   (a Vector2D: .x = world X, .y = world Y)
--   Corner (0,0) is the NW corner, so it returns MAX x (north) and MAX y (west).
--   Corner (1,1) is the SE corner, so it returns MIN x (south) and MIN y (east).
--   Hence:  top > bottom  and  left > right, always. Both are asserted below.

local ADDON = ...
local WC = _G.WowCompanion
local CALL, isPlain = WC.CALL, WC.isPlain

-- Read a Vector2D without depending on the mixin methods existing: the C API hands back a
-- table with .x/.y, and :GetXY() is FrameXML sugar that may or may not be loaded.
-- type(secret) is SAFE and reports "number", but ARITHMETIC on a secret THROWS. Every corner
-- value feeds straight into multiplication, so isPlain() is mandatory here, not paranoia.
local function num(v)
    if type(v) ~= "number" then return nil end
    if not isPlain(v) then return nil end
    return v
end

local function vec(v)
    if type(v) ~= "table" then return nil end
    local ok, x, y = CALL(function() return v:GetXY() end)
    if ok then
        local nx, ny = num(x), num(y)
        if nx and ny then return nx, ny end
    end
    local ok2, x2, y2 = CALL(function() return v.x, v.y end)
    if ok2 then
        local nx, ny = num(x2), num(y2)
        if nx and ny then return nx, ny end
    end
end

-- coords1 (fix/map-rect; build 1585 on the device, 2026-12-05: /wccheck said "no world rect" for uiMap 1437, so Home's map drew only
-- its grid): (a) the corner is asked with the game's own Vector2D (CreateVector2D), as every other caller of GetWorldPosFromMapPos
-- in these add-ons does; the plain { x, y } table was the one difference; (b) only a DEGENERATE rect (h or w <= 1: an instance /
-- cosmic map, or a transposed vector) is cached as "none" for the session - a miss (the call threw, no vector, a secret corner) is
-- tried again after RETRY_S, so the next snapshot or zone change heals it; (c) the far corner refused: the centre, mirrored
-- (HereBeDragons' 0.5 corner); (d) the continent through num() (a secret one is dropped, never sent); (e) the miss's reason kept
-- (WC.zoneRectWhy), carried on /wccheck's "no world rect: <why>".
WC.COORDSV = "coords1"
local RETRY_S = 2
local rectCache = {}   -- [uiMapID] = rect, or false ONLY for a degenerate rect (this map has no world rect)
local rectMiss = {}    -- [uiMapID] = GetTime() of the last transient miss (tried again RETRY_S later)
local rectWhy = {}     -- [uiMapID] = why the last try found no rect ("threw" / "no vector" / "secret" / "degenerate")

local function now()
    local ok, t = pcall(GetTime)
    if ok and type(t) == "number" then return t end
end

-- the game's Vector2D when it has one (C_Map's vector2 argument), else a plain table
local function vecArg(x, y)
    if type(CreateVector2D) == "function" then
        local ok, v = CALL(CreateVector2D, x, y)
        if ok and type(v) == "table" then return v end
    end
    return { x = x, y = y }
end

-- one map position -> world X, world Y, continent (a plain number or nil); nil + why on a miss
local function corner(uiMapID, x, y)
    local ok, cont, pos = CALL(function() return C_Map.GetWorldPosFromMapPos(uiMapID, vecArg(x, y)) end)
    if not ok then return nil, nil, nil, "threw" end
    if type(pos) ~= "table" then return nil, nil, nil, "no vector" end
    local wx, wy = vec(pos)
    if not wx then return nil, nil, nil, "secret" end
    return wx, wy, num(cont)
end

-- Returns rect = { continent, top, bottom, left, right, height, width } or nil.
--   top/bottom are WORLD X (north/south). left/right are WORLD Y (west/east).
function WC.zoneRect(uiMapID)
    local id = num(uiMapID)
    if not id then return nil end
    local c = rectCache[id]
    if c ~= nil then return c or nil end
    local t = now()
    local miss = rectMiss[id]
    if miss and t and t - miss < RETRY_S then return nil end

    local top, left, contA, whyA = corner(id, 0, 0)
    local bottom, right, contB, whyB = nil, nil, nil, nil
    if top then
        bottom, right, contB, whyB = corner(id, 1, 1)
        if not bottom then
            local cx, cy, contC = corner(id, 0.5, 0.5)
            if cx then bottom, right, contB, whyB = 2 * cx - top, 2 * cy - left, contC, nil end
        end
    end
    if not (top and left and bottom and right) then
        rectMiss[id] = t                -- nil when GetTime is not there: tried again at the next call
        rectWhy[id] = whyA or whyB or "no vector"
        return nil
    end
    rectMiss[id] = nil

    -- Instance/cosmic/flight maps have no world rect and come back degenerate. Also catches
    -- a transposed Vector2D: if .x and .y were swapped these inequalities break.
    local h, w = top - bottom, left - right
    if h <= 1 or w <= 1 then rectCache[id] = false; rectWhy[id] = "degenerate"; return nil end

    rectWhy[id] = nil
    local rect = {
        continent = contA or contB, top = top, bottom = bottom, left = left, right = right,
        height = h, width = w, aspect = w / h,
    }
    rectCache[id] = rect
    return rect
end

-- why the last try found no rect for [uiMapID], or nil
function WC.zoneRectWhy(uiMapID)
    local id = num(uiMapID)
    return id and rectWhy[id] or nil
end

-- world -> normalised. wx = DB position_x (north), wy = DB position_y (west).
function WC.worldToMap(rect, wx, wy)
    if not rect then return nil end
    return (rect.left - wy) / rect.width,      -- nx: west-axis, inverted
           (rect.top  - wx) / rect.height      -- ny: north-axis, inverted
end

-- normalised -> world, for "walk me to the thing I tapped".
function WC.mapToWorld(rect, nx, ny)
    if not rect then return nil end
    return rect.top  - ny * rect.height,       -- wx (north)
           rect.left - nx * rect.width         -- wy (west)
end

-- Distance MUST be computed in world space. Zone maps are 3:2, not square, so a normalised
-- distance is wrong by up to 50% depending on the bearing.
function WC.worldDist(ax, ay, bx, by)
    local dx, dy = ax - bx, ay - by
    return math.sqrt(dx * dx + dy * dy)        -- world units are yards
end

-- ---------------------------------------------------------------- self test
-- Route (b) used as an ASSERTION, not as the mechanism: the player's own position must round
-- trip through the rect. Fails loudly if the axes are ever wrong on a future client build.
function WC.checkCoords()
    local ok, id = CALL(function() return C_Map.GetBestMapForUnit("player") end)
    if not ok or not id then return { ok = false, why = "no uiMapID" } end
    local rect = WC.zoneRect(id)
    if not rect then
        local rw = WC.zoneRectWhy(id)
        return { ok = false, why = "no world rect" .. (rw and (": " .. rw) or ""), uiMapID = WC.SN(function() return id end) }
    end

    local okp, pos = CALL(function() return C_Map.GetPlayerMapPosition(id, "player") end)
    -- NOT `okp and vec(pos) or nil`: Lua's and/or truncates a multi-return to its first value,
    -- which silently made ny nil on every call.
    local nx, ny
    if okp then nx, ny = vec(pos) end
    local okw, rwx, rwy, _, rinst = CALL(function() return UnitPosition("player") end)
    local wx, wy = num(rwx), num(rwy)
    if not (nx and okw and wx and wy) then return { ok = false, why = "no position" } end
    local instanceID = num(rinst)

    local cx, cy = WC.worldToMap(rect, wx, wy)
    local ex, ey = math.abs(cx - nx), math.abs(cy - ny)
    return {
        ok = (ex < 0.002 and ey < 0.002),
        -- num() not the raw values: uiMapID comes straight out of GetBestMapForUnit and
        -- continent out of GetWorldPosFromMapPos, and either could be a secret on this build.
        -- This table is both concatenated into a chat line and JSON-encoded onto the wire, and
        -- a secret poisons the whole line -- C_Log.LogMessage then refuses it silently.
        uiMapID = num(id), continent = num(rect.continent), instanceID = instanceID,
        worldX = wx, worldY = wy,
        clientNX = nx, clientNY = ny, computedNX = cx, computedNY = cy,
        errX = ex, errY = ey,
        errYards = WC.worldDist(0, 0, ex * rect.height, ey * rect.width),
        rect = { top = rect.top, bottom = rect.bottom, left = rect.left, right = rect.right },
        aspect = rect.aspect,
    }
end

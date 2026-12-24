-- i207 READ QUESTS (Settings > Add-ons > Spoken; a player whose voice packs were in and whose quests stayed silent): the document says
-- what SPOKEN has (its quests part on AND Read Automatically on), a press sets it through Spoken's own functions, and a change made
-- inside Spoken is told, never undone. Spoken's functions here are 3.13.2's own text; where the game is installed on this PC, the same
-- checks run once more on the functions cut from its real files.
local N, ACT, build = __N, __ACT, __build
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

local STAND = {
    quests = [[
function Addon:IsAutoplayOn()
    return self.db.profile.Audio.Autoplay ~= false
end
local function SetAudioFlag(key, on)
    Addon.db.profile.Audio[key] = on and true or false
    if DialogPlayButton and DialogPlayButton.Refresh then
        DialogPlayButton:Refresh()
    end
end
function Addon:SetAutoplay(on)
    SetAudioFlag("Autoplay", on)
end
]], sources = [[
function Sources:IsTurnedOff(part)
    local key = type(part) == "table" and part.key or part
    local parts = Addon.db and Addon.db.profile.Parts
    return parts ~= nil and key ~= nil and parts[key] == false
end
function Sources:SetTurnedOff(key, off)
    if off then Addon.db.profile.Parts[key] = false else Addon.db.profile.Parts[key] = nil end
    self:Apply(key)
end
function Sources:Apply(key)
    local off = self:IsTurnedOff(key)
    local source = self.byKey[key]
    if off and source then SoundQueue:RemoveSource(source) end
    Callbacks:Fire("PART_SWITCHED", key, not off)
end
]], api = [[
function Spoken:IsPartOn(key)
    if type(key) ~= "string" then return false end
    return not Sources:IsTurnedOff(key)
end
function Spoken:SetPartOn(key, on)
    Sources:SetTurnedOff(key, not on)
    Options:UpdateRows()
end
]] }

local DIR = "C:/Program Files (x86)/World of Warcraft/_forever_/Interface/AddOns/"
local function cut(file, heads)
    local f = io.open(DIR .. file, "r"); if not f then return nil end
    local src = f:read("a"):gsub("\r\n", "\n"); f:close()
    local parts = {}
    for _, h in ipairs(heads) do
        local a = src:find("\n" .. h, 1, true)
        local _, z = src:find("\nend\n", a or #src, true)
        if not a or not z then return nil end
        parts[#parts + 1] = src:sub(a + 1, z)
    end
    return table.concat(parts, "\n")
end
local REAL = { quests = cut("Spoken_Quests/VoiceOver.lua", { "function Addon:IsAutoplayOn", "local function SetAudioFlag", "function Addon:SetAutoplay" }),
               sources = cut("Spoken/Sources.lua", { "function Sources:IsTurnedOff", "function Sources:SetTurnedOff", "function Sources:Apply" }),
               api = cut("Spoken/API.lua", { "function Spoken:IsPartOn", "function Spoken:SetPartOn" }) }

-- the game as Spoken leaves it: Spoken, SpokenEnv, and Spoken_Quests' environment in the global VoiceOver
local fired, hooks, pokes, Src
hooksecurefunc = function(t, name, fn)
    if type(t) ~= "table" then return end
    hooks = hooks + 1
    local was = t[name]
    t[name] = function(...) local r = was(...); fn(...); return r end
end
C_Timer.After = function(_, fn) pokes = pokes + 1; fn() end
local function load_(src, env) assert(load(src, "spoken", "t", setmetatable(env, { __index = _G })))() end
local function spoken(S, noQuests)
    fired, hooks, pokes = {}, 0, 0
    N.spk.hooked = {}
    Spoken = { StopAll = function() end }
    local core = { db = { profile = { Parts = {} } } }
    local Sources = { byKey = {}, ordered = { "quests", "bosses" } }
    Src, SpokenEnv = Sources, setmetatable({ Sources = Sources }, { __index = _G })
    load_(S.sources, { Addon = core, Sources = Sources, SoundQueue = { RemoveSource = function() end },
                       Callbacks = { Fire = function(_, e, k, on) fired[#fired + 1] = e .. " " .. k .. " " .. tostring(on) end } })
    load_(S.api, { Spoken = Spoken, Sources = Sources, Options = { UpdateRows = function() end } })
    local qa = {}
    if noQuests then VoiceOver = nil
    else
        VoiceOver = setmetatable({ AddonFolder = "Spoken_Quests", Addon = qa }, { __index = _G })
        load_(S.quests, { Addon = qa, DialogPlayButton = false })
    end
    return qa, core
end
local function audio(q) return q.db.profile.Audio end

local function run(S, w)
    local q, core = spoken(S)
    -- its settings load after ours: not known, and a press is refused
    chk(w .. "settings not there yet: nothing said", N.spk.read() == nil and build().spoken ~= nil and build().spoken.read == nil)
    chk(w .. "... and no cells", build().spoken.readCells == nil)
    chk(w .. "... a press is refused", ACT.spkread("on") == false)
    q.db = { profile = { Audio = {} } }
    local d = build().spoken
    chk(w .. "a fresh Spoken reads by itself", d.read == true)
    chk(w .. "a cell for each value, on isell", d.readCells and d.readCells.on == CELLS["isell:spkread on"] and d.readCells.off == CELLS["isell:spkread off"]
        and d.readCells.on ~= nil and CELLS["iact:spkread on"] == nil)
    chk(w .. "the stop options as before", d.close == true and d.accept == false and d.cells and d.cells.closeOn ~= nil)
    -- ours -> Spoken
    chk(w .. "off: taken", ACT.spkread("off") == true)
    chk(w .. "off: Read Automatically alone", audio(q).Autoplay == false and core.db.profile.Parts.quests == nil and #fired == 0)
    chk(w .. "off: said", build().spoken.read == false)
    chk(w .. "on: taken and said", ACT.spkread("on") == true and audio(q).Autoplay == true and build().spoken.read == true)
    chk(w .. "a word that is none: refused", ACT.spkread("maybe") == false and audio(q).Autoplay == true)
    -- Spoken -> ours: told at once, and never put back
    N.spk.watch(); N.spk.watch()
    chk(w .. "each function hooked once", hooks == 2, hooks)
    pokes = 0
    q:SetAutoplay(false)
    chk(w .. "switched off in Spoken: a document at once", pokes >= 1, pokes)
    for _ = 1, 3 do build() end
    chk(w .. "... it stays off", audio(q).Autoplay == false and build().spoken.read == false)
    q:SetAutoplay(true); pokes = 0
    Spoken:SetPartOn("quests", false)
    chk(w .. "the quests part off in Spoken: told, reading is off", pokes >= 1 and build().spoken.read == false and audio(q).Autoplay == true)
    -- Spoken's own front page and its Welcome never pass by SetPartOn: Sources:SetTurnedOff itself
    pokes = 0
    Src:SetTurnedOff("quests", false)
    chk(w .. "the front page's switch on: told at once", pokes >= 1 and build().spoken.read == true, pokes)
    pokes = 0
    Src:SetTurnedOff("quests", true)
    chk(w .. "the front page's switch off: told at once", pokes >= 1 and build().spoken.read == false, pokes)
    core.db.profile = { Parts = {} }; pokes = 0                              -- Addon:ApplyProfile
    for _, k in ipairs(Src.ordered) do Src:Apply(k) end
    chk(w .. "another profile in Spoken: told at once", pokes >= 1 and build().spoken.read == true, pokes)
    Spoken:SetPartOn("quests", false)
    -- on turns on both
    q:SetAutoplay(false)
    chk(w .. "on with both off: both on", ACT.spkread("on") == true and Spoken:IsPartOn("quests") and q:IsAutoplayOn() and build().spoken.read == true)
    chk(w .. "... the part through Spoken's own switch", fired[#fired] == "PART_SWITCHED quests true", fired[#fired])
    Spoken:SetPartOn("bosses", false)
    chk(w .. "another part is not quests", build().spoken.read == true)
    -- Spoken's quests not loaded
    spoken(S, true)
    d = build().spoken
    chk(w .. "no Spoken_Quests: the stop options, no reading", d ~= nil and d.cells ~= nil and d.read == nil and d.readCells == nil and ACT.spkread("on") == false)
end
run(STAND, "")
if REAL.quests and REAL.sources and REAL.api then run(REAL, "real files: ")
else out[#out + 1] = "INFO Spoken's real files are not on this PC: its functions' text alone" end

-- another voice player holds the global: never touched
local q = spoken(STAND); q.db = { profile = { Audio = {} } }
VoiceOver.AddonFolder = "AI_VoiceOver"
chk("another add-on's VoiceOver: not Spoken's", N.spk.read() == nil and ACT.spkread("off") == false and q.db.profile.Audio.Autoplay == nil)
-- a Spoken without the parts, or whose function throws or takes nothing
q = spoken(STAND); q.db = { profile = { Audio = {} } }
Spoken.IsPartOn, Spoken.SetPartOn = nil, nil
chk("a Spoken without parts: Read Automatically alone", N.spk.read() == true and ACT.spkread("off") == true and N.spk.read() == false)
for _, env in ipairs({ false, { Addon = {} }, { Sources = {} } }) do
    q = spoken(STAND); q.db = { profile = { Audio = {} } }
    SpokenEnv = env or nil
    N.spk.watch(); pokes = 0
    Spoken:SetPartOn("quests", false)
    chk("a Spoken whose Sources is not there: its SetPartOn", hooks == 2 and pokes >= 1 and N.spk.read() == false, hooks)
end
q = spoken(STAND); q.db = { profile = { Audio = {} } }
Spoken.IsPartOn = function() error("no") end
chk("a function that throws: not known", N.spk.read() == nil and ACT.spkread("on") == false)
q = spoken(STAND); q.db = { profile = { Audio = {} } }
q.SetAutoplay = function() end
local ok, why = ACT.spkread("off")
chk("not taken: said so", ok == false and why == "Spoken did not take it", why)
Spoken = nil
chk("no Spoken: nothing in the document", build().spoken == nil and ACT.spkread("on") == false)
return table.concat(out, "\n")

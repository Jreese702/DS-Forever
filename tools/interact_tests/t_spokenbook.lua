-- i207 OPEN COMPENDIUM (the owner, 2026-12-23: "On our Spoken card in Settings. It opens Spoken's window on the top screen"): its column in the
-- document only while this Spoken can open one, the press opens and never closes, refused in a fight, closed as a fight starts.
local N, ACT, build = __N, __ACT, __build
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end
local shown, opens, able, fight = false, 0, true, false
hooksecurefunc = function() end
C_Timer.After = function(_, fn) fn() end
function InCombatLockdown() return fight end
WowCompanion.pmenu = { SPK = { read = 33, book = 34, page = 35 } }
Spoken = { StopAll = function() end }
local function comp() return {
    Available = function() return able end, IsOpen = function() return shown end, Hide = function() shown = false end,
    Toggle = function() shown = not shown; if shown then opens = opens + 1 end end } end
SpokenCompendium = nil
rawset(_G, "SpokenCompendium", false)
chk("no compendium in this Spoken: no cell", build().spoken and build().spoken.book == nil)
chk("... a press is refused", ACT.spkbook() == false)
SpokenCompendium = comp()
chk("the cell, on Quests' row", build().spoken.book == 34, build().spoken.book)
chk("no column of ours", CELLS["iact:spkbook"] == nil and CELLS["isell:spkbook"] == nil)
able = false
chk("every part of it off: no cell", build().spoken.book == nil)
able = true
WowCompanion.pmenu = {}
chk("an older Quests add-on: no cell", build().spoken.book == nil)
WowCompanion.pmenu = { SPK = { read = 33, book = 34, page = 35 } }
WowCompanion.spkTap("spkbook")
local a; for i = #SENT, 1, -1 do if SENT[i].type == "interactack" then a = SENT[i]; break end end
chk("the tap opens it and says so", shown and opens == 1 and a and a.cmd == "spkbook" and a.ok == true)
chk("open already: it stays open", ACT.spkbook() == true and shown and opens == 1)
-- a fight: closed as it starts (before the lockdown), refused until it is over
N.spk.shut()
chk("closed as a fight starts", shown == false)
N.spk.shut()
chk("not opened by it", shown == false and opens == 1)
fight = true
local ok, why = ACT.spkbook()
chk("in a fight: refused in plain words", ok == false and why == "After the fight" and not shown, why)
fight, N.fightNow = false, true
ok, why = ACT.spkbook()
chk("the moment a fight starts: refused too", ok == false and why == "After the fight" and not shown, why)
N.fightNow = false
SpokenCompendium.Toggle = function() end
ok, why = ACT.spkbook()
chk("it did not open: said so", ok == false and why == "Did not open", why)
Spoken = nil
chk("no Spoken: nothing", build().spoken == nil and ACT.spkbook() == false)
return table.concat(out, "\n")

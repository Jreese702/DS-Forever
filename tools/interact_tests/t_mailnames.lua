-- i178 (issue 606's feature, the owner's pick 2026-12-01: "To suggestions: friends, guild and recent mail names as tappable chips"):
-- while the To box is typed, the document carries the names the app offers as chips: the names a letter went to this session first,
-- the inbox's answerable senders, then friends and guild (online first). Never the player, never a secret name, never the auction
-- house; own-realm names without "-Realm"; nothing while another box (or none) is open. All names here are made up.
local N, ACT, ON, MAIL, build = __N, __ACT, __ON, __MAIL, __build
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

ON.MAIL_SHOW()
MAIL.isOpen = function() return true end
MAIL.tab = "send"
MAIL.form = MAIL.blank()
N.holding = true; N.stale = nil; N.fight = nil; N.frameSeen = true

-- the game's lists (made-up names)
function UnitName(u) if u == "player" then return "Mirelle" end end
function GetNormalizedRealmName() return "Testrealm" end
local INBOX = {
    { sender = "Thadrin", canReply = true },
    { sender = "Auction House", canReply = false },          -- the auction house: never offered
    { sender = "Grukk", canReply = true },
    { sender = "A Game Master", canReply = true, gm = true }, -- a GM letter: never offered
}
function GetInboxNumItems() return #INBOX end
function GetInboxHeaderInfo(i)
    local m = INBOX[i]
    return 1, nil, m.sender, "Hi", 0, 0, 3, false, true, false, false, m.canReply, m.gm or false, 1
end
local FRIENDS = { { name = "Ysolde", connected = false }, { name = "Brakka", connected = true }, { name = "Mirelle", connected = true } }
C_FriendList = {
    GetNumFriends = function() return #FRIENDS end,
    GetFriendInfoByIndex = function(i) return FRIENDS[i] end,
}
local ROSTER = { { "Grukk-Testrealm", false }, { "Lunessa-Testrealm", true }, { "Vorn-Otherrealm", false }, { "Hidden-Testrealm", true } }
local SECRETS = { ["Hidden-Testrealm"] = true }
function IsInGuild() return true end
function GetNumGuildMembers() return #ROSTER, 1 end
function GetGuildRosterInfo(i)
    local g = ROSTER[i]
    if SECRETS[g[1]] then return WowCompanion.SECRET end        -- the game hiding it (chat lockdown): S() hands the marker back
    return g[1], "Member", 2, 60, "Warrior", "Orgrimmar", "", "", g[2], 0, "WARRIOR"
end
local rosterAsks = 0
C_GuildInfo = { GuildRoster = function() rosterAsks = rosterAsks + 1 end }

local function namesOf(d)
    local l = {}
    for _, e in ipairs(d or {}) do l[#l + 1] = e.n .. ":" .. e.s end
    return table.concat(l, ",")
end
local function doc()
    local ok, d = pcall(build)
    if not ok then return nil, d end
    return d
end

-- 1. no box open: no names in the document
local d0, err0 = doc()
chk("the document builds", d0 ~= nil, err0)
chk("no box open: no names", d0 and d0.mail and d0.mail.send and d0.mail.send.names == nil, d0 and d0.mail and d0.mail.send and namesOf(d0.mail.send.names))

-- 2. Subject open: still none
ACT.mailedit("subject")
local d1 = doc()
chk("Subject open: no names", d1 and d1.mail.send.names == nil)
N.kbdClose()

-- 3. To open: the names, in order
ACT.mailedit("to")
local d2 = doc()
local names = d2 and d2.mail.send.names
local got = namesOf(names)
chk("To open: names offered", names ~= nil and #names > 0, got)
chk("the order: inbox senders, friends online then offline, guild online then offline",
    got == "Thadrin:r,Grukk:r,Brakka:f,Ysolde:f,Lunessa:g,Vorn-Otherrealm:g", got)
chk("never the auction house or a GM", not got:find("Auction") and not got:find("Master"), got)
chk("never the player", not got:find("Mirelle"), got)
chk("a secret roster name is left out", not got:find("Hidden"), got)
chk("an own-realm name has no -Realm, another realm's keeps it", got:find("Lunessa:g") and got:find("Vorn%-Otherrealm:g"), got)
chk("Grukk is once (the inbox's, before the guild's)", select(2, got:gsub("Grukk", "")) == 1, got)
chk("the roster refresh asked once", rosterAsks == 1, rosterAsks)
doc()
chk("... not again within a minute", rosterAsks == 1, rosterAsks)

-- 4. a letter sent: its name comes first, and the document says to whom
N.kbdClose()
MAIL.form.to = "Zo\195\171"                -- "Zoe" with a diaeresis, as UTF-8 bytes (the To box holds what the field typed)
MAIL.form.subject = "Gift"
GAME.sent = nil
local okS = ACT.mailsend()
chk("the letter goes", okS == true and GAME.sent ~= nil and GAME.sent.to == "Zo\195\171", GAME.sent and GAME.sent.to)
ON.MAIL_SEND_SUCCESS()
local d3 = doc()
chk("the sent document names the letter's To", d3 and d3.mail.send.sentTo == "Zo\195\171" and d3.mail.send.sentN == 1, d3 and d3.mail.send.sentTo)
ACT.mailedit("to")
local got2 = namesOf(doc().mail.send.names)
chk("the name a letter just went to is first", got2:sub(1, #"Zo\195\171:r") == "Zo\195\171:r", got2)
N.kbdClose()

-- 5. a failed letter is not remembered
MAIL.status = nil
MAIL.form.to = "Nobodyhere"; MAIL.form.subject = "x"
ACT.mailsend()
ON.MAIL_FAILED()
ACT.mailedit("to")
chk("a refused letter's name is not offered", not namesOf(doc().mail.send.names):find("Nobodyhere"))
N.kbdClose()

-- 6. an accented name typed on the keyboard (ChatStream.cellsOf: each UTF-8 byte a prefix cell, chcmd 3 = 0xC0 / 2 = 0x80, then the
-- letter cell of (byte & 0x3F) + 32): "Zoe" with a diaeresis = Z o C3 AB reaches the To box as its UTF-8 bytes
MAIL.form = MAIL.blank(); MAIL.status, MAIL.err = nil, nil
N.holding = true                    -- (the documents above took the hold back: no capture in this stub)
local opened = ACT.mailedit("to")
chk("the To box opens empty", opened == true and N.kbd == "mailto", N.kbd)
TYPE("Zo")
SECROWS.chcmd.onClick(3); TYPE(string.char((0xC3 % 64) + 32))
SECROWS.chcmd.onClick(2); TYPE(string.char((0xAB % 64) + 32))
local ZOE = "Zo" .. string.char(0xC3, 0xAB)
local tz = LASTT()
chk("the field holds 4 bytes", tz ~= nil and tz.len == 4, tz and tz.len)
ROWS.chq(nil, 15); ROWS.chq(nil, 23)
chk("handed over: To is the accented name, as UTF-8", MAIL.form.to == ZOE, MAIL.form.to)
MAIL.form.subject = "Gift"; GAME.sent = nil
ACT.mailsend()
chk("... and the letter goes to it as typed (no name rule of ours changes it)", GAME.sent ~= nil and GAME.sent.to == ZOE, GAME.sent and GAME.sent.to)

chk("the version is i178 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 178, WowCompanion.interactIV)
return table.concat(out, "\n")

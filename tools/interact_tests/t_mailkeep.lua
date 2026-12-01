-- i177 (issue 606, a player 11-30: "when I type in a characters name, it disappears when I move to the subject line"): Send Mail keeps
-- a box's typed words. The typed words reach MAIL.form only through the keyboard's Done (Chat's Send, 23, into the field's done); the
-- app now hands the open box's words over before it opens another box or presses Send (InteractFieldKbd.mailCommits). Here, with the
-- REAL Chat.lua's borrowed field: To typed, handed over, Subject opened -> To kept; To typed, Send pressed -> refused until handed over,
-- then the letter goes to the name typed; a second press on the box already open keeps its typed words.
local N, ACT, MAIL = __N, __ACT, __MAIL
local out = {}
local function chk(n, c, got) out[#out + 1] = (c and "PASS " or "FAIL ") .. n .. ((not c and got ~= nil) and (" -> " .. tostring(got)) or "") end

MAIL.isOpen = function() return true end
MAIL.tab = "send"
MAIL.form = MAIL.blank()
N.holding = true; N.stale = nil; N.fight = nil; N.frameSeen = true

-- the app's hand-over (ChatStream.send in field mode): the check (15), then Send (23)
local function handOver()
    ROWS.chq(nil, 15)
    ROWS.chq(nil, 23)
    return LASTT()
end
-- the Send Mail part of the document (collectMail's ml.send)
local function sendDoc()
    local ok, d = pcall(MAIL.collect)
    return ok and type(d) == "table" and d or nil
end

-- 1. To typed, Subject opened: To kept
chk("mailedit to: the To box opens", ACT.mailedit("to") == true and N.kbd == "mailto", N.kbd)
TYPE("Bob")
local t = LASTT()
chk("the letters reach Chat's field", t ~= nil and t.ty == "FIELD" and t.len == 3, t and t.len)
-- the bug: before i177 the app opened Subject straight over the typed To (no hand-over), and the name was dropped
chk("typed but not handed over: MAIL.form has no name yet", MAIL.form.to == "", MAIL.form.to)
local s = handOver()
chk("the hand-over is accepted (Chat's Send into the box's done)", s ~= nil and s.op == "send" and s.ok == true, s and s.why)
chk("... the box is down", N.kbd == nil, N.kbd)
chk("... To is the name typed", MAIL.form.to == "Bob", MAIL.form.to)
chk("Subject opens after it", ACT.mailedit("subject") == true and N.kbd == "mailsubject", N.kbd)
chk("To typed, Subject opened: To KEPT", MAIL.form.to == "Bob", MAIL.form.to)
local sd = sendDoc()
chk("the document's To says it", sd ~= nil and sd.to == "Bob", sd and sd.to)
TYPE("Hi")
handOver()
chk("Subject handed over too", MAIL.form.subject == "Hi" and MAIL.form.to == "Bob", MAIL.form.subject)

-- 2. a second press on the box already open keeps its typed words (it re-opened with the old value before)
ACT.mailedit("to")
TYPE("by")
ACT.mailedit("to")
chk("mailedit to again while To is open: still open", N.kbd == "mailto", N.kbd)
handOver()
chk("... and its typed words kept (Bobby, not Bob again)", MAIL.form.to == "Bobby", MAIL.form.to)

-- 3. To typed, Send pressed: To sent
MAIL.form = MAIL.blank()
MAIL.form.subject = "Hello"         -- (handed over before: the letter needs a subject)
GAME.sent = nil
ACT.mailedit("to")
TYPE("Alice")
ACT.mailsend()
chk("Send while the To box is open: refused, no letter (the words are not in yet)", GAME.sent == nil, GAME.sent and GAME.sent.to)
local ok2, why2 = ACT.mailsend()
chk("... with the reason", ok2 == false and why2 == "press Done on the box first", why2)
chk("... the box stays open with its words", N.kbd == "mailto")
handOver()
chk("handed over: To is Alice", MAIL.form.to == "Alice", MAIL.form.to)
local ok3 = ACT.mailsend()
chk("To typed, Send pressed: the letter goes", ok3 == true and GAME.sent ~= nil, ok3)
chk("... To SENT (to the name typed)", GAME.sent ~= nil and GAME.sent.to == "Alice", GAME.sent and GAME.sent.to)

-- 4. the wrong-recipient case: a name handed over earlier, another typed into the box, Send never goes to the old one
MAIL.status, MAIL.err = nil, nil
MAIL.form = MAIL.blank()
MAIL.form.subject = "Hello"
GAME.sent = nil
ACT.mailedit("to"); TYPE("Carl"); handOver()
ACT.mailedit("to")
chk("Carl handed over, the To box opened again", MAIL.form.to == "Carl" and N.kbd == "mailto", N.kbd)
ACT.mailsend()
chk("Send with the box open again: no letter to Carl behind the player's back", GAME.sent == nil, GAME.sent and GAME.sent.to)
N.kbdClose()

-- 5. B (kbd off) on an unchanged box: the value stays, Send then works
ACT.mailedit("subject")
ACT.kbd("off")
chk("kbd off: the box goes, the value stays", N.kbd == nil and MAIL.form.to == "Carl")
chk("then Send goes", ACT.mailsend() == true and GAME.sent ~= nil and GAME.sent.to == "Carl", GAME.sent and GAME.sent.to)

chk("the version is i177 or later", tonumber(WowCompanion.interactIV:match("^i(%d+)")) >= 177, WowCompanion.interactIV)
return table.concat(out, "\n")

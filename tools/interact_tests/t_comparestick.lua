-- i208 (issue 759, a player on comparing rings: "should require the left joystick to scroll"; the user, 2026-09-30: "scroll up and down with
-- the dpad or control stick" while X is held): in an NPC window, X held on a comparable item, the LEFT stick is the comparison's and the
-- character stands; taken only from rest and given back only at rest, so the game never keeps a push it is not told the end of. The
-- handler's answer: true = the game's (walks), false = kept. The D-pad's steps go out as nav.td, which the sticks never count.
local out = {}
local function chk(n, c) out[#out + 1] = (c and "PASS " or "FAIL ") .. n end
local N, padPress, stick = __N, __padPress, __stick
N.holding = true; N.stale = nil; N.fight = nil; N.frameSeen = true
local function left(y) return stick(nil, "Left", 0, y, math.abs(y)) end
local function x(down) if down then N.tipCmp = true end; padPress("PAD3", down, "frame") end

N.tipCmp = false
chk("no X: the left stick walks", left(0.9) == true and left(0) == true)
N.tipCmp = true
x(true)
chk("X held on a comparable item", N.xHold == true)
chk("the left stick is the comparison's", left(0.9) == false and left(-0.9) == false)
chk("... its rest too", left(0) == false)
chk("the stick is not the D-pad's count", (N.td or 0) == 0)
padPress("PADDDOWN", true, "frame"); padPress("PADDDOWN", false, "frame")
padPress("PADDDOWN", true, "frame"); padPress("PADDDOWN", false, "frame")
padPress("PADDUP", true, "frame"); padPress("PADDUP", false, "frame")
chk("the D-pad's steps: two down, one up", N.td == 1)
x(false)
chk("X let go: no count", N.xHold == nil and N.td == 0)
chk("... the stick, at rest by then, walks at its first push", left(0.9) == true and left(0) == true)

-- X goes down while the character walks: the push stays the game's until the stick has rested
left(0.9)
x(true)
chk("walking as X goes down: still the game's", left(0.8) == true)
chk("... and its rest reaches the game", left(0) == true)
chk("... then it is the comparison's", left(0.9) == false)
-- X let go while the stick is pushed: kept until it rests, then the game's
x(false)
chk("X let go under a push: not handed over half way", left(0.7) == false)
left(0)
chk("... after its rest it walks", left(0.9) == true)
left(0)
x(true); x(false)
return table.concat(out, "\n")

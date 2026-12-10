"""HOME'S + LANDS IN THE SLOT'S CHOOSER (the user, 2026-12-08, on test 1609: "when adding a skill to it it opens the controller menu but
not the bind menu for that button?"), off-device: the app's real tap batches through the REAL TapPad cells and their 0.25 s repeat
guard, under the stubbed game (tools/test_controller_situations.py's boot).

    python tools/test_plus_chooser_spacing.py

The cause: the room's open (ControllerView.enterRoom) is ONE batch - the bar's settings (padtab 39 30, 39 2, 39 38 2), the room
(spells croom), WoW Defaults > Tap to cast (padtab 39 29), the slot (talents 14 + slot) - and the launcher taps ~20 ms apart. TapPad
drops a second press of the same cell within 0.25 s, so every padtab 39 after the first was lost: 29 ran raw (a Party mode pick) and
the room stayed on Out of combat with the cursor on button 5. The app's chooser waits for the bar's slot, so it never opened.
The fix (TapSpacing.ROWS holds the padtab row): no padtab cell twice within 400 ms, in a batch and across batches. Proven here:
  a the batch at the launcher's pace WITHOUT the spacing reproduces the bug (Out of combat, no chooser);
  b the same batch WITH TapSpacing's offsets lands on Tap to cast, slot 5; the chooser's batch (39 38 0 2) right behind it, after its
    lead, opens the add-on's chooser on slot 5; D-pad Right walks the chooser; A puts the pick on slot 5 (castbarack put s 5);
  c B instead backs out of the chooser (nothing put, the slot kept);
  d TapSpacing.kt lists the padtab row (PadMapModel.ROW_PADTAB) in its ROWS; no spied call.
Needs lupa. Exit code 1 on any failure."""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SIT = os.path.join(HERE, "test_controller_situations.py")
_src = open(SIT, encoding="utf-8").read()
_g = {"__file__": SIT, "__name__": "test_controller_situations_helpers"}
exec(compile(_src[:_src.index("# ================================================================ a.")], SIT, "exec"), _g)
boot, press, ctl, store, clean, docs = _g["boot"], _g["press"], _g["ctl"], _g["store"], _g["clean"], _g["docs"]
sctl = _g["sctl"]
ROOT = os.path.dirname(HERE)
KT = os.path.join(ROOT, "companion", "app", "src", "main", "java", "com", "jrees", "wowcompanion")
fails = 0
passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


REST = 0.020           # InputSink's rest after each click (the launcher's pace)
MIN = 0.400            # TapSpacing.MIN_MS
SPACED = {"padtab"}    # the rows TapSpacing spaces that this batch uses


def offsets(cells, spaced):
    """TapSpacing.offsets with gap 0 (seconds): a spaced row's cell repeated in the batch waits MIN after its last tap"""
    out, seen, t = [], {}, 0.0
    for cell in cells:
        if cell[0] in spaced and cell in seen and t - seen[cell] < MIN:
            t = seen[cell] + MIN
        if cell[0] in spaced:
            seen[cell] = t
        out.append(t)
    return out


def run(R, cells, spaced, last=None):
    """the batch as the launcher taps it: offsets + REST per tap, each through the real cell (its guard); the spaced cells' times kept
    in [last] for the next batch's lead (TapSpacing.lead)"""
    last = {} if last is None else last
    at = offsets(cells, spaced)
    lead = 0.0
    for i, cell in enumerate(cells):
        if cell[0] in spaced and cell in last:
            lead = max(lead, last[cell] + MIN - (R.eval('NOW') + at[i]))
    t0 = R.eval('NOW') + lead
    for i, (row, col) in enumerate(cells):
        R.execute('NOW = %f' % (t0 + at[i] + i * REST))
        if row == "talents":                                   # Talents.lua's row: columns 11-39 = WC.padTabTouch(col - 11)
            R.execute('WowCompanion.padTabTouch(%d)' % (col - 11))
        else:
            R.execute('local c = WowCompanion.pad.rows["%s"].cells[%d]; doClick(c, "LeftButton", true); '
                      'doClick(c, "LeftButton", false)' % (row, col))
        if row in spaced:
            last[(row, col)] = R.eval('NOW')
    R.execute('NOW = NOW + 0.05')
    return last


def open_batch(R, slot):
    croom = int(R.eval('WowCompanion.spellsWinCols.croom'))
    # the room's hold FIRST (the user on test 1636: "I taped on the controller menu and pressed right and it opened the home map"):
    # behind the spaced settings it came ~0.8 s after the touch, and the router's bare D-pad Right was Home's map meanwhile
    return [("spells", croom), ("padtab", 39), ("padtab", 30), ("padtab", 39), ("padtab", 2), ("padtab", 39), ("padtab", 38),
            ("padtab", 2), ("padtab", 39), ("padtab", 29), ("talents", 14 + slot)]


CHOOSE = [("padtab", 39), ("padtab", 38), ("padtab", 0), ("padtab", 2)]


def room():
    R = boot()
    R.execute('WowCompanion.castBar.put(1, "spell", 403)')
    return R


def ch(R):
    return ctl(R).get('chooser') or {}


# ================================================================ a. the bug, as 1609 tapped it
R = room()
run(R, open_batch(R, 5), set())
c = ctl(R)
check(c.get('view') != 'castbar',
      "a. (the bug) the batch unspaced: the repeated 39s fall in the guard, the room never reaches Tap to cast", (c.get('view'), c.get('pos')))

# ================================================================ b. spaced: the slot, its chooser, a pick
R = room()
last = run(R, open_batch(R, 5), SPACED)
c = ctl(R)
check(c.get('on') and c.get('view') == 'castbar' and c.get('pos') == 5,
      "b. spaced: the room on Tap to cast, slot 5", (c.get('on'), c.get('view'), c.get('pos')))
run(R, CHOOSE, SPACED, last)                                    # the app's echo: right behind (its lead keeps the guard clear)
c = ctl(R)
check(c.get('chooser') is not None and c.get('pos') == 5 and c.get('view') == 'castbar' and c.get('note') == 'chooser',
      "b. the chooser's batch right behind opens the add-on's chooser on slot 5", (c.get('chooser'), c.get('note')))
press(R, "PADDRIGHT")
check(ch(R).get('row') == 2 and ctl(R).get('pos') == 5, "b. D-pad Right walks the chooser (not the bar)", ch(R))
press(R, "PADDLEFT")
row = R.eval('(function() local r = WowCompanion.padTabCtl.chooserRows(); return r[1] and r[1].id end)()')
R.execute('SENT = {}')
press(R, "PAD1")
acks = docs(R, 'castbarack')
check(store(R).get(5) == ('spell', row) and any(a.get('op') == 'put' and a.get('ok') and a.get('s') == 5 for a in acks),
      "b. A puts the pick on slot 5, and the add-on says so (castbarack put s 5: Home comes back)", (store(R), acks))
clean(R, "b")

# ================================================================ c. B backs out
R = room()
last = run(R, open_batch(R, 3), SPACED)
run(R, CHOOSE, SPACED, last)
check(ctl(R).get('chooser') is not None, "c. the chooser open on slot 3", ctl(R).get('chooser'))
press(R, "PAD2")
c = ctl(R)
check(c.get('chooser') is None and c.get('pos') == 3 and c.get('view') == 'castbar' and store(R).get(3) is None,
      "c. B backs out: nothing put, the slot kept", (c.get('chooser'), c.get('pos'), store(R)))
clean(R, "c")

# ================================================================ e. the room holds with the open's first tap (test 1636)
R = room()
batch = open_batch(R, 5)
last = run(R, batch[:1], SPACED)
s = sctl(R)
# (this stub has no capture, so Book says "croom-nopad": the take itself is Interact's; what is proven is that the croom tap alone
# opens the room - nothing in front of it is needed)
check(s.get('croom') and s.get('note') in ('croom', 'croom-nopad'),
      "e. the first tap alone: the Controller room's take runs (no settings needed first)", s)
run(R, batch[1:], SPACED, last)
c = ctl(R)
check(c.get('on') and c.get('view') == 'castbar' and c.get('pos') == 5 and sctl(R).get('croom'),
      "e. the settings after the hold still land, then Tap to cast slot 5", (c.get('on'), c.get('view'), c.get('pos')))
check(R.eval('WowCompanionSpellsDB.castBarTab') is True,
      "e. the bar's setting (padtab 39 30) was taken after the hold")
clean(R, "e")

# ================================================================ d. the app spaces the padtab row
ts = open(os.path.join(KT, "TapSpacing.kt"), encoding="utf-8").read()
rows = re.search(r"val ROWS: Set<String> = setOf\((.*?)\)\n", ts, re.S)
check(rows is not None and "PadMapModel.ROW_PADTAB" in rows.group(1), "d. TapSpacing.ROWS holds the padtab row")
pm = open(os.path.join(KT, "PadMapModel.kt"), encoding="utf-8").read()
check('const val ROW_PADTAB = "padtab"' in pm, "d. ROW_PADTAB is the padtab row")

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

"""A FINGER'S BIND OPENS THE CONTROLLER'S CHOOSER (the user, 2026-12-07: "when opening controller binds, and selecting bind, the D pad
seems to not move over to the side of the window to move around the binds selection, instead moving on the left side basically
closing the binding. I noticed when trying to apply a tap to cast bind."; PadTabCtl p69, Book b102), off-device: the REAL add-on files
under the stubbed game (tools/test_controller_situations.py's boot).

    python tools/test_bind_touch_chooser.py

The bug: a finger on Bind (and Home's + on an empty tap-to-cast slot) opened a chooser in the app only. The add-on's cursor stayed on
the buttons, so the D-pad walked the left page and its echo closed the app's chooser. Now the app sends the fourth page's code 2
(padtab 39, 38, 0, 2) and the add-on opens ITS chooser on the cursor's button, exactly as A does there. Proven here:
  a Out of combat's controller: the code opens the chooser on the cursor's button; Right / Down walk the chooser (the cursor's
    button, the tab and the focus stay); B closes it (nothing put); A on a row puts it on that button;
  b a Tap to cast slot (padtab 39 then 29, the slot picked): the same; A puts the pick on that slot of the bar;
  c nothing opens with a chooser, a box or a carry up, with the room not held, in a fight (refused, said), or on a bar that is Off
    (no "Turn on" count: a touch code never flips a setting);
  d the tags: PadTabCtl p69, Book b102; no spied call.
Needs lupa. Exit code 1 on any failure."""
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
SIT = os.path.join(HERE, "test_controller_situations.py")
_src = open(SIT, encoding="utf-8").read()
_g = {"__file__": SIT, "__name__": "test_controller_situations_helpers"}
exec(compile(_src[:_src.index("# ================================================================ a.")], SIT, "exec"), _g)
boot, padtab, press, ctl, store, clean, SRC = (_g["boot"], _g["padtab"], _g["press"], _g["ctl"], _g["store"], _g["clean"],
                                               _g["SRC"])
fails = 0
passes = 0


def check(ok, name, got=''):
    global fails, passes
    print(('PASS ' if ok else 'FAIL ') + name + ((' -> ' + str(got)) if got != '' else ''))
    if ok:
        passes += 1
    else:
        fails += 1


CHOOSE = (39, 38, 0, 2)                                         # the fourth page's code 2: the chooser on the cursor's button


def room():
    R = boot()
    padtab(R, 39, 30, 39, 2)                                     # the bar on, Show in combat on (the app's room open)
    R.execute('WowCompanion.castBar.put(1, "spell", 403)')
    R.execute('WowCompanion.padTabCtl.enter("tabs")')
    return R


def ch(R):
    return ctl(R).get('chooser') or {}


# ================================================================ a. Out of combat's controller
R = room()
press(R, "PADDDOWN", "PADDDOWN", "PADDDOWN")                  # Out of combat's buttons
R.execute('WowCompanion.padTabCtl.touchPos(4)')               # a finger's pick (the button the app shows)
before = ctl(R)
padtab(R, *CHOOSE)
c = ctl(R)
check(c.get('chooser') is not None and c.get('pos') == 4 and c.get('note') == 'chooser',
      "a. the code opens the CONTROLLER's chooser on the cursor's button", (c.get('chooser'), c.get('pos'), c.get('note')))
press(R, "PADDRIGHT")
c = ctl(R)
check(ch(R).get('row') == 2 and c.get('pos') == 4 and c.get('view') == before.get('view'),
      "a. D-pad Right walks the chooser (its second cell), not the left page", (ch(R), c.get('pos'), c.get('view')))
press(R, "PADDDOWN")
check(ctl(R).get('chooser') is not None and ctl(R).get('pos') == 4, "a. Down: still in the chooser, the button kept", ch(R))
press(R, "PAD2")
c = ctl(R)
check(c.get('chooser') is None and c.get('pos') == 4 and c.get('focus') == 'buttons' and c.get('note') == 'chooser-closed',
      "a. B backs out of the chooser (the button and the focus kept)", (c.get('chooser'), c.get('pos'), c.get('focus'), c.get('note')))
padtab(R, *CHOOSE)
press(R, "PADDRIGHT", "PADDLEFT")                             # back on the first cell
row = R.eval('(function() local r = WowCompanion.padTabCtl.chooserRows(); return r[1] and r[1].id end)()')
press(R, "PAD1")
c = ctl(R)
check(c.get('chooser') is None and c.get('note') == 'put' and c.get('pos') == 4,
      "a. A on a row puts it on that button (the room's ONE put, as A always did)", (c.get('note'), c.get('pos'), row))

# ================================================================ b. a Tap to cast slot
R = room()
padtab(R, 39, 29)                                             # Out of combat's bar by touch
R.execute('WowCompanion.padTabCtl.touchPos(3)')               # slot 3 (empty)
check(ctl(R).get('view') == 'castbar' and ctl(R).get('pos') == 3, "b. the bar's slot 3 picked", (ctl(R).get('view'), ctl(R).get('pos')))
padtab(R, *CHOOSE)
check(ctl(R).get('chooser') is not None, "b. the code opens the chooser on the bar's slot", ctl(R).get('chooser'))
press(R, "PADDRIGHT")
c = ctl(R)
check(ch(R).get('row') == 2 and c.get('pos') == 3 and c.get('view') == 'castbar',
      "b. D-pad Right walks the chooser (not the bar's slots)", (ch(R), c.get('pos'), c.get('view')))
press(R, "PADDLEFT")
row = R.eval('(function() local r = WowCompanion.padTabCtl.chooserRows(); return r[1] and r[1].id end)()')
press(R, "PAD1")
check(store(R).get(3) == ('spell', row) and ctl(R).get('chooser') is None, "b. A puts the pick on slot 3 of the bar", (store(R), row))
padtab(R, *CHOOSE)
press(R, "PAD2")
check(ctl(R).get('chooser') is None and ctl(R).get('pos') == 3 and ctl(R).get('view') == 'castbar',
      "b. B backs out (the slot kept)", (ctl(R).get('chooser'), ctl(R).get('pos')))
clean(R, "b")

# ================================================================ c. nothing opens
R = room()
press(R, "PADDDOWN", "PADDDOWN", "PADDDOWN")
R.execute('WowCompanion.padTabCtl.touchPos(4)')
padtab(R, *CHOOSE)
press(R, "PADDRIGHT")
row = ch(R).get('row')
padtab(R, *CHOOSE)
check(ch(R).get('row') == row, "c. a chooser already open: the code changes nothing", ch(R))
press(R, "PAD2")
R.execute('WowCompanion.padTabCtl.state().carry = { set = 1, pos = 4 }')     # a carry up (X on a set button)
check(R.eval('WowCompanion.padTabCtl.state().carry ~= nil'), "c. (a carry up)")
padtab(R, *CHOOSE)
check(ctl(R).get('chooser') is None, "c. a carry up: nothing opens", ctl(R).get('chooser'))
R = room()
R.execute('WowCompanion.padTabCtl.leave()')
padtab(R, *CHOOSE)
check(ctl(R).get('chooser') is None, "c. the room not held: nothing opens", ctl(R).get('chooser'))
R = room()
press(R, "PADDDOWN", "PADDDOWN", "PADDDOWN")
R.execute('WowCompanion.padTabCtl.touchPos(4)')
R.execute('COMBAT = true')
r0 = R.eval('REFN')
padtab(R, *CHOOSE)
check(ctl(R).get('chooser') is None and R.eval('REFN') > r0, "c. in a fight: refused and said, nothing opens",
      (ctl(R).get('chooser'), R.eval('REFN') - r0))
R.execute('COMBAT = false')
R = room()
padtab(R, 39, 31)                                             # the bar Off (the app's setting)
padtab(R, 39, 29)
R.execute('WowCompanion.padTabCtl.touchPos(2)')
n = ctl(R).get('cbon')
padtab(R, *CHOOSE)
check(ctl(R).get('chooser') is None and ctl(R).get('cbon') == n, "c. the bar Off: nothing opens and no Turn on is counted",
      (ctl(R).get('chooser'), n, ctl(R).get('cbon')))

# ================================================================ d. the tags
check('local CV = "p69"' in SRC["padtabctl"] and "p69 A FINGER'S BIND" in SRC["padtabctl"], "d. PadTabCtl p69 and its note")
check('local BV = "b102"' in SRC["book"] and "b102 A FINGER'S BIND" in SRC["book"], "d. Book b102 and its note")

print("\n%d passed, %d failed" % (passes, fails))
sys.exit(1 if fails else 0)

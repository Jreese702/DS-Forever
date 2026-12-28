package com.jrees.wowcompanion

import android.view.KeyEvent as K
import com.jrees.wowcompanion.HardKeys.Act
import org.junit.Assert.assertEquals
import org.junit.Test

/** Issue 766: a connected keyboard and the Chat room (HardKeys): who gets which key */
class HardKeysTest {
    private val h = HardKeys()
    private fun down(c: Int, ch: Char? = null, open: Boolean = true, typing: Boolean = false, shift: Boolean = false, ctrl: Boolean = false, rep: Int = 0) =
        h.key(c, true, rep, ch?.code ?: 0, shift, ctrl, open, typing)
    private fun up(c: Int, open: Boolean = true, typing: Boolean = false) = h.key(c, false, 0, 0, false, false, open, typing)

    @Test fun withTheRoomClosedEveryKeyIsTheGames() {
        for (c in listOf(K.KEYCODE_W, K.KEYCODE_ENTER, K.KEYCODE_ESCAPE, K.KEYCODE_DEL)) {
            assertEquals(Act.GAME, down(c, open = false)); assertEquals(Act.GAME, up(c, open = false))
        }
    }

    @Test fun enterStartsEnterSendsAsInTheGame() {
        assertEquals("movement stays the game's", Act.GAME, down(K.KEYCODE_W, 'w'))
        assertEquals(Act.START, down(K.KEYCODE_ENTER, '\n'))
        assertEquals("its release is not the game's", Act.NOTHING, up(K.KEYCODE_ENTER, typing = true))
        assertEquals(Act.CHAR, down(K.KEYCODE_H, 'h', typing = true))
        assertEquals("a slash too", Act.CHAR, down(K.KEYCODE_SLASH, '/', typing = true))
        assertEquals(Act.SEND, down(K.KEYCODE_ENTER, '\n', typing = true))
        assertEquals(Act.NOTHING, up(K.KEYCODE_ENTER))
    }

    @Test fun aKeyHeldBeforeTheWritingComesUpInTheGame() {
        assertEquals(Act.GAME, down(K.KEYCODE_W, 'w'))
        assertEquals(Act.START, down(K.KEYCODE_ENTER, '\n'))
        assertEquals("its repeats are no letters", Act.GAME, down(K.KEYCODE_W, 'w', typing = true, rep = 3))
        assertEquals("nothing sticks down", Act.GAME, up(K.KEYCODE_W, typing = true))
    }

    @Test fun escStopsAndNeverOpensTheGamesMenu() {
        assertEquals(Act.STOP, down(K.KEYCODE_ESCAPE, typing = true))
        assertEquals("its release, the writing over", Act.NOTHING, up(K.KEYCODE_ESCAPE))
        assertEquals("the next Esc is the game's", Act.GAME, down(K.KEYCODE_ESCAPE))
        assertEquals(Act.GAME, up(K.KEYCODE_ESCAPE))
    }

    @Test fun aLetterPressedInTheRoomNeverReachesTheGameWhenTheRoomCloses() {
        assertEquals(Act.CHAR, down(K.KEYCODE_B, 'b', typing = true))
        assertEquals(Act.NOTHING, down(K.KEYCODE_B, 'b', open = false, rep = 2))
        assertEquals(Act.NOTHING, up(K.KEYCODE_B, open = false))
        assertEquals(Act.GAME, down(K.KEYCODE_B, 'b', open = false))
    }

    @Test fun shortcutsAreNoLettersAndNotTheGamesPlainKeys() {
        assertEquals(Act.NOTHING, down(K.KEYCODE_CTRL_LEFT, typing = true))
        assertEquals(Act.NOTHING, down(K.KEYCODE_C, 'c', typing = true, ctrl = true))
        assertEquals(Act.NOTHING, down(K.KEYCODE_F1, typing = true))
        assertEquals("volume stays Android's", Act.GAME, down(K.KEYCODE_VOLUME_UP, typing = true))
    }

    @Test fun editingKeysAndTheirRepeats() {
        assertEquals(Act.BACK, down(K.KEYCODE_DEL, typing = true)); assertEquals(Act.BACK, down(K.KEYCODE_DEL, typing = true, rep = 5))
        assertEquals(Act.CHAR, down(K.KEYCODE_O, 'o', typing = true)); assertEquals(Act.CHAR, down(K.KEYCODE_O, 'o', typing = true, rep = 1))
        assertEquals(Act.LEFT, down(K.KEYCODE_DPAD_LEFT, typing = true)); assertEquals(Act.HOME, down(K.KEYCODE_MOVE_HOME, typing = true))
        assertEquals(Act.NEXT, down(K.KEYCODE_TAB, '\t', typing = true)); assertEquals(Act.PREV, down(K.KEYCODE_TAB, '\t', typing = true, shift = true))
        assertEquals("a held Enter sends once", Act.SEND, down(K.KEYCODE_ENTER, typing = true))
        assertEquals(Act.NOTHING, down(K.KEYCODE_ENTER, typing = true, rep = 1))
    }
}

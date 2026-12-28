package com.jrees.wowcompanion

import android.view.InputDevice
import android.view.KeyEvent

/**
 * A REAL KEYBOARD connected to the handheld (issue 766, a player's words: "when I try to open the chat room in the bottom screen, the
 * keyboard acts as if the chat is not open"): while the Chat room shows, Enter starts a message there, as in the game; then every key is
 * the message's: Enter sends, Esc stops (what is written stays), Tab / Shift+Tab the chat, the arrows move the caret. While nothing is
 * being written every key but Enter is the game's (its movement keys), and with the room closed all of them are.
 *
 * WHO GOT A KEY'S DOWN GETS ITS UP, whatever opened or closed in between: a movement key held when Enter was pressed still comes up in the
 * game, and the Esc that stopped the writing never opens the game's menu with its release. Pure (HardKeysTest).
 */
class HardKeys {
    enum class Act { GAME, NOTHING, START, SEND, STOP, BACK, DELETE, LEFT, RIGHT, HOME, END, NEXT, PREV, CHAR }

    private val ours = HashSet<Int>()

    /** [char] = the key's character (0 = none); [open] = the Chat room can take a message now; [typing] = one is being written */
    fun key(code: Int, down: Boolean, repeat: Int, char: Int, shift: Boolean, ctrlOrMeta: Boolean, open: Boolean, typing: Boolean): Act {
        if (!down) return if (ours.remove(code)) Act.NOTHING else Act.GAME
        if (repeat > 0) {
            if (code !in ours) return Act.GAME
            val a = if (open && typing) typed(code, char, shift, ctrlOrMeta) else Act.NOTHING
            return if (a == Act.CHAR || a in REPEATS) a else Act.NOTHING
        }
        val a = when {
            !open || code in SYSTEM -> Act.GAME
            typing -> typed(code, char, shift, ctrlOrMeta)
            enter(code) && !shift && !ctrlOrMeta -> Act.START
            else -> Act.GAME
        }
        if (a == Act.GAME) ours.remove(code) else ours.add(code)
        return a
    }

    private fun typed(code: Int, char: Int, shift: Boolean, ctrlOrMeta: Boolean): Act = when {
        enter(code) -> Act.SEND
        code == KeyEvent.KEYCODE_ESCAPE -> Act.STOP
        code == KeyEvent.KEYCODE_DEL -> Act.BACK
        code == KeyEvent.KEYCODE_FORWARD_DEL -> Act.DELETE
        code == KeyEvent.KEYCODE_DPAD_LEFT -> Act.LEFT
        code == KeyEvent.KEYCODE_DPAD_RIGHT -> Act.RIGHT
        code == KeyEvent.KEYCODE_MOVE_HOME -> Act.HOME
        code == KeyEvent.KEYCODE_MOVE_END -> Act.END
        code == KeyEvent.KEYCODE_TAB -> if (shift) Act.PREV else Act.NEXT
        ctrlOrMeta || char == 0 -> Act.NOTHING          // a shortcut is not a letter, and never the game's plain key either
        else -> Act.CHAR
    }

    companion object {
        private val REPEATS = setOf(Act.BACK, Act.DELETE, Act.LEFT, Act.RIGHT)
        /** Android's own keys: never the message's */
        private val SYSTEM = setOf(KeyEvent.KEYCODE_BACK, KeyEvent.KEYCODE_HOME, KeyEvent.KEYCODE_POWER, KeyEvent.KEYCODE_SLEEP,
            KeyEvent.KEYCODE_WAKEUP, KeyEvent.KEYCODE_APP_SWITCH, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN,
            KeyEvent.KEYCODE_VOLUME_MUTE, KeyEvent.KEYCODE_BRIGHTNESS_UP, KeyEvent.KEYCODE_BRIGHTNESS_DOWN,
            KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT, KeyEvent.KEYCODE_MEDIA_PREVIOUS, KeyEvent.KEYCODE_SYSRQ)

        private fun enter(code: Int) = code == KeyEvent.KEYCODE_ENTER || code == KeyEvent.KEYCODE_NUMPAD_ENTER

        /** a full keyboard someone connected: never a controller, a virtual device or a device's few built-in buttons */
        fun real(d: InputDevice?): Boolean = d != null && !d.isVirtual && d.keyboardType == InputDevice.KEYBOARD_TYPE_ALPHABETIC &&
            !d.supportsSource(InputDevice.SOURCE_GAMEPAD) && !d.supportsSource(InputDevice.SOURCE_JOYSTICK)
    }
}

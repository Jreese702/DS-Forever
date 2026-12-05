package com.winlator.xserver

import android.view.InputDevice
import android.view.KeyEvent
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Upstream WoW Forever 85f5d19 (their issue 99), ported 2026-12-05: an MMO mouse's side buttons come from an external
 * non-alphabetic keyboard device and reach the game as keys. DS Forever's guard: the built-in pad (or any controller) never does.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class ExternalKeySourceTest {
    private val keys = InputDevice.SOURCE_KEYBOARD
    private val mouse = InputDevice.SOURCE_MOUSE

    @Test fun anMmoMouseKeypadIsAKeySource() {
        assertTrue(Keyboard.isExternalKeySource(keys, false, true))
        assertTrue("a mouse with a keyboard node", Keyboard.isExternalKeySource(keys or mouse, false, true))
        assertTrue("keyboards often add the D-pad source", Keyboard.isExternalKeySource(keys or InputDevice.SOURCE_DPAD, false, true))
    }

    @Test fun builtInAndVirtualDevicesAreNot() {
        assertFalse("built in (the Thor's / Duo's own keys)", Keyboard.isExternalKeySource(keys, false, false))
        assertFalse("virtual (injected keys)", Keyboard.isExternalKeySource(keys, true, true))
        assertFalse("no keyboard source", Keyboard.isExternalKeySource(mouse, false, true))
    }

    @Test fun anyControllerSourceIsRefused() {
        val pad = keys or InputDevice.SOURCE_GAMEPAD
        assertFalse(Keyboard.isExternalKeySource(pad, false, true))
        assertFalse(Keyboard.isExternalKeySource(keys or InputDevice.SOURCE_JOYSTICK, false, true))
        assertFalse(Keyboard.isExternalKeySource(pad or InputDevice.SOURCE_JOYSTICK or InputDevice.SOURCE_DPAD, false, true))
    }

    @Test fun padButtonsAndTheDpadNeverPassAsKeys() {
        for (k in listOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_START,
                KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_CENTER)) {
            assertFalse(KeyEvent.keyCodeToString(k), Keyboard.isExternalKeyCode(k))
        }
        for (k in listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_F5)) {
            assertTrue(KeyEvent.keyCodeToString(k), Keyboard.isExternalKeyCode(k))
        }
    }

    @Test fun noEventOrNoDeviceIsNot() {
        assertFalse(Keyboard.isExternalKey(null))
        assertFalse(Keyboard.isExternalKeySource(null))
    }
}

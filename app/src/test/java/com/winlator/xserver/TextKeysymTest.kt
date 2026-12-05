package com.winlator.xserver

import org.junit.Assert.assertEquals
import org.junit.Test

/** upstream 634d1e9 (v2.4.6, issue 43): the on-screen keyboard's characters with no US key reach the game as Unicode keysyms */
class TextKeysymTest {
    @Test fun latin1CharactersKeepTheirCodePoint() {
        assertEquals('a'.code, TextKeysym.of('a'.code))
        assertEquals(0xe9, TextKeysym.of(0xe9)) // é
    }

    @Test fun otherCharactersUseUnicodeKeysyms() {
        assertEquals(0x01000444, TextKeysym.of('ф'.code))
        assertEquals(0x0100041f, TextKeysym.of('П'.code))
        assertEquals(0x0101f600, TextKeysym.of(0x1f600))
    }

    @Test fun theRoutes() {
        assertEquals(TextKeysym.Route.KEY, TextKeysym.route('a'.code, true))
        assertEquals(TextKeysym.Route.TEXT, TextKeysym.route('ж'.code, false))
        assertEquals(TextKeysym.Route.TEXT, TextKeysym.route(0x1f600, false))
        assertEquals(TextKeysym.Route.SKIP, TextKeysym.route(0x07, false))
        assertEquals(TextKeysym.Route.SKIP, TextKeysym.route(0xd800, false))
    }

    @Test fun theTextKeyIsNoPhysicalKeys() {
        assertEquals(93, XKeycode.KEY_TEXT.id.toInt())
        assertEquals(1, XKeycode.values().count { it.id.toInt() == 93 })
    }
}

package com.winlator.xserver

/**
 * ON-SCREEN KEYBOARD CHARACTERS WITH NO US KEY (upstream WoW Forever for Android 634d1e9, v2.4.6, issue 43): Cyrillic and others were
 * dropped (no Android keycode). They now go to Wine as X keysyms through [XKeycode.KEY_TEXT] (93, no physical key's), so the real
 * keys keep their keysyms and Wine keeps their virtual keys (WASD and key bindings unchanged). Pure.
 */
object TextKeysym {
    enum class Route { KEY, TEXT, SKIP }

    /** the X keysym for [codePoint]: Latin-1's printable characters are their own keysym, every other character its Unicode keysym */
    @JvmStatic
    fun of(codePoint: Int): Int =
        if (codePoint in 0x20..0x7e || codePoint in 0xa0..0xff) codePoint else 0x01000000 or codePoint

    /** how [codePoint] is typed: its US key when it has one ([hasKey]), else as text, but never a control character */
    @JvmStatic
    fun route(codePoint: Int, hasKey: Boolean): Route = when {
        hasKey -> Route.KEY
        Character.isISOControl(codePoint) || !Character.isValidCodePoint(codePoint) || Character.getType(codePoint) == Character.SURROGATE.toInt() -> Route.SKIP
        else -> Route.TEXT
    }
}

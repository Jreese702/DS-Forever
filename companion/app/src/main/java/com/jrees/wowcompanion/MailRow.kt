package com.jrees.wowcompanion

/**
 * THE MAILBOX'S LETTERS, PRESSED BY A FINGER (Interact i180; the user's pick after i179's "The mailbox open all button stays gray":
 * "Yes, fix the letters"). Each letter had its own ibuy cell: right after a busy auction house every ibuy column was resting (the AH's
 * 40 results, TapPad's 30 s rest), so the strip's Open drew grey, and letters 41-50 (the add-on lists 50, a row has 40 columns) never had
 * one. Now the add-on keeps TWO isell cells for the whole session, `act.rowLo` ("mailrow lo", letters 1..40) and `act.rowHi`
 * ("mailrow hi", letters 41..80), and a press names its letter through the iqty count cell just before (column k-1 = k; the hi cell adds
 * 40), the i174 AH listings' way. A letter that still carries its own cell (an older add-on) is pressed on it, as before. Pure.
 */
object MailRow {
    const val LO = "mailrow lo"
    const val HI = "mailrow hi"
    /** the iqty row's counts (Interact QTY_MAX) */
    const val MOST = AhList.MOST

    /** the cell letter [i] is pressed through: its own, else the low / high letter cell; -1 = none */
    fun cell(own: Int, lo: Int, hi: Int, i: Int): Int = when {
        own >= 0 -> own
        i in 1..MOST && lo >= 0 -> lo
        i in MOST + 1..2 * MOST && hi >= 0 -> hi
        else -> -1
    }

    /** a press on letter [cmd] ("mail <i>"): on its own cell, else on lo / hi with its number; null = not a letter or no cell */
    fun press(cmd: String, own: Int, lo: Int, hi: Int): AhList.Press? {
        if (!cmd.startsWith("mail ")) return null
        if (own >= 0) return AhList.Press(cmd, own, 0)
        val i = cmd.substringAfter(' ').trim().toIntOrNull() ?: return null
        return when {
            i in 1..MOST && lo >= 0 -> AhList.Press(LO, lo, i)
            i in MOST + 1..2 * MOST && hi >= 0 -> AhList.Press(HI, hi, i - MOST)
            else -> null
        }
    }

    /**
     * Issue 782 (Interact i212): the press that lists only the letters with letter [i]'s item, its number first; [on] = one item's letters
     * are on show: the press shows every letter again (any number). Null = no cell for it (an older add-on, or a letter past the first 80)
     */
    fun only(act: org.json.JSONObject?, i: Int, on: Boolean): AhList.Press? {
        val lo = act?.optInt("only", -1) ?: -1; val hi = act?.optInt("onlyHi", -1) ?: -1
        return when {
            lo >= 0 && on -> AhList.Press("mailonly pick", lo, 1)
            i in 1..MOST && lo >= 0 -> AhList.Press("mailonly pick", lo, i)
            i in MOST + 1..2 * MOST && hi >= 0 -> AhList.Press("mailonly hi", hi, i - MOST)
            else -> null
        }
    }

    /** whether the command waiting for the game's answer is a press on letter [cmd] */
    fun waiting(pending: String?, cmd: String?): Boolean =
        pending != null && cmd != null && (pending == cmd || ((pending == LO || pending == HI) && cmd.startsWith("mail ")))
}

package com.jrees.wowcompanion

/** which of Interact's four tap rows a command's cell is on (the add-on's assignSlots asks each command's cell on that row). Pure. */
object InteractRows {
    fun of(cmd: String): String = when (cmd.substringBefore(' ')) {
        "opt", "take", "turnin", "pick", "trhead", "ahcat", "ahsfold" -> "ipick"
        "qfdel" -> "ipick"                                 // Interact i176: a quest log full row's abandon (a finger's 1 s hold)
        "buy", "train", "pet", "mail", "ahres", "ahrow", "taxi", "bkdo", "loot" -> "ibuy"
        "sell", "mailtake", "mailmoney", "mailall", "bkpick", "bkput", "lootdelc", "lootdelr", "maildetach", "ahsitem", "ahfav", "ahdo", "ahpick" -> "isell"
        // Interact i171: the AH Sell form's 14 cells live on isell (iact ran out of columns: the confirm's Post and Reset drew grey)
        "ahsqty", "ahsedit", "ahsdur", "ahsbo", "ahspost" -> "isell"
        // Interact i179: the mailbox's tabs and Open All are reserved on isell for the session (right after a busy AH every iact column
        // was taken or resting: the user's "The mailbox open all button stays gray")
        "mailtab", "mailopenall" -> "isell"
        // Interact i212 (issue 782): one item's mail; letters 41-50 on the other row
        "mailonly" -> if (cmd == "mailonly hi") "ipick" else "isell"
        "bklook" -> "ipick"                                // Interact i212 (issue 781): a finger's bank slot, its description
        // Interact i180: the letters' two shared cells (a letter's number by the iqty cell first: MailRow)
        "mailrow" -> "isell"
        // Interact i189 (fix/hold-delete-anim): Make Space's fire-at-fill switch, tapped by a TEST build only (MakeSpaceFill)
        "lootfill" -> "isell"
        "lookbag", "ahfilter", "look" -> "ipick"
        "mertab" -> "ipick"                                // Interact i204 (issue 748): a finger's vendor tab
        "tradein" -> "ibuy"
        "tradeout", "tradepick" -> "isell"
        "mailattach", "ahcancel" -> "ibuy"
        SpokenAloud.PAGE -> SpokenAloud.ROW                // Read aloud on the NPC's page: Quests' pfocus column (Interact i207)
        else -> "iact"
    }

    /** Interact i209 (issue 763): a bag item whose cell is on a second row (`xr` the row, `xc` its column): null = none, or not a row we know */
    fun second(b: org.json.JSONObject): Pair<String, Int>? {
        val row = b.optString("xr", ""); val col = b.optInt("xc", -1)
        return if ((row == "ipick" || row == "isell") && col in 0..39) row to col else null
    }
}

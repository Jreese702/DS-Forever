package com.jrees.wowcompanion

import kotlin.math.min

/**
 * THE QUESTS ROOM'S CONTROLLER. Pure Kotlin, so tools/quests_test drives it.
 *
 * ONE SELECTOR: the cursor IS the selection, and the details follow it. Selecting a quest does NOT focus it (the user, RC3
 * 2026-10-09: "I don't like the auto focus in the quests menu, bring back the more button and move focus and share to that
 * menu"; the 2026-10-01 rule "the quest I leave the selection on is focused" is gone). THE BUTTONS (the user, RC4: "Y more with
 * abandon inside, Track/ untrack set to A"): on the list the D-pad's up / down choose the quest; A = Track / Untrack, Y = MORE (a
 * menu: Focus / Remove Focus, Share Quest, Abandon Quest -- its confirm bar next), X = Read aloud / Stop while the quest has a
 * recording in Spoken ([SpokenAloud], the owner 2026-12-23), else nothing, B = Home. IN THE MORE MENU up / down
 * move its highlight, A chooses the row, B closes the menu; X / Y do nothing (the user dislikes other buttons' glyphs while a
 * menu is open). On the Abandon confirm bar (UI Art's v5: Cancel with the B glyph, Abandon with the A glyph) A abandons and B
 * cancels. The cursor is shown from the moment the room holds the controller ([show]).
 * pg1 (the user, 2026-11-16: "if Polestar is active it should have its own tab at the top of the quests tab"): with the Polestar tab
 * shown ([key]'s tabs), Up from the first quest lands on the tab row ([Do.ToTabs]); the room ([QuestsView]) moves between the tabs.
 * q63 THE REWARDS (the user, 2026-11-17: "The quests don't show rewards at all anywhere"): Right on the list steps into the selected
 * quest's rewards ([Do.Reward] 0: the first item; its tooltip shows); up / down move along them, Left or B step back to the list
 * ([Do.Reward] -1); A / X / Y do nothing there (no other button's glyph shows while the cursor is on a reward).
 */
class QuestCursor {
    /** what the room must do for a press */
    sealed class Do {
        object Nothing : Do()
        data class Select(val id: Int) : Do()
        /** Y: open the More menu */
        object More : Do()
        /** A: Track / Untrack */
        object Track : Do()
        /** X: Read aloud / Stop ([SpokenAloud]) */
        object Read : Do()
        /** the confirm bar's answers */
        object Cancel : Do()
        object ConfirmAbandon : Do()
        object Leave : Do()
        /** the More menu: its highlight moved to row [i] / A on row [i] / B closes it */
        data class MenuMove(val i: Int) : Do()
        data class MenuPick(val i: Int) : Do()
        object MenuClose : Do()
        /** pg1: Up from the first quest onto the tab row ([Quests] [Polestar]; only while the Polestar tab shows) */
        object ToTabs : Do()
        /** q63: the cursor onto reward [i] of the selected quest (-1: back to the list) */
        data class Reward(val i: Int) : Do()
    }

    /** the cursor is drawn (the room holds the controller) */
    var shown = false
        private set

    fun show() { shown = true }

    /** the room was left, or the controller went away */
    fun reset() { shown = false }

    /** DIRECTPAD: the keys that REPEAT while held (the list's and the menu's up / down); every other key acts once per press */
    fun repeats(k: String): Boolean = k in REPEAT_KEYS

    /**
     * One press [k] (PADDUP / PADDDOWN / PADDLEFT / PADDRIGHT on the press; PAD1 = A, PAD2 = B, PAD3 = X, PAD4 = Y on the
     * release). [ids] = the list in order, [selected] = the quest the details show, [confirm] = the Abandon confirm bar is open,
     * [menu] = the More menu's highlighted row (-1: closed), [menuRows] = its number of rows. q63: [reward] = the reward the cursor is
     * on (-1: the list), [rewards] = how many rewards the selected quest has for the cursor ([QuestRewards.pieces]). [read] = its
     * Read aloud button is there.
     */
    fun key(k: String, ids: List<Int>, selected: Int, confirm: Boolean, menu: Int = -1, menuRows: Int = 0, tabs: Boolean = false,
            reward: Int = -1, rewards: Int = 0, read: Boolean = false): Do {
        if (confirm) return when (k) {
            "PAD1" -> Do.ConfirmAbandon
            "PAD2" -> Do.Cancel
            else -> Do.Nothing
        }
        if (menu >= 0) return when (k) {
            "PADDUP", "PADDDOWN" -> {
                if (menuRows <= 0) return Do.Nothing
                val j = (menu + if (k == "PADDUP") -1 else 1).coerceIn(0, menuRows - 1)
                if (j != menu) Do.MenuMove(j) else Do.Nothing
            }
            "PAD1" -> if (menu < menuRows) Do.MenuPick(menu) else Do.Nothing
            "PAD2" -> Do.MenuClose
            else -> Do.Nothing
        }
        if (reward >= 0) return when (k) {
            "PADDUP" -> if (reward > 0 && rewards > 0) Do.Reward(min(reward, rewards) - 1) else Do.Nothing
            "PADDDOWN" -> if (reward < rewards - 1) Do.Reward(reward + 1) else Do.Nothing
            "PADDLEFT", "PAD2" -> Do.Reward(-1)
            else -> Do.Nothing
        }
        return when (k) {
            "PADDUP", "PADDDOWN" -> {
                if (tabs && k == "PADDUP" && (ids.isEmpty() || ids.indexOf(selected) <= 0)) return Do.ToTabs
                if (ids.isEmpty()) return Do.Nothing
                val i = ids.indexOf(selected)
                val j = if (i < 0) 0 else (i + if (k == "PADDUP") -1 else 1).coerceIn(0, ids.size - 1)
                if (ids[j] != selected) Do.Select(ids[j]) else Do.Nothing
            }
            "PAD1" -> if (selected in ids) Do.Track else Do.Nothing
            "PAD4" -> if (selected in ids) Do.More else Do.Nothing
            "PAD3" -> if (read && selected in ids) Do.Read else Do.Nothing     // nothing else since RC4
            "PADDRIGHT" -> if (rewards > 0 && selected in ids) Do.Reward(0) else Do.Nothing      // q63
            "PAD2" -> Do.Leave
            else -> Do.Nothing
        }
    }

    /** where B leads now, for the Home button's B glyph: back while the confirm bar or the More menu is open */
    fun bLeads(confirm: Boolean, menu: Boolean = false, reward: Boolean = false): String = if (confirm || menu || reward) "back" else "home"

    companion object {
        /** DirectPad's hold-repeat for this room (Home's PadHub reads it): only up / down */
        val REPEAT_KEYS = setOf("PADDUP", "PADDDOWN")
    }
}

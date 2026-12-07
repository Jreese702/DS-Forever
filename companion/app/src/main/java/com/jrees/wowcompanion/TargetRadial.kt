package com.jrees.wowcompanion

import org.json.JSONObject

/**
 * THE CONTEXT RADIAL'S SLICES (the user, 2026-11-07: "When targeting something while not in the combat state, I want the Y glyph to
 * appear over them for the inspect menu. Instead of that menu opening a drop down I want to design a radial for it"; then "I want to use
 * these context radicals for everything, no more drop down menus in any of those places, including when selecting more make another
 * radial"). Pure: the game's own menu (Quests' `pmenu`, parsed by [PlayerMenu.parse]) laid on the pause wheel's eight slices, page by page.
 *
 * THE ROOT RING (the kit's order, 0 = the top, clockwise): Whisper, Invite, Trade, Inspect, Follow, Duel, Add Friend where the menu has
 * them, in those places; a place the menu does not fill takes the menu's next entry; slice 7 is More when two or more entries are left
 * (one left goes there itself). MORE = another wheel of the rest, seven at a time with More again while more are left. A SUB-MENU (Raid
 * Target Icon) = a wheel of its own entries. Titles are no slices; a greyed entry stays greyed.
 * AVAILABLE FIRST (the user, 2026-12-07: "I also think that if menus are grayed out that things that are available shouldnt be buried
 * behind "More""): a greyed entry never takes a place an available one would need. The available entries fill the ring first (the kit's
 * places, then the menu's order); the greyed ones go after them - in their kit place or a free place only once every available entry has
 * one, else into More, behind the available ones (a menu that fits the ring whole keeps every entry's usual place: nothing is in More).
 * More's pages and a sub-menu's wheel keep the same rule (a list longer than one wheel: available first, each part in the menu's order).
 */
object TargetRadial {
    /** which wheel: the root, More's page [offset] (into what the root does not show), or the sub-menu named [sub] from [offset] */
    data class Page(val sub: String? = null, val more: Boolean = false, val offset: Int = 0) {
        val root get() = sub == null && !more
    }
    val ROOT = Page()

    /**
     * A PICK THAT ASKS FIRST (an entry with `cf`: Abandon Pet's "Abandon Rex? Permanent.", Uninvite's, Promote's, Reset's) opens a REAL
     * Yes / No pop-up over the wheel (the user on test 1502: "this needs to have a real yes no buttons pop up and a should not jump on that
     * prompt"; it was a line "A yes, B no" and the second A jumped). Its two lines: the question, then what follows it (terse).
     */
    fun confirmLines(cf: String): Pair<String, String?> {
        val t = cf.trim()
        val q = t.indexOf("? ")
        return if (q in 1 until t.length - 2) t.substring(0, q + 1) to t.substring(q + 2).trim() else t to null
    }

    /** what a press does while the Yes / No pop-up is up: A = Yes, B = No, every other press nothing (held from the game: PopupHold.Wheel) */
    enum class Answer { YES, NO, NONE }
    fun answer(k: String): Answer = when (k) { "PAD1" -> Answer.YES; "PAD2" -> Answer.NO; else -> Answer.NONE }

    /** Quests q69: the pet's Rename (`ap` "rename") opens the app's keyboard pop-up; the game's own rename takes at most 12 letters
     *  (StaticPopupDialogs RENAME_PET maxLetters) */
    const val RENAME_MAX = 12
    /** Quests q69's fixed run id that closes the rename field (cancel): never a menu entry's (two base-8 digits reach 63; the menu's
     *  entries stop at 61, 63 is Abandon Pet's) */
    const val RENAME_OFF_ID = 62
    /** a greyed pick says why: the entry's own word (`wy`, e.g. "Can't rename this pet"), else the wheel's */
    fun greyWhy(e: PlayerMenu.Entry): String = e.why ?: "Not available here"

    /** what the wheel's own controller reader takes for its opener's [input]. HOLD / READ: the sticks and the buttons. KEYS (Party
     *  mode: the PartyPad hands the presses in by `key`): the sticks only, so no press counts twice (the user, 2026-11-16: "the control
     *  sticks arent working on the party inspect radials, they are still walking and looking around"; the add-on keeps both sticks
     *  from the game meanwhile, Radial r22). [leftAims]: the LEFT stick aims too - not on the TARGET wheel (HOLD; the user, 2026-12-07:
     *  "when opening another players interact menu sometimes they move out of range and I cant follow them because my left stick is
     *  stopped when its open, I need to be able to move still"): the add-on passes its left stick on to the game (Radial r32: the
     *  character walks), so it is the game's alone there and the wheel aims with the right stick and the D-pad */
    data class Reads(val sticks: Boolean, val buttons: Boolean, val leftAims: Boolean = true)
    fun reads(input: TargetRadialView.Input): Reads = Reads(sticks = true, buttons = input != TargetRadialView.Input.KEYS,
        leftAims = input != TargetRadialView.Input.HOLD)

    /** one slice: the menu [entry] it runs, or a wheel to open ([next]: More / a sub-menu) */
    data class Slice(val label: String, val icon: String, val entry: PlayerMenu.Entry?, val next: Page? = null) {
        val more get() = next != null && entry == null
        val enabled: Boolean get() = next != null || entry?.enabled == true
        /** the context menu's icon mixed from game art (MenuIcons), when it has one; an entry's own game icon first (Quests q56: the
         *  pet's actions - the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed pet") */
        val menu: String? get() = if (more) "more" else entry?.let { e -> e.icon?.let { MenuIcons.iconKey(it) } ?: MenuIcons.keyOf(e.key, e.text) }
        /** Quests q62: a pet ability that may cast itself - its pet bar slot (PetAuto's key); null = not one */
        val autoSlot: Int? get() = entry?.takeIf { it.auto != null }?.autoSlot
    }

    /** the preferred places: the entry key's words (the mixin's name, lower case) and the slice's kit picture (the wheel's ricon_*) */
    private val PREFERRED = listOf(
        listOf("whisper") to "chat",
        listOf("invite") to "groupfinder",
        listOf("trade") to "bags",
        listOf("inspect") to "character",
        listOf("follow") to "map",
        listOf("duel") to "spellbook",
        listOf("addfriend", "addbtagfriend", "friend") to "social",
    )
    const val MORE = 7

    private fun keyOf(e: PlayerMenu.Entry) = (e.key ?: e.text).lowercase().replace(" ", "")

    private fun matches(e: PlayerMenu.Entry, words: List<String>): Boolean {
        val k = keyOf(e)
        if (words.first() == "invite" && (k.contains("uninvite") || k.contains("invitetoguild"))) return false
        return words.any { k.contains(it) }
    }

    private fun sliceOf(e: PlayerMenu.Entry, icon: String = "quests") =
        Slice(e.text, icon, e, if (e.sub != null) Page(sub = e.text) else null)

    /** a slice the player can use now (a sub-menu counts as its entry: greyed when the game greys it) */
    private fun live(e: PlayerMenu.Entry) = e.enabled

    /** [list] with the available entries first, each part in its own order */
    fun availableFirst(list: List<PlayerMenu.Entry>): List<PlayerMenu.Entry> = list.filter { live(it) } + list.filter { !live(it) }

    /** the root ring and what it leaves for More: the available entries placed first (their kit places, then the free ones), the greyed
     *  ones only once no available entry is left over; what is left over goes to More, available first */
    private fun root(usable: List<PlayerMenu.Entry>): Pair<Array<Slice?>, List<PlayerMenu.Entry>> {
        val out = arrayOfNulls<Slice>(8)
        val used = HashSet<PlayerMenu.Entry>()
        fun place(pool: List<PlayerMenu.Entry>): ArrayList<PlayerMenu.Entry> {
            for ((i, p) in PREFERRED.withIndex()) {
                if (out[i] != null) continue
                val e = pool.firstOrNull { it !in used && matches(it, p.first) } ?: continue
                out[i] = sliceOf(e, p.second); used += e
            }
            val rest = ArrayList(pool.filter { it !in used })
            for (i in 0 until MORE) if (out[i] == null && rest.isNotEmpty()) out[i] = sliceOf(rest.removeAt(0).also { used += it })
            return rest
        }
        // everything fits on the ring (nothing goes to More): every entry keeps its usual place, greyed or not
        if (usable.size <= 8) return out to place(usable)
        val availLeft = place(usable.filter { live(it) })
        val grey = usable.filter { !live(it) }
        // a greyed entry takes a place only when every available one has its own (no available entry left for More)
        val greyLeft = if (availLeft.isEmpty()) place(grey) else ArrayList(grey)
        return out to (availLeft + greyLeft)
    }

    /** [list] from [offset]: up to eight, or seven and More ([more] = that More's page) */
    private fun chunk(list: List<PlayerMenu.Entry>, offset: Int, more: (Int) -> Page): List<Slice?> {
        // a list that overflows into More pages lists its available entries first; one that fits keeps the menu's order (Raid Target Icon)
        val rest = (if (list.size > 8) availableFirst(list) else list).drop(offset)
        if (rest.size <= 8) return List(8) { i -> rest.getOrNull(i)?.let { sliceOf(it) } }
        return List(8) { i -> if (i < MORE) sliceOf(rest[i]) else Slice("More", "settings", null, more(offset + MORE)) }
    }

    private fun findSub(es: List<PlayerMenu.Entry>, text: String): PlayerMenu.Entry? {
        for (e in es) {
            if (e.sub != null && e.text == text) return e
            e.sub?.let { s -> findSub(s, text)?.let { return it } }
        }
        return null
    }

    /** the eight slices of [page] for a menu's [items] (PlayerMenu.parse of the document's items); null = that page is gone */
    fun slices(items: List<PlayerMenu.Entry>, page: Page = ROOT): List<Slice?>? {
        val usable = items.filter { !it.title }
        val (ring, rest) = root(usable)
        return when {
            page.root -> {
                if (rest.size == 1) ring[MORE] = sliceOf(rest[0])
                else if (rest.size >= 2) ring[MORE] = Slice("More", "settings", null, Page(more = true))
                ring.toList()
            }
            page.more -> if (rest.size < 2) null else chunk(rest, page.offset) { o -> Page(more = true, offset = o) }
            else -> findSub(usable, page.sub!!)?.sub?.filter { !it.title }?.let { s ->
                chunk(s, page.offset) { o -> Page(sub = page.sub, offset = o) }
            }
        }
    }

    /** a slice in the kit's terms; Quests q62: a pet ability's autocast state live ([PetAuto]; the menu's word until it knows), greyed
     *  once the pet is gone or dead ([gone]) */
    fun kitSlice(s: Slice, now: Long, gone: Boolean = false): UiKit.PauseSlice {
        val slot = s.autoSlot ?: return UiKit.PauseSlice(s.icon, s.label, s.enabled, menu = s.menu)
        // review: the state of THIS ability (its name), never of whatever the slot holds after a pet swap
        val on = PetAuto.on(slot, s.entry?.text, now) ?: (s.entry?.auto == 1)
        return UiKit.PauseSlice(s.icon, s.label, s.enabled && !gone, menu = s.menu, auto = if (on) 1 else 0)
    }

    /** the document's name (nm), or "" */
    fun name(d: JSONObject): String = d.optString("nm", "")

    /**
     * Quests q66 (the user, 2026-11-18: "inviting other players from the wheel is not working"; Whisper the same way): the name a
     * Whisper goes to - the game's full name (fnm: "Name-Realm" for another realm's player, the bare name finds nobody) when the Chat
     * room can send it ([ChatNames.canWhisper]: "First Last-Realm" is refused there), else the document's nm; "" when neither
     */
    fun tellName(d: JSONObject): String {
        val f = d.optString("fnm", "").trim()
        return if (f.isNotEmpty() && ChatNames.canWhisper(f)) f else name(d)
    }
}

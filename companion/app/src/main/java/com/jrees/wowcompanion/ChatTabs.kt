package com.jrees.wowcompanion

/**
 * THE CHAT'S TABS (issue 693; a player: "when one clicks on a chat, like a whisper or party chat, it aggregates all the chat text into the
 * one window ... Sometimes I have to scroll a lot to find a whisper"; the owner: "we should have a button to the left of the message bar
 * that indicates where I am currently typing to that can be changed if I don't have a tab selected", "Rather than a no tab is selected
 * maybe an all tab"). A tab is a FILTER and a SEND TARGET:
 *
 *   All | Say | Party | Raid | Guild | a tab per joined channel | up to 3 whisper partners
 *
 *  - All is first, always there, the default: it shows what the Select checklist ([ChatFilter]) ticks, and only All has the checklist.
 *    Its send target is its own ([Target]), picked from the chip left of the message bar, remembered for the session.
 *  - A specific tab shows ALL of its own lines (the checklist does not apply) and sends where it is: its chip is inert.
 *  - Say = say, yell, emote. Party = party (the add-on sends instance chat as party). Raid only in a raid. Guild = guild + officer.
 *  - A channel's tab is matched by its NAME ("Trade"), never its number (the numbers move as channels are joined and left).
 *  - Whisper tabs: one per partner (both directions, Battle.net whispers too), newest first, at most [MAX_WHISPER_TABS]; older partners
 *    are offered only in the chip's picker. Names match with or without a realm ([sameName]). The whisper tab that is OPEN always stays,
 *    a fourth one if it must (2026-12-23: three other people wrote, the friend's tab went, and the words typed to them went out in Say).
 *  - A tab that went away (the group left, a channel left) falls back to All.
 *
 * Pure Kotlin (tested off the device); ChatView and Home's chat pane draw it.
 */
object ChatTabs {
    const val MAX_WHISPER_TABS = 3
    /** the chip's picker offers this many whisper partners at most */
    const val MAX_WHISPER_TARGETS = 6

    const val ALL_ID = "ALL"

    enum class Kind { ALL, SAY, PARTY, RAID, GUILD, CHANNEL, WHISPER }

    /**
     * Where a message goes: [type] the composer's kind (SAY, YELL, PARTY, RAID, GUILD, CHANNEL, WHISPER); [name] a channel's name
     * (its base: "Trade") or the whisper's person. Officer and instance have no send cell: never a target.
     */
    data class Target(val type: String, val name: String = "") {
        val id: String get() = when (type) { "CHANNEL" -> "CHANNEL:$name"; "WHISPER" -> "WHISPER:$name"; else -> type }

        /** the composer's key for it now ("CHANNEL:<its number now>"), or null when the channel is not joined */
        fun key(chans: List<Pair<Int, String>>): String? = when (type) {
            "CHANNEL" -> chans.firstOrNull { ChatFilter.chanBase(it.second).equals(name, true) }?.let { "CHANNEL:${it.first}" }
            else -> type
        }

        companion object {
            val SAY = Target("SAY")

            /** a composer key ("SAY", "CHANNEL:2", "WHISPER" with [whisper]) as a target; a channel by the name its number has now */
            fun fromKey(key: String, whisper: String = "", chans: List<Pair<Int, String>> = emptyList()): Target? = when {
                key == "WHISPER" -> whisper.takeIf { it.isNotEmpty() }?.let { Target("WHISPER", it) }
                key.startsWith("CHANNEL:") -> {
                    val rest = key.substringAfter(":")
                    val n = rest.toIntOrNull()
                    if (n != null) chans.firstOrNull { it.first == n }?.let { Target("CHANNEL", ChatFilter.chanBase(it.second)) }
                    else rest.takeIf { it.isNotEmpty() }?.let { Target("CHANNEL", it) }
                }
                key.startsWith("WHISPER:") -> key.substringAfter(":").takeIf { it.isNotEmpty() }?.let { Target("WHISPER", it) }
                key in setOf("SAY", "YELL", "PARTY", "RAID", "GUILD") -> Target(key)
                else -> null
            }
        }
    }

    /** one tab: [name] = a channel's name or a whisper partner */
    data class Tab(val kind: Kind, val name: String = "") {
        val id: String get() = when (kind) {
            Kind.ALL -> ALL_ID
            Kind.CHANNEL -> "CHANNEL:$name"
            Kind.WHISPER -> "WHISPER:$name"
            else -> kind.name
        }

        /** where this tab sends; null = All (its own target, chosen on the chip) */
        val target: Target? get() = when (kind) {
            Kind.ALL -> null
            Kind.CHANNEL -> Target("CHANNEL", name)
            Kind.WHISPER -> Target("WHISPER", name)
            else -> Target(kind.name)
        }

        /** the chip can be pressed (its target changed) only on All */
        val chipPressable: Boolean get() = kind == Kind.ALL

        /** the checklist is offered (and applies) only on All */
        val filters: Boolean get() = kind == Kind.ALL
    }

    val ALL = Tab(Kind.ALL)

    /** where the player can talk now, as Chat.lua's `can` says it */
    data class Can(val party: Boolean = false, val raid: Boolean = false, val guild: Boolean = false,
                   val chans: List<Pair<Int, String>> = emptyList())

    /** the joined channels' names, each once, in their numbers' order */
    fun channelNames(chans: List<Pair<Int, String>>): List<String> {
        val seen = HashSet<String>()
        return chans.sortedBy { it.first }.map { ChatFilter.chanBase(it.second) }.filter { it.isNotEmpty() && seen.add(it.lowercase()) }
    }

    /** the tabs now, in their order; [partners] newest first ([Partners.list]); [open] = the open tab's id: a whisper's is always there */
    fun tabs(can: Can, partners: List<String>, open: String? = null): List<Tab> = buildList {
        add(ALL)
        add(Tab(Kind.SAY))
        if (can.party || can.raid) add(Tab(Kind.PARTY))
        if (can.raid) add(Tab(Kind.RAID))
        if (can.guild) add(Tab(Kind.GUILD))
        for (n in channelNames(can.chans)) add(Tab(Kind.CHANNEL, n))
        for (p in withPerson(partners, MAX_WHISPER_TABS, open)) add(Tab(Kind.WHISPER, p))
    }

    /** the newest [max] of [partners], and the person of the whisper [id] (a tab's or a target's) behind them when they are not among those */
    private fun withPerson(partners: List<String>, max: Int, id: String?): List<String> {
        val near = partners.take(max)
        val who = id?.takeIf { it.startsWith("WHISPER:") }?.substringAfter(":")?.takeIf { it.isNotEmpty() } ?: return near
        if (near.any { sameName(it, who) }) return near
        return near + (partners.firstOrNull { sameName(it, who) } ?: who)
    }

    /**
     * the chip's picker on All: every place a message can go now (Say, Yell, the group's, the channels, recent whisper partners);
     * [now] = where All sends now: a whisper's person is always among them
     */
    fun targets(can: Can, partners: List<String>, now: Target? = null): List<Target> = buildList {
        add(Target("SAY"))
        add(Target("YELL"))
        if (can.party || can.raid) add(Target("PARTY"))
        if (can.raid) add(Target("RAID"))
        if (can.guild) add(Target("GUILD"))
        for (n in channelNames(can.chans)) add(Target("CHANNEL", n))
        for (p in withPerson(partners, MAX_WHISPER_TARGETS, now?.id)) add(Target("WHISPER", p))
    }

    /** where [t] stands among [ts] (a whisper by its person); -1 = not there */
    fun indexOf(ts: List<Target>, t: Target): Int = ts.indexOf(t).takeIf { it >= 0 }
        ?: if (t.type == "WHISPER") ts.indexOfFirst { it.type == "WHISPER" && sameName(it.name, t.name) } else -1

    /** [t] can be sent to now (a whisper always can) */
    fun available(t: Target, can: Can): Boolean = when (t.type) {
        "SAY", "YELL" -> true
        "PARTY" -> can.party || can.raid
        "RAID" -> can.raid
        "GUILD" -> can.guild
        "CHANNEL" -> t.key(can.chans) != null
        "WHISPER" -> t.name.isNotEmpty()
        else -> false
    }

    /** All's target as it can be now: Say when it is not available (the group left, the channel left) */
    fun orSay(t: Target, can: Can): Target = if (available(t, can)) t else Target.SAY

    /** the tab [id] among [tabs] (a whisper by its name with or without a realm, a channel by its name in any case); gone = All */
    fun find(id: String?, tabs: List<Tab>): Tab {
        if (id == null) return tabs.firstOrNull() ?: ALL
        tabs.firstOrNull { it.id == id }?.let { return it }
        when {
            id.startsWith("WHISPER:") -> tabs.firstOrNull { it.kind == Kind.WHISPER && sameName(it.name, id.substringAfter(":")) }?.let { return it }
            id.startsWith("CHANNEL:") -> tabs.firstOrNull { it.kind == Kind.CHANNEL && it.name.equals(id.substringAfter(":"), true) }?.let { return it }
        }
        return ALL
    }

    /** the tab [id] is there now, as [find] finds it (a Battle.net friend on another character is still their tab) */
    fun has(id: String, tabs: List<Tab>): Boolean = id == ALL_ID || find(id, tabs).kind != Kind.ALL

    /** where a send goes: a specific tab's own target, else All's */
    fun sendTarget(tab: Tab, allTarget: Target): Target = tab.target ?: allTarget

    /**
     * The group changed from [before] to [now] ([ChatGroupDefault]): All's target moves (Party on joining, Say on leaving); the visible tab
     * never does. Null = it stays.
     */
    fun groupMove(before: ChatGroupDefault.Group?, now: ChatGroupDefault.Group, allTarget: Target): Target? =
        ChatGroupDefault.next(before, now, allTarget.type)?.let { Target(it) }

    // ---------------------------------------------------------------- what a tab shows

    private val SAY_CHS = setOf("say", "yell", "emote")
    private val PARTY_CHS = setOf("party", "party_leader", "instance", "instance_chat", "instance_chat_leader")
    private val RAID_CHS = setOf("raid", "raid_leader", "raid_warning")
    private val GUILD_CHS = setOf("guild", "officer")

    /**
     * A line of kind [ch] (channel string [chan], sender / recipient [who]) shows on [tab]; on All only what [checklist] ticks (the
     * Select checklist: [ChatFilter.shows]), on a specific tab everything of its own.
     */
    fun shows(tab: Tab, ch: String, chan: String, who: String, checklist: (String, String) -> Boolean = { _, _ -> true }): Boolean =
        when (tab.kind) {
            Kind.ALL -> checklist(ch, chan)
            Kind.WHISPER -> ch == "whisper" && sameName(who, tab.name)
            Kind.CHANNEL -> ch == "channel" && ChatFilter.chanBase(chan).equals(tab.name, true)
            else -> kindShows(tab.kind, ch, chan)
        }

    /** a line belongs to [kind] at all (a whisper from anyone, a channel by any name): Home's dock chips ask this */
    fun kindShows(kind: Kind, ch: String, chan: String = "", channel: String = ""): Boolean = when (kind) {
        Kind.ALL -> true
        Kind.SAY -> ch in SAY_CHS
        Kind.PARTY -> ch in PARTY_CHS
        Kind.RAID -> ch in RAID_CHS
        Kind.GUILD -> ch in GUILD_CHS
        Kind.WHISPER -> ch == "whisper" || ch == "whisper_inform" || ch == "bn_whisper" || ch == "bn_whisper_inform"
        Kind.CHANNEL -> ch == "channel" && (channel.isEmpty() || ChatFilter.chanBase(chan).equals(channel, true))
    }

    /** the tabs other than [open] that a new line for the player lights (its unread dot): its specific tabs, else All */
    fun unreadFor(tabs: List<Tab>, open: Tab?, ch: String, chan: String, who: String): List<String> {
        val own = tabs.filter { it.kind != Kind.ALL && shows(it, ch, chan, who) }
        val lit = if (own.isEmpty()) listOf(ALL) else own
        return lit.filter { it != open }.map { it.id }
    }

    // ---------------------------------------------------------------- the row too narrow

    /**
     * the tabs a row that holds [fit] shows out of [n] with [sel] chosen: All (0) and the chosen one always, then the chosen one's
     * neighbours, the later ones first (as SingleRound2.chipsShown keeps the lit chip)
     */
    fun window(n: Int, sel: Int, fit: Int): List<Int> {
        if (n <= 0) return emptyList()
        if (n <= fit) return (0 until n).toList()
        val s = sel.coerceIn(0, n - 1)
        val out = sortedSetOf(0, s)
        var lo = s - 1; var hi = s + 1
        while (out.size < maxOf(2, fit) && (lo > 0 || hi < n)) {
            if (hi < n) out.add(hi++)
            if (out.size < fit && lo > 0) out.add(lo--)
        }
        return out.toList()
    }

    // ---------------------------------------------------------------- whisper partners

    /** the name as compared: a space as the hyphen chat takes, any case */
    private fun norm(n: String) = n.trim().replace(' ', '-').lowercase()

    /** two names are one person: equal, or one is the other with a realm after it ("Thrall" and "Thrall-Area52") */
    fun sameName(a: String, b: String): Boolean {
        // issue 754: a Battle.net friend is their key, whatever character they play; never the character of that name
        val ka = ChatNames.bnKey(a); val kb = ChatNames.bnKey(b)
        if (ka != null || kb != null) return ka == kb
        val x = norm(a); val y = norm(b)
        if (x.isEmpty() || y.isEmpty()) return false
        return x == y || x.startsWith("$y-") || y.startsWith("$x-")
    }

    /**
     * The people whispered with this login, newest first (a whisper either way; Battle.net whispers too, by the character or BattleTag
     * name Chat.lua gives them; a name chat cannot whisper is not kept). The UI thread only.
     */
    class Partners(private val max: Int = 20) {
        private val names = ArrayList<String>()
        val list: List<String> get() = names

        /** [name] whispered (or was whispered) now: first in the list; one already there with or without a realm keeps the longer form */
        fun touch(name: String): Boolean {
            val n = name.trim()
            if (!ChatNames.canWhisper(n)) return false
            val i = names.indexOfFirst { sameName(it, n) }
            val keep = if (i >= 0 && names[i].length > n.length && ChatNames.bnKey(n) == null) names[i] else n
            if (i == 0 && names[0] == keep) return false
            if (i >= 0) names.removeAt(i)
            names.add(0, keep)
            while (names.size > max) names.removeAt(names.size - 1)
            return true
        }

        fun clear() = names.clear()
    }
}

/**
 * THE CHAT TAB PICKED, PER CHARACTER (issue 693, the owner: Home's chat pane remembers its pick per character like the room's tab): one
 * tab for the Chat room and Home's chat pane (they stay in step), kept by its [ChatTabs.Tab.id] per character ("name-realm", as
 * [ChatFilter] keys its ticks). A tab that is not there when the character comes back (a whisper partner of an old login, a group left)
 * shows All until it is there again. Until the character is known nothing is saved. The app hands it a [Store].
 */
object ChatTabKeep {
    interface Store { fun read(): String?; fun write(s: String) }

    private var store: Store? = null
    private var all = org.json.JSONObject()
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    @Volatile var who: String? = null
        private set

    /** the tab the player picked last (All until one is) */
    @Volatile var tab: String = ChatTabs.ALL_ID
        private set

    fun init(s: Store) {
        if (store != null) return
        store = s
        all = runCatching { org.json.JSONObject(s.read() ?: "{}") }.getOrDefault(org.json.JSONObject())
        load()
    }

    fun character(name: String?) {
        val n = name?.takeIf { it.isNotEmpty() }
        if (n == who) return
        who = n
        load()
        changed()
    }

    private fun load() { tab = who?.let { all.optString(it, ChatTabs.ALL_ID) }?.takeIf { it.isNotEmpty() } ?: ChatTabs.ALL_ID }

    /** the player picked tab [id] (in the room or on Home's pane) */
    fun pick(id: String) {
        if (id == tab) return
        tab = id
        who?.let { w -> all.put(w, id); runCatching { store?.write(all.toString()) } }
        changed()
    }

    fun onChange(l: () -> Unit): () -> Unit { listeners += l; return { listeners.remove(l) } }
    private fun changed() { for (l in listeners.toList()) runCatching { l() } }

    /** the tests' clean start */
    fun reset() { store = null; all = org.json.JSONObject(); listeners.clear(); who = null; tab = ChatTabs.ALL_ID }
}

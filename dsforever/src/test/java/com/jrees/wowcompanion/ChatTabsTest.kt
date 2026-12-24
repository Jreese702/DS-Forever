package com.jrees.wowcompanion

import com.jrees.wowcompanion.ChatGroupDefault.Group
import com.jrees.wowcompanion.ChatTabs.Kind
import com.jrees.wowcompanion.ChatTabs.Tab
import com.jrees.wowcompanion.ChatTabs.Target
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Issue 693: the chat's tabs (a filter and a send target each) and All's own target on the chip. Pure rules, off the device.
 */
class ChatTabsTest {
    private val chans = listOf(1 to "General - Elwynn Forest", 2 to "Trade - City", 4 to "LookingForGroup")
    private val solo = ChatTabs.Can(guild = true, chans = chans)
    private val party = solo.copy(party = true)
    private val raid = solo.copy(party = true, raid = true)

    @Before @After fun clean() { ChatTabKeep.reset() }

    @Test fun allIsFirstAndTheDefault() {
        val tabs = ChatTabs.tabs(ChatTabs.Can(), emptyList())
        assertEquals(listOf("ALL", "SAY"), tabs.map { it.id })
        assertEquals(ChatTabs.ALL, ChatTabs.find(null, tabs))
        assertEquals("ALL", ChatTabKeep.tab)
    }

    @Test fun theTabsInTheirOrder() {
        val ids = ChatTabs.tabs(raid, listOf("Thrall", "Jaina")).map { it.id }
        assertEquals(listOf("ALL", "SAY", "PARTY", "RAID", "GUILD", "CHANNEL:General", "CHANNEL:Trade", "CHANNEL:LookingForGroup",
            "WHISPER:Thrall", "WHISPER:Jaina"), ids)
        assertFalse("party only while grouped", ChatTabs.tabs(solo, emptyList()).any { it.kind == Kind.PARTY })
        assertFalse("raid only in a raid", ChatTabs.tabs(party, emptyList()).any { it.kind == Kind.RAID })
        assertFalse("guild only in a guild", ChatTabs.tabs(ChatTabs.Can(), emptyList()).any { it.kind == Kind.GUILD })
    }

    @Test fun atMostThreeWhisperTabsNewestFirst() {
        val p = ChatTabs.Partners()
        for (n in listOf("Anduin", "Baine", "Cairne", "Drekthar")) p.touch(n)
        assertEquals(listOf("Drekthar", "Cairne", "Baine", "Anduin"), p.list)
        val w = ChatTabs.tabs(solo, p.list).filter { it.kind == Kind.WHISPER }.map { it.name }
        assertEquals(listOf("Drekthar", "Cairne", "Baine"), w)
        assertTrue("the oldest is only in the chip's picker", ChatTabs.targets(solo, p.list).contains(Target("WHISPER", "Anduin")))
        p.touch("Anduin")                                        // they whisper again: first again
        assertEquals("Anduin", ChatTabs.tabs(solo, p.list).first { it.kind == Kind.WHISPER }.name)
    }

    /** 2026-12-23: the open whisper tab went when three others wrote, and what was typed to them went out in Say */
    @Test fun theOpenWhisperTabStays() {
        val people = listOf("Ccc", "Bbb", "Aaa", "Friendly-Area52", "Older")
        fun whispers(open: String?) = ChatTabs.tabs(solo, people, open).filter { it.kind == Kind.WHISPER }.map { it.name }
        assertEquals("a fourth, by the name as it is known now", listOf("Ccc", "Bbb", "Aaa", "Friendly-Area52"), whispers("WHISPER:Friendly"))
        assertEquals("one of the three: no second tab", listOf("Ccc", "Bbb", "Aaa"), whispers("WHISPER:Bbb"))
        assertEquals("nobody's line left (a logout)", listOf("Ccc", "Bbb", "Aaa", "Gone"), whispers("WHISPER:Gone"))
        assertEquals(listOf("Ccc", "Bbb", "Aaa"), whispers("GUILD"))
        assertEquals(listOf("Ccc", "Bbb", "Aaa"), whispers(null))
    }

    @Test fun thePickerHasThePersonAllSendsTo() {
        val people = (1..8).map { "Person" + ('a' + it) }
        val now = Target("WHISPER", people.last())
        val ts = ChatTabs.targets(solo, people, now)
        assertEquals("the picker opens on them, not on Say", ts.size - 1, ChatTabs.indexOf(ts, now))
        assertEquals(7, ts.count { it.type == "WHISPER" })
        assertEquals("a friend on another character is the same person", 1,
            ChatTabs.indexOf(listOf(Target.SAY, Target("WHISPER", "Jaina~bn:7")), Target("WHISPER", "Thrall~bn:7")))
        assertEquals(-1, ChatTabs.indexOf(listOf(Target.SAY), Target("GUILD")))
    }

    @Test fun aWhisperTabShowsBothDirections() {
        val t = Tab(Kind.WHISPER, "Thrall")
        assertTrue("from them", ChatTabs.shows(t, "whisper", "", "Thrall"))
        assertTrue("to them (who = the recipient)", ChatTabs.shows(t, "whisper", "", "Thrall"))
        assertFalse("someone else", ChatTabs.shows(t, "whisper", "", "Jaina"))
        assertFalse("their say", ChatTabs.shows(t, "say", "", "Thrall"))
    }

    @Test fun namesMatchWithOrWithoutARealm() {
        assertTrue(ChatTabs.sameName("Thrall", "Thrall-Area52"))
        assertTrue(ChatTabs.sameName("thrall-area52", "Thrall"))
        assertTrue(ChatTabs.sameName("Mylie Cyriss", "Mylie-Cyriss"))
        assertFalse(ChatTabs.sameName("Thrall", "Thralla"))
        assertTrue(ChatTabs.shows(Tab(Kind.WHISPER, "Thrall-Area52"), "whisper", "", "Thrall"))
        val p = ChatTabs.Partners()
        p.touch("Thrall"); p.touch("Jaina"); p.touch("Thrall-Area52")
        assertEquals("one person, the longer form kept, first again", listOf("Thrall-Area52", "Jaina"), p.list)
        assertEquals("a kept tab found by the realm-less name", "WHISPER:Thrall-Area52", ChatTabs.find("WHISPER:Thrall", ChatTabs.tabs(solo, p.list)).id)
    }

    @Test fun battleNetWhispersAreWhispers() {
        // Chat.lua chat28: a Battle.net whisper is ch "whisper", the sender by character (or the BattleTag's name)
        assertTrue(ChatTabs.shows(Tab(Kind.WHISPER, "Kael"), "whisper", "", "Kael"))
        val p = ChatTabs.Partners()
        assertTrue(p.touch("Kael"))
        assertFalse("a protected name the chat cannot whisper is no partner", p.touch("Battle.net friend"))
        assertTrue(ChatTabs.kindShows(Kind.WHISPER, "bn_whisper"))
    }

    /** issue 754: a Battle.net friend is their key (Chat.lua chat49's `bn`), never the character of the same name */
    @Test fun aBattleNetFriendIsNotTheCharacterOfThatName() {
        val bn = ChatNames.person("Thrall", "1234567")
        assertEquals("no key: the plain name, as before", "Thrall", ChatNames.person("Thrall", ""))
        assertEquals("Thrall", ChatNames.shown(bn))
        assertEquals("the target the add-on answers on Battle.net", "bn:1234567", ChatNames.forCommand(bn))
        assertEquals("an ordinary whisper's target is unchanged", "Mylie-Cyriss", ChatNames.forCommand("Mylie Cyriss"))
        assertTrue("every letter of it can be typed", "bn:1234567.890".all { ChatStream.cellOf(it) != null })
        assertFalse(ChatTabs.sameName(bn, "Thrall") || ChatTabs.sameName("Thrall-Area52", bn))
        assertTrue("on another character: the same friend", ChatTabs.sameName(bn, ChatNames.person("Jaina", "1234567")))
        assertFalse("another friend", ChatTabs.sameName(bn, ChatNames.person("Thrall", "7654321")))

        val p = ChatTabs.Partners()
        p.touch("Thrall-Area52"); p.touch(bn)
        assertEquals("two people, two tabs", listOf(bn, "Thrall-Area52"), p.list)
        assertEquals("Thrall (Battle.net)", ChatNames.label(bn, p.list))
        assertEquals("Thrall-Area52", ChatNames.label("Thrall-Area52", p.list))
        assertEquals("alone: the name", "Thrall", ChatNames.label(bn, listOf(bn)))
        assertTrue(ChatTabs.shows(Tab(Kind.WHISPER, bn), "whisper", "", bn))
        assertFalse("the character's whisper is not on the friend's tab", ChatTabs.shows(Tab(Kind.WHISPER, bn), "whisper", "", "Thrall-Area52"))

        val moved = ChatNames.person("Jo", "1234567")
        p.touch(moved)
        assertEquals("the character they play now", listOf(moved, "Thrall-Area52"), p.list)
        assertEquals("their open tab stays open", "WHISPER:$moved", ChatTabs.find("WHISPER:$bn", ChatTabs.tabs(solo, p.list)).id)
        assertEquals("the kept target comes back whole", Target("WHISPER", bn), Target.fromKey(Target("WHISPER", bn).id))
        assertTrue("a friend in no game has a tab too", p.touch(ChatNames.person("Battle.net friend", "42")))
    }

    @Test fun partyIncludesInstanceAndGuildIncludesOfficer() {
        val party = Tab(Kind.PARTY)
        assertTrue(ChatTabs.shows(party, "party", "", "A"))
        assertTrue(ChatTabs.shows(party, "instance_chat", "", "A"))
        assertFalse(ChatTabs.shows(party, "raid", "", "A"))
        val guild = Tab(Kind.GUILD)
        assertTrue(ChatTabs.shows(guild, "guild", "", "A"))
        assertTrue(ChatTabs.shows(guild, "officer", "", "A"))
        val say = Tab(Kind.SAY)
        assertTrue(ChatTabs.shows(say, "yell", "", "A") && ChatTabs.shows(say, "emote", "", "A"))
    }

    @Test fun theChecklistAppliesOnlyOnAll() {
        val hideAll: (String, String) -> Boolean = { _, _ -> false }
        assertFalse(ChatTabs.shows(ChatTabs.ALL, "party", "", "A", hideAll))
        assertTrue("a specific tab shows all of its own", ChatTabs.shows(Tab(Kind.PARTY), "party", "", "A", hideAll))
        assertTrue(ChatTabs.ALL.filters)
        assertFalse(Tab(Kind.PARTY).filters)
    }

    @Test fun aChannelTabSurvivesANumberChange() {
        val trade = Tab(Kind.CHANNEL, "Trade")
        assertTrue(ChatTabs.shows(trade, "channel", "2. Trade - City", "A"))
        assertTrue("Trade on another number", ChatTabs.shows(trade, "channel", "5. Trade - City", "A"))
        assertFalse(ChatTabs.shows(trade, "channel", "1. General - Elwynn Forest", "A"))
        val moved = solo.copy(chans = listOf(1 to "General", 5 to "Trade - City"))
        assertEquals("CHANNEL:5", Target("CHANNEL", "Trade").key(moved.chans))
        assertEquals("the tab is still there", "CHANNEL:Trade", ChatTabs.find("CHANNEL:Trade", ChatTabs.tabs(moved, emptyList())).id)
        assertEquals("by its name", Target("CHANNEL", "Trade"), Target.fromKey("CHANNEL:2", chans = chans))
    }

    @Test fun aTabThatWentFallsBackToAll() {
        val tabs = ChatTabs.tabs(solo, emptyList())
        assertEquals(ChatTabs.ALL, ChatTabs.find("PARTY", tabs))
        assertEquals(ChatTabs.ALL, ChatTabs.find("WHISPER:Thrall", tabs))
        assertEquals(ChatTabs.ALL, ChatTabs.find("CHANNEL:Crafters", tabs))
        assertEquals(Target.SAY, ChatTabs.orSay(Target("PARTY"), solo))
        assertEquals(Target("PARTY"), ChatTabs.orSay(Target("PARTY"), party))
    }

    @Test fun theChipIsPressableOnlyOnAll() {
        assertTrue(ChatTabs.ALL.chipPressable)
        for (t in ChatTabs.tabs(raid, listOf("Thrall")).drop(1)) assertFalse(t.id, t.chipPressable)
    }

    @Test fun allsTargetSurvivesTabSwitching() {
        val all = Target("GUILD")
        assertEquals(Target("PARTY"), ChatTabs.sendTarget(Tab(Kind.PARTY), all))
        assertEquals(Target("WHISPER", "Thrall"), ChatTabs.sendTarget(Tab(Kind.WHISPER, "Thrall"), all))
        assertEquals("back on All: its own target, untouched", all, ChatTabs.sendTarget(ChatTabs.ALL, all))
    }

    @Test fun aGroupJoinMovesAllsTargetNotTheTab() {
        assertEquals(Target("PARTY"), ChatTabs.groupMove(Group.SOLO, Group.PARTY, Target.SAY))
        assertEquals(Target("SAY"), ChatTabs.groupMove(Group.PARTY, Group.SOLO, Target("PARTY")))
        assertNull("a whisper stays", ChatTabs.groupMove(Group.SOLO, Group.PARTY, Target("WHISPER", "Thrall")))
        // the tab is never part of it: a Guild tab sends to Guild whatever All's target became
        assertEquals(Target("GUILD"), ChatTabs.sendTarget(Tab(Kind.GUILD), Target("PARTY")))
    }

    @Test fun officerAndInstanceAreNeverTargets() {
        val ts = ChatTabs.targets(raid, listOf("Thrall")).map { it.type }.toSet()
        assertFalse("OFFICER" in ts)
        assertFalse(ts.any { it.startsWith("INSTANCE") })
        assertNull(Target.fromKey("OFFICER"))
    }

    @Test fun aNarrowRowKeepsAllAndTheChosenTab() {
        assertEquals(listOf(0, 1, 2), ChatTabs.window(3, 2, 6))
        val w = ChatTabs.window(12, 9, 5)
        assertTrue(0 in w && 9 in w)
        assertEquals(5, w.size)
        assertEquals(listOf(0, 1, 2, 3), ChatTabs.window(12, 0, 4))
        assertEquals(listOf(0, 11), ChatTabs.window(12, 11, 2))
    }

    @Test fun theKeptTabIsPerCharacter() {
        var saved: String? = null
        ChatTabKeep.init(object : ChatTabKeep.Store { override fun read() = saved; override fun write(s: String) { saved = s } })
        ChatTabKeep.character("Korvash-Realm")
        ChatTabKeep.pick("GUILD")
        ChatTabKeep.character("Alt-Realm")
        assertEquals("ALL", ChatTabKeep.tab)
        ChatTabKeep.pick("CHANNEL:Trade")
        ChatTabKeep.character("Korvash-Realm")
        assertEquals("GUILD", ChatTabKeep.tab)
        ChatTabKeep.reset()
        ChatTabKeep.init(object : ChatTabKeep.Store { override fun read() = saved; override fun write(s: String) { saved = s } })
        ChatTabKeep.character("Alt-Realm")
        assertEquals("kept across a restart", "CHANNEL:Trade", ChatTabKeep.tab)
    }

    @Test fun aKeptTabIsThereByItsPerson() {
        // issue 754's review: the kept tab named the friend's old character, and the room stayed on All
        val tabs = ChatTabs.tabs(ChatTabs.Can(guild = true), listOf("Jaina~bn:77", "Mirelle"))
        assertTrue(ChatTabs.has("WHISPER:Thrall~bn:77", tabs))
        assertEquals("WHISPER:Jaina~bn:77", ChatTabs.find("WHISPER:Thrall~bn:77", tabs).id)
        assertTrue(ChatTabs.has("WHISPER:Mirelle", tabs)); assertTrue(ChatTabs.has("GUILD", tabs)); assertTrue(ChatTabs.has(ChatTabs.ALL_ID, tabs))
        for (gone in listOf("WHISPER:Jaina", "WHISPER:Jaina~bn:78", "PARTY", "CHANNEL:Trade")) assertFalse(gone, ChatTabs.has(gone, tabs))
    }
}

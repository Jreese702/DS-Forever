package com.jrees.wowcompanion

import com.jrees.wowcompanion.ChatGroupDefault.Group
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The user, 2026-12-08: "When joining a party the default chat should swap to party, instead of say. I keep typing not in party my
 * accident." The Chat room's type follows a CHANGE of group only; a pick by hand stays until the next change; whispers never move.
 */
class ChatGroupDefaultTest {
    @Test fun theGroupAsChatLuaSaysIt() {
        assertEquals(Group.SOLO, ChatGroupDefault.of(party = false, raid = false))
        assertEquals(Group.PARTY, ChatGroupDefault.of(party = true, raid = false))
        assertEquals(Group.RAID, ChatGroupDefault.of(party = true, raid = true))       // IsInGroup is true in a raid too
    }

    @Test fun joiningAPartyGoesToParty() {
        assertEquals("PARTY", ChatGroupDefault.next(Group.SOLO, Group.PARTY, "SAY"))
        assertEquals("PARTY", ChatGroupDefault.next(Group.SOLO, Group.PARTY, "GUILD"))
        assertEquals("PARTY", ChatGroupDefault.next(Group.SOLO, Group.PARTY, "CHANNEL:2"))
        assertNull("already there", ChatGroupDefault.next(Group.SOLO, Group.PARTY, "PARTY"))
    }

    @Test fun aRaidGoesToRaid() {
        assertEquals("RAID", ChatGroupDefault.next(Group.SOLO, Group.RAID, "SAY"))
        assertEquals("the party made a raid", "RAID", ChatGroupDefault.next(Group.PARTY, Group.RAID, "PARTY"))
        assertEquals("back to a party", "PARTY", ChatGroupDefault.next(Group.RAID, Group.PARTY, "RAID"))
    }

    @Test fun leavingOrADisbandGoesBackToSay() {
        assertEquals("SAY", ChatGroupDefault.next(Group.PARTY, Group.SOLO, "PARTY"))
        assertEquals("SAY", ChatGroupDefault.next(Group.RAID, Group.SOLO, "RAID"))
        assertNull("a pick of its own stays", ChatGroupDefault.next(Group.PARTY, Group.SOLO, "GUILD"))
        assertNull(ChatGroupDefault.next(Group.PARTY, Group.SOLO, "SAY"))
        assertNull(ChatGroupDefault.next(Group.PARTY, Group.SOLO, "CHANNEL:1"))
    }

    @Test fun aPickByHandStaysWhileTheGroupIsTheSame() {
        for (t in listOf("SAY", "GUILD", "YELL", "CHANNEL:2", "PARTY")) assertNull(ChatGroupDefault.next(Group.PARTY, Group.PARTY, t))
        assertNull(ChatGroupDefault.next(Group.RAID, Group.RAID, "PARTY"))
        assertNull(ChatGroupDefault.next(Group.SOLO, Group.SOLO, "GUILD"))
    }

    @Test fun theAppsStartAlreadyGroupedStartsOnParty() {
        assertEquals("PARTY", ChatGroupDefault.next(null, Group.PARTY, "SAY"))
        assertEquals("RAID", ChatGroupDefault.next(null, Group.RAID, "SAY"))
        assertNull("solo at the start: Say as before", ChatGroupDefault.next(null, Group.SOLO, "SAY"))
    }

    @Test fun whispersNeverMove() {
        for ((a, b) in listOf(Group.SOLO to Group.PARTY, Group.SOLO to Group.RAID, Group.PARTY to Group.SOLO, null to Group.PARTY)) {
            assertNull(ChatGroupDefault.next(a, b, "WHISPER"))
            assertNull(ChatGroupDefault.next(a, b, "REPLY"))
        }
    }
}

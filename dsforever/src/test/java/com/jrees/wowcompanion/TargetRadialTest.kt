package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** THE CONTEXT RADIAL'S PAGES (the user, 2026-11-07: "no more drop down menus ... including when selecting more make another radial") */
class TargetRadialTest {
    private fun e(t: String, k: String = t.replace(" ", ""), sub: List<PlayerMenu.Entry>? = null, on: Boolean = true) =
        PlayerMenu.Entry(t, if (sub != null) null else 1, on, null, false, sub, key = k)
    private fun labels(s: List<TargetRadial.Slice?>?) = s!!.map { it?.label }

    private val raid = listOf("Star", "Circle", "Diamond", "Triangle", "Moon", "Square", "Cross", "Skull").mapIndexed { i, n -> e(n, "RaidTarget${i + 1}") }

    @Test fun theRootRingKeepsItsPlacesAndMoreTakesTheRest() {
        val items = listOf(PlayerMenu.Entry("Brannoc", null, true, null, true, null), e("Set Focus"), e("Whisper"), e("Inspect"), e("Invite"),
            e("Trade"), e("Follow"), e("Duel"), e("Add Friend"), e("Raid Target Icon", "RaidTarget", raid), e("Report Player"), e("Uninvite"))
        val root = TargetRadial.slices(items)
        assertEquals(listOf("Whisper", "Invite", "Trade", "Inspect", "Follow", "Duel", "Add Friend", "More"), labels(root))
        assertTrue(root!![7]!!.more)
        // More: the rest in the menu's order; the sub-menu opens its own wheel
        val more = TargetRadial.slices(items, TargetRadial.Page(more = true))
        assertEquals(listOf("Set Focus", "Raid Target Icon", "Report Player", "Uninvite", null, null, null, null), labels(more))
        assertEquals(TargetRadial.Page(sub = "Raid Target Icon"), more!![1]!!.next)
        assertEquals(listOf("Star", "Circle", "Diamond", "Triangle", "Moon", "Square", "Cross", "Skull"),
            labels(TargetRadial.slices(items, TargetRadial.Page(sub = "Raid Target Icon"))))
    }

    /** the user, 2026-12-07: "I also think that if menus are grayed out that things that are available shouldnt be buried behind
     *  "More"": the greyed entries (an enemy's Invite / Trade / Inspect / Add Friend, out of range) give their places to the available
     *  ones; they go behind them, into More */
    @Test fun greyedEntriesNeverPushAvailableOnesIntoMore() {
        val items = listOf(e("Whisper"), e("Invite", on = false), e("Trade", on = false), e("Inspect", on = false), e("Follow"),
            e("Duel"), e("Add Friend", on = false), e("Set Focus"), e("Raid Target Icon", "RaidTarget", raid), e("Report Player"),
            e("Promote to Party Leader", "Promote"), e("Uninvite"), e("Copy Name", on = false))
        val root = TargetRadial.slices(items)!!
        // the six available entries ... in their kit places where they have one, the menu's order for the free places; More last
        assertEquals(listOf("Whisper", "Set Focus", "Raid Target Icon", "Report Player", "Follow", "Duel", "Promote to Party Leader", "More"),
            labels(root))
        assertTrue(root.take(7).all { it!!.enabled })
        // More: the one available entry left over FIRST, then every greyed one in the menu's order
        val more = TargetRadial.slices(items, TargetRadial.Page(more = true))!!
        assertEquals(listOf("Uninvite", "Invite", "Trade", "Inspect", "Add Friend", "Copy Name", null, null), labels(more))
        assertTrue(more[0]!!.enabled)
        assertTrue(more.drop(1).filterNotNull().none { it.enabled })
    }

    @Test fun greyedEntriesKeepTheirPlacesWhenEveryAvailableOneFits() {
        val items = listOf(e("Whisper"), e("Invite", on = false), e("Trade", on = false), e("Follow"), e("Set Focus"), e("Copy Name", on = false))
        // three available entries and three greyed: all fit; the greyed keep their kit places (Invite 1, Trade 2), the rest fill in
        assertEquals(listOf("Whisper", "Invite", "Trade", "Set Focus", "Follow", "Copy Name", null, null), labels(TargetRadial.slices(items)))
        assertNull(TargetRadial.slices(items, TargetRadial.Page(more = true)))
    }

    @Test fun aSubMenuAndMorePagesListAvailableFirst() {
        // a sub-menu that fits one wheel keeps the game's order (each raid icon in its place); a longer one lists available first
        val icons = listOf(e("Star", "RaidTarget1", on = false), e("Circle", "RaidTarget2"), e("Diamond", "RaidTarget3", on = false), e("Moon", "RaidTarget5"))
        assertEquals(listOf("Star", "Circle", "Diamond", "Moon", null, null, null, null),
            labels(TargetRadial.slices(listOf(e("Raid Target Icon", "RaidTarget", icons)), TargetRadial.Page(sub = "Raid Target Icon"))))
        val long = (1..6).map { e("Off $it", on = false) } + (1..6).map { e("On $it") }
        assertEquals(listOf("On 1", "On 2", "On 3", "On 4", "On 5", "On 6", "Off 1", "More"),
            labels(TargetRadial.slices(listOf(e("Sub", "Sub", long)), TargetRadial.Page(sub = "Sub"))))
        // a long More: page after page, every available entry before any greyed one
        val many = (1..10).map { e("Grey $it", on = false) } + (1..12).map { e("Live $it") }
        val p1 = TargetRadial.slices(many, TargetRadial.Page(more = true))!!
        assertEquals(listOf("Live 8", "Live 9", "Live 10", "Live 11", "Live 12", "Grey 1", "Grey 2", "More"), labels(p1))
        assertEquals((1..7).map { "Live $it" } + "More", labels(TargetRadial.slices(many)))
        assertEquals(listOf("Grey 1", "Grey 2"), TargetRadial.availableFirst(many).drop(12).take(2).map { it.text })
    }

    @Test fun oneLeftOverTakesTheLastSliceItself() {
        val items = listOf(e("Whisper"), e("Invite"), e("Trade"), e("Inspect"), e("Follow"), e("Duel"), e("Add Friend"), e("Set Focus"))
        assertEquals(listOf("Whisper", "Invite", "Trade", "Inspect", "Follow", "Duel", "Add Friend", "Set Focus"), labels(TargetRadial.slices(items)))
        assertNull(TargetRadial.slices(items, TargetRadial.Page(more = true)))         // no More page: gone
    }

    @Test fun aLongMoreChainsMore() {
        val items = (1..20).map { e("Entry $it") }
        val root = TargetRadial.slices(items)!!
        assertEquals("More", root[7]!!.label)
        val p1 = TargetRadial.slices(items, TargetRadial.Page(more = true))!!
        assertEquals("Entry 8", p1[0]!!.label)
        assertEquals("More", p1[7]!!.label)
        assertEquals(TargetRadial.Page(more = true, offset = 7), p1[7]!!.next)
        val p2 = TargetRadial.slices(items, p1[7]!!.next!!)!!
        assertEquals(listOf("Entry 15", "Entry 16", "Entry 17", "Entry 18", "Entry 19", "Entry 20", null, null), labels(p2))
    }

    @Test fun theIconsFollowTheEntries() {
        assertEquals("whisper", MenuIcons.keyOf("Whisper", "Whisper"))
        assertEquals("uninvite", MenuIcons.keyOf("Uninvite", "Uninvite"))
        assertEquals("invite", MenuIcons.keyOf("InviteParty", "Invite"))
        assertEquals("raid8", MenuIcons.keyOf("RaidTarget8", "Skull"))
        assertEquals("raidtarget", MenuIcons.keyOf("RaidTarget", "Raid Target Icon"))
        assertNull(MenuIcons.keyOf("ClearFocus", "Clear Focus"))
        assertEquals("setfocus", MenuIcons.keyOf("SetFocus", "Set Focus"))
    }

    /** Quests q56 (the user, 2026-11-13: "The pet inspect radial should include some of the pet actions like dismiss or feed pet") */
    @Test fun thePetsActionsLeadItsWheelWithTheirOwnIcons() {
        val doc = org.json.JSONArray(
            """[{"t":"Feed Pet","k":"PetFeed","sc":5,"en":1,"ic":132165},{"t":"Dismiss Pet","k":"PetDismiss","sc":6,"en":1,"ic":136095},""" +
            """{"t":"Mend Pet","k":"PetMend","sc":8,"en":1,"ic":132179},{"t":"Beast Training","k":"PetTrain","sc":9,"en":0,"ic":132162},""" +
            """{"t":"Set Focus","k":"SetFocus","sc":3,"en":1}]""")
        val items = PlayerMenu.parse(doc)
        assertEquals(listOf(132165, 136095, 132179, 132162, null), items.map { it.icon })
        assertEquals(listOf(5, 6, 8, 9, 3), items.map { it.secure })
        assertEquals("pfocus", items[0].secureRow)
        val root = TargetRadial.slices(items)!!
        assertEquals(listOf("Feed Pet", "Dismiss Pet", "Mend Pet", "Beast Training", "Set Focus", null, null, null), labels(root))
        assertEquals("icon:132165", root[0]!!.menu)
        assertEquals("setfocus", root[4]!!.menu)
        assertEquals(false, root[3]!!.enabled)
        assertTrue(MenuIcons.has("icon:132165"))
        assertEquals(132165, MenuIcons.spec("icon:132165")!!.base)
        assertTrue(!MenuIcons.has("icon:0") && !MenuIcons.has("icon:x") && !MenuIcons.has(null) && MenuIcons.has("whisper"))
        // a pet key is no game menu icon of ours (no mix-up with Dismiss / Trade / Follow)
        for (k in listOf("PetFeed", "PetDismiss", "PetMend", "PetTrain")) assertNull(MenuIcons.keyOf(k, k))
    }

    /** the user, 2026-11-16: "the control sticks arent working on the party inspect radials, they are still walking and looking around":
     *  every opener aims with the sticks; Party mode's KEYS wheel reads no buttons itself (the PartyPad's `key` brings them: no press twice) */
    @Test fun everyOpenerAimsWithTheSticksAndKeysTakesNoButtons() {
        assertEquals(TargetRadial.Reads(sticks = true, buttons = false), TargetRadial.reads(TargetRadialView.Input.KEYS))
        assertEquals(TargetRadial.Reads(sticks = true, buttons = true), TargetRadial.reads(TargetRadialView.Input.READ))
        assertEquals(TargetRadial.Reads(sticks = true, buttons = true, leftAims = false), TargetRadial.reads(TargetRadialView.Input.HOLD))
    }

    /** the user, 2026-12-07: "when opening another players interact menu sometimes they move out of range and I cant follow them
     *  because my left stick is stopped when its open, I need to be able to move still": the TARGET wheel (HOLD) leaves its left stick
     *  to the game (Radial r32 passes it on: the character walks) and aims with the right stick and the D-pad; the portrait (READ) and
     *  Party mode's (KEYS) wheels keep both sticks aiming */
    @Test fun theTargetWheelsLeftStickWalksNotAims() {
        assertEquals(false, TargetRadial.reads(TargetRadialView.Input.HOLD).leftAims)
        assertEquals(true, TargetRadial.reads(TargetRadialView.Input.READ).leftAims)
        assertEquals(true, TargetRadial.reads(TargetRadialView.Input.KEYS).leftAims)
        assertEquals(true, TargetRadial.reads(TargetRadialView.Input.HOLD).sticks)        // the right stick still aims
    }

    /** Quests q66: a Whisper from the wheels goes to the game's full name (fnm, "Name-Realm" for another realm) when the Chat room can
     *  send it; a name it refuses ("First Last-Realm"), or no fnm (an add-on before q66), keeps the bare nm */
    @Test fun whisperGoesToTheFullNameTheChatRoomCanSend() {
        fun doc(nm: String, fnm: String?) = org.json.JSONObject().put("nm", nm).apply { if (fnm != null) put("fnm", fnm) }
        assertEquals("Kaelis-Stormrage", TargetRadial.tellName(doc("Kaelis", "Kaelis-Stormrage")))
        assertEquals("Kaelis", TargetRadial.tellName(doc("Kaelis", "Kaelis")))
        assertEquals("Kaelis", TargetRadial.tellName(doc("Kaelis", null)))
        assertEquals("Mylie Cyriss", TargetRadial.tellName(doc("Mylie Cyriss", "Mylie Cyriss-Stormrage")))
        assertEquals("Kaelis", TargetRadial.name(doc("Kaelis", "Kaelis-Stormrage")))     // the title keeps the name
    }
}

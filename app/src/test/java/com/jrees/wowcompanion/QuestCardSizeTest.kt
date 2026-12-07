package com.jrees.wowcompanion

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * r1556, HOME'S QUEST CARD'S SIZES (the user, 2026-12-02: "I HATE that I cant minimioze the quests like I used to, give me a 3rd option
 * to make it be able to only show the quest name"), since 2026-12-03 ONE S / M / L SETTING (the user's pick "One S / M / L setting"):
 * the old fold still reads (a record that never chose a size: folded = S, full = M); the edit menus' S / M / L; Reset clears both keys.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class QuestCardSizeTest {
    private val app get() = RuntimeEnvironment.getApplication()
    /** the prefs HomeSettings holds (init keeps the first test's: write the very file it reads) */
    private fun prefs(): SharedPreferences =
        HomeSettings::class.java.getDeclaredField("prefs").apply { isAccessible = true }.get(null) as SharedPreferences

    @Before fun fresh() {
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app)
        prefs().edit().clear().commit()
    }

    @Test fun theOldFoldMigratesIntoTheOneSize() {
        // the kit's flags per look: full = every line, one line = collapsed keeping its line, name = the title row only
        assertFalse(QuestCardSize.FULL.collapsed)
        assertTrue(QuestCardSize.LINE.collapsed && QuestCardSize.LINE.keepLine)
        assertTrue(QuestCardSize.NAME.collapsed && !QuestCardSize.NAME.keepLine)
        // a record that never chose a size: the old fold decides (full = M, one line / name = S); a chosen size stays
        val l = HomeSettings.layout
        assertEquals(null, l.cardSize)
        assertEquals(HomeLayout.ModSize.M, QuestCardSize.homeSize(l.cardSize, HomeSettings.questSize))
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, true).commit()
        assertEquals("the b124 fold: S", HomeLayout.ModSize.S, QuestCardSize.homeSize(l.cardSize, HomeSettings.questSize))
        HomeSettings.questSize = QuestCardSize.NAME
        assertEquals("r1556's name only: S", HomeLayout.ModSize.S, QuestCardSize.homeSize(l.cardSize, HomeSettings.questSize))
        assertEquals("a new L stays L", HomeLayout.ModSize.L, QuestCardSize.homeSize(HomeLayout.ModSize.L, HomeSettings.questSize))
        // the record keeps a chosen size through its text, and only once chosen
        val chosen = l.copy(cardSize = HomeLayout.ModSize.L)
        assertEquals(chosen, HomeLayoutJson.parse(HomeLayoutJson.json(chosen)))
        assertFalse(HomeLayoutJson.json(l).contains("csize"))
    }

    // ---- fix/card-three-looks (the user, 2026-12-06: "it should have the 3 settings the no line single line or all details on taps")

    @Test fun theTapCyclesNameLineAllDetails() {
        val S = HomeLayout.ModSize.S; val M = HomeLayout.ModSize.M
        assertEquals(QuestCardSize.LINE, QuestCardSize.NAME.next)
        assertEquals(QuestCardSize.FULL, QuestCardSize.LINE.next)
        assertEquals(QuestCardSize.NAME, QuestCardSize.FULL.next)
        // a page on S (its one line): tap -> all details -> the name -> one line, the size written in step (an older build reads it)
        var p = HomeLayout(cardSize = S)
        val looks = ArrayList<QuestCardSize>(); val sizes = ArrayList<HomeLayout.ModSize?>()
        repeat(4) { looks.add(QuestCardSize.homeLook(p, QuestCardSize.FULL)); sizes.add(p.cardSize); p = QuestCardSize.tap(p, QuestCardSize.FULL) }
        assertEquals(listOf(QuestCardSize.LINE, QuestCardSize.FULL, QuestCardSize.NAME, QuestCardSize.LINE), looks)
        assertEquals(listOf(S, M, S, S), sizes)
        // an old record (nothing chosen) on the old fold: its look, then the next one
        val old = HomeLayout()
        assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(old, QuestCardSize.FULL))
        assertEquals(QuestCardSize.NAME, QuestCardSize.homeLook(QuestCardSize.tap(old, QuestCardSize.FULL), QuestCardSize.FULL))
        assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(QuestCardSize.tap(old, QuestCardSize.LINE), QuestCardSize.LINE))
    }

    @Test fun theStoredSizesKeepTheirLook() {
        // nobody's card changes on the upgrade: a stored S is the one line, a stored M all details, L all details in the bigger type
        for (fold in QuestCardSize.values()) {
            assertEquals(QuestCardSize.LINE, QuestCardSize.homeLook(HomeLayout(cardSize = HomeLayout.ModSize.S), fold))
            assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(HomeLayout(cardSize = HomeLayout.ModSize.M), fold))
            assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(HomeLayout(cardSize = HomeLayout.ModSize.L), fold))
        }
        // never chosen: the old fold as today (folded = the one line, full = all details)
        assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(HomeLayout(), QuestCardSize.FULL))
        assertEquals(QuestCardSize.LINE, QuestCardSize.homeLook(HomeLayout(), QuestCardSize.LINE))
        assertEquals(QuestCardSize.LINE, QuestCardSize.homeLook(HomeLayout(), QuestCardSize.NAME))
        // Edit Home's size row moves a look that no longer fits it: M -> all details, S from all details -> the one line; S keeps a name
        val name = HomeLayout(cardSize = HomeLayout.ModSize.S, cardLook = QuestCardSize.NAME)
        assertEquals(QuestCardSize.NAME, QuestCardSize.homeLook(name, QuestCardSize.FULL))
        assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(name.copy(cardSize = HomeLayout.ModSize.M), QuestCardSize.FULL))
        assertEquals(QuestCardSize.NAME, QuestCardSize.homeLook(name.copy(cardSize = HomeLayout.ModSize.M).copy(cardSize = HomeLayout.ModSize.S), QuestCardSize.FULL))
        assertEquals(QuestCardSize.LINE, QuestCardSize.homeLook(HomeLayout(cardSize = HomeLayout.ModSize.S, cardLook = QuestCardSize.FULL), QuestCardSize.FULL))
    }

    @Test fun lStaysLOnATap() {
        for (look in listOf(null) + QuestCardSize.values()) {
            val l = HomeLayout(cardSize = HomeLayout.ModSize.L, cardLook = look)
            assertEquals("L is all details", QuestCardSize.FULL, QuestCardSize.homeLook(l, QuestCardSize.NAME))
            assertEquals("a tap at L changes nothing", l, QuestCardSize.tap(l, QuestCardSize.NAME))
        }
        assertTrue(QuestCardSize.scale(HomeLayout.ModSize.L) > QuestCardSize.scale(HomeLayout.ModSize.S))
        assertEquals(QuestCardSize.scale(HomeLayout.ModSize.S), QuestCardSize.scale(HomeLayout.ModSize.M), 0f)
    }

    @Test fun theLookIsKeptPerPageAcrossRestarts() {
        // the In combat page's tap: its own look, the Out of combat page's untouched; through the record's text and the store
        val rec = HomeSettings.layout
        val t = HomeTab.COMBAT
        var r = rec
        // four taps, each saved: all details -> the name -> one line -> all details -> the name
        repeat(4) { r = r.withTab(t, QuestCardSize.tap(r.forTab(t), QuestCardSize.FULL)) }
        HomeSettings.saveLayout(r)
        val back = HomeLayoutJson.parse(HomeLayoutJson.json(HomeSettings.layout))
        assertEquals(QuestCardSize.NAME, QuestCardSize.homeLook(back.forTab(t), QuestCardSize.FULL))
        assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(back.forTab(HomeTab.OUT), QuestCardSize.FULL))
        assertEquals(back, HomeLayoutJson.parse(HomeLayoutJson.json(back, full = true)))
        // a restart: the store read again from its prefs
        HomeSettings.init(app)
        assertEquals(QuestCardSize.NAME, QuestCardSize.homeLook(HomeSettings.layout.forTab(t), QuestCardSize.FULL))
        // a record that never tapped writes no look (a Classic record's text is unchanged)
        assertFalse(HomeLayoutJson.json(HomeLayout()).contains("clook"))
    }

    @Test fun theOldFoldReadsAsTheOneLineSize() {
        assertEquals(QuestCardSize.FULL, QuestCardSize.stored(null, false))
        assertEquals(QuestCardSize.LINE, QuestCardSize.stored(null, true))
        assertEquals(QuestCardSize.NAME, QuestCardSize.stored("NAME", true))
        assertEquals("a word it does not know: the old fold", QuestCardSize.LINE, QuestCardSize.stored("HUGE", true))
        // an install that folded the card under the boolean (b124 - 1555) comes up on the one line size, unfolded on full
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, true).commit()
        assertEquals(QuestCardSize.LINE, HomeSettings.questSize)
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, false).commit()
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
        // written: the size, and the old fold beside it for an older build (name = folded)
        HomeSettings.questSize = QuestCardSize.NAME
        assertEquals("NAME", prefs().getString(HomeSettings.KEY_QUEST_SIZE, null))
        assertTrue(prefs().getBoolean(HomeSettings.KEY_QUEST_MIN, false))
        HomeSettings.questSize = QuestCardSize.FULL
        assertFalse(prefs().getBoolean(HomeSettings.KEY_QUEST_MIN, true))
        // once a size is stored the old key no longer decides
        prefs().edit().putBoolean(HomeSettings.KEY_QUEST_MIN, true).commit()
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
    }

    @Test fun theBoxsEaseDrawsTheBiggerLookUntilItLands() {
        val line = 100f; val name = 60f
        assertEquals(QuestCardSize.FULL, QuestCardSize.FULL.look(60f, line, name))
        // one line: full while still shrinking from full, its own look once landed (or growing from the name)
        assertEquals(QuestCardSize.FULL, QuestCardSize.LINE.look(140f, line, name))
        assertEquals(QuestCardSize.LINE, QuestCardSize.LINE.look(100f, line, name))
        assertEquals(QuestCardSize.LINE, QuestCardSize.LINE.look(70f, line, name))
        // name: the one line look fading while the box eases down to the title row; the title row ALONE once it lands (no ghost line)
        assertEquals(QuestCardSize.LINE, QuestCardSize.NAME.look(90f, line, name))
        assertEquals(QuestCardSize.NAME, QuestCardSize.NAME.look(60f, line, name))
        assertEquals(QuestCardSize.NAME, QuestCardSize.NAME.look(60.4f, line, name))
        assertEquals(QuestCardSize.FULL, QuestCardSize.NAME.look(130f, line, name))
    }

    @Test fun theKitsHeightsStepDown() {
        val q = UiKit.QuestCard("Wolves Across the Border", 6, android.graphics.Color.WHITE,
            listOf("Den burned: 0/1" to false, "Torch lit: 0/1" to false), number = 1)
        val s = UiKit.CARD_HOME_SCALE
        val h = QuestCardSize.values().map { UiKit.questCardHeight(q, s, collapsed = it.collapsed, keepLine = it.keepLine) }
        assertTrue("full > one line > name ($h)", h[0] > h[1] && h[1] > h[2])
        assertEquals((UiKit.CARD_PAD * 2f + UiKit.CARD_TITLE) * s, h[2], 0.01f)
    }

    @Test fun theEditMenusOfferTheOneSize() {
        val l = HomeSettings.layout
        for (stop in listOf(EditStop.MAP, EditStop.QUEST)) {
            val rows = HomeWidgetMenus.rows(stop, l, HomeWidgetMenus.Values(cardSize = QuestCardSize.NAME))
            assertTrue("the old fold's row is gone", rows.none { it.key == "fold" })
            val row = rows.single { it.key == HomeEditModel.K_CARD_SIZE }
            assertEquals(listOf("S", "M", "L"), row.words)
            assertEquals("never chosen, folded: S lit", 0, row.picked)
            assertEquals("chosen: its own", 2, HomeWidgetMenus.rows(stop, l.copy(cardSize = HomeLayout.ModSize.L),
                HomeWidgetMenus.Values(cardSize = QuestCardSize.NAME)).single { it.key == HomeEditModel.K_CARD_SIZE }.picked)
        }
    }

    @Test fun resetPutsTheCardBackToFull() {
        for (k in listOf(HomeSettings.KEY_QUEST_SIZE, HomeSettings.KEY_QUEST_MIN)) {
            val r = ResetPlan.ruleOf("home", k)
            assertEquals("$k is one of Home's layouts", ResetPlan.Kind.LAYOUTS, r?.kind)
        }
        val gone = ResetPlan.prefKeys("home", setOf(HomeSettings.KEY_QUEST_SIZE, HomeSettings.KEY_QUEST_MIN, "unrelated"),
            setOf(ResetPlan.Kind.LAYOUTS), null, true)
        assertTrue("both keys cleared by a layouts reset ($gone)", HomeSettings.KEY_QUEST_SIZE in gone && HomeSettings.KEY_QUEST_MIN in gone)
        // cleared: the card is full again
        HomeSettings.questSize = QuestCardSize.NAME
        prefs().edit().apply { for (k in gone) remove(k) }.commit()
        assertEquals(QuestCardSize.FULL, HomeSettings.questSize)
    }
}

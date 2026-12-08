package com.jrees.wowcompanion

import com.jrees.wowcompanion.SingleRound2.DetailAct
import com.jrees.wowcompanion.SingleRound2.Stop
import com.jrees.wowcompanion.SingleRound2.Stop.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * SINGLE SCREEN MODE, the user's picks on the int/1602 questions (every one "A"):
 *  - Q2: A on an aura (or Mail) in the map sheet shows its details IN THE SIDE COLUMN; Home's own aura sheet and mail card never open
 *    while Home's page is not drawn (the controller never held by something unseen)
 *  - Q3: a tap on the docked chat opens the chat sheet, which has a Type button (A, or a touch on it)
 *  - Q4: the quest dock's tap follows Home's S / M card size - one setting for both screens - and the dock hugs the card
 * Two screens: none of the hooks is set (mapSheetCols 0, restElsewhere false, onDockChatTap null, the dock never laid).
 */
class SingleNextPicksTest {
    private fun src(name: String): String {
        val rel = "companion/app/src/main/java/com/jrees/wowcompanion/$name"
        return listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    }
    private fun asset(name: String): String {
        val rel = "companion/app/src/main/assets/companion/$name"
        return listOf(File(rel), File("../$rel"), File("../../$rel")).first { it.isFile }.readText()
    }

    // ---------------------------------------------------------------- Q2: the column's details

    @Test fun aAndBOnTheColumn() {
        val b = Stop(Kind.BUFF, 2); val d = Stop(Kind.DEBUFF, 0); val mail = Stop(Kind.MAIL); val cal = Stop(Kind.CAL)
        // A on an aura: its details; A again: Remove (the bottom sheet's A)
        assertEquals(DetailAct.OPEN, SingleRound2.detailKey(false, b, "PAD1"))
        assertEquals(DetailAct.REMOVE, SingleRound2.detailKey(true, b, "PAD1"))
        assertEquals(DetailAct.REMOVE, SingleRound2.detailKey(true, d, "PAD1"))      // refused with the bottom's words in HomeView
        // A on Mail: its details open / shut (never Home's mail card)
        assertEquals(DetailAct.OPEN, SingleRound2.detailKey(false, mail, "PAD1"))
        assertEquals(DetailAct.CLOSE, SingleRound2.detailKey(true, mail, "PAD1"))
        // B shuts the details first; B with none: the bottom screen's own B (off the column)
        assertEquals(DetailAct.CLOSE, SingleRound2.detailKey(true, b, "PAD2"))
        assertEquals(DetailAct.PASS, SingleRound2.detailKey(false, b, "PAD2"))
        // the Calendar's A (its room) and the D-pad pass on
        assertEquals(DetailAct.PASS, SingleRound2.detailKey(false, cal, "PAD1"))
        assertEquals(DetailAct.PASS, SingleRound2.detailKey(true, b, "PADDLEFT"))
        assertEquals(DetailAct.PASS, SingleRound2.detailKey(false, Stop.MAP, "PAD1"))
    }

    @Test fun theDetailsFollowLeftAndRightAlongTheAuras() {
        val b0 = Stop(Kind.BUFF, 0); val b1 = Stop(Kind.BUFF, 1); val d0 = Stop(Kind.DEBUFF, 0)
        assertTrue(SingleRound2.detailAfterWalk(true, b0, b1))
        assertTrue(SingleRound2.detailAfterWalk(true, b1, d0))
        assertFalse(SingleRound2.detailAfterWalk(true, b0, Stop.MAP))
        assertFalse(SingleRound2.detailAfterWalk(true, d0, Stop(Kind.MAIL)))
        assertFalse(SingleRound2.detailAfterWalk(true, Stop(Kind.MAIL), Stop(Kind.CAL)))
        assertFalse(SingleRound2.detailAfterWalk(false, b0, b1))
    }

    @Test fun theTooltipWrapsAtTheColumnWidthNeverShrinks() {
        val m: (String) -> Float = { it.length * 10f }
        assertEquals(listOf("Increases", "attack power", "by 55."), SingleRound2.wrap("Increases attack power by 55.", 120f, m))
        assertEquals(listOf("one", "", "two"), SingleRound2.wrap("one\n\ntwo", 120f, m))
        // a word longer than the line: cut with an ellipsis, every line within the width
        val long = SingleRound2.wrap("Supercalifragilisticexpialidocious ok", 120f, m)
        assertTrue(long.all { m(it) <= 120f }); assertTrue(long.first().endsWith("…"))
    }

    @Test fun theColumnsWiring() {
        val home = src("HomeView.kt")
        // A / B on the column go through detailKey before anything of the bottom screen's (the mail stop's own A never reached there)
        val key = home.substringAfter("fun fullKey(k: String) {").substringBefore("if (mailCur) {")
        assertTrue(key.contains("when (SingleRound2.detailKey(sheetDetail, at, k)) {"))
        assertTrue(key.contains("SingleRound2.DetailAct.REMOVE ->") && key.contains("if (removable(id)) remove(id!!)"))
        assertTrue(key.contains("sheetDetail = SingleRound2.detailAfterWalk(sheetDetail, at, to)"))
        // the column's data carries the details and a refused Remove's note
        assertTrue(home.contains("SheetSide(zoneText, b, d, cur, mailShows(), calShows(), mailCur, calCur, sheetDetailNow(now),"))
        assertTrue(home.contains("if (!sheetDetail || mapSheetCols <= 0) return null"))
        // never Home's own sheet / card on a page not drawn
        val show = home.substringAfter("fun show(debuff: Boolean, select: Int?) {").substringBefore("sel = select")
        assertTrue(show.contains("if (restElsewhere) {") && show.contains("return }"))
        assertTrue(home.contains("val o = open && mail?.on == true && !restElsewhere"))
        // leaving / entering the column drops the details
        assertTrue(home.contains("fun leaveFull() { fullCur = null; calCur = false; mailCur = false; sheetDetail = false;"))
        assertTrue(home.contains("if (mapSheetCols > 0) { sheetDetail = false; sheetAt(SingleRound2.sideEnter("))
        val host = src("CompanionHost.kt")
        assertTrue(host.contains("s.cursor, s.mail, s.cal, s.mailLit, s.calLit, det, (det as? SingleRound2.SideDetail.Aura)?.icon?.let { Icons.get(it) }, s.note)"))
        assertTrue("the card's time counts down", host.contains("docks?.sheetView?.postInvalidateDelayed(1000L)"))
        // the column draws the details at the type scale (no auto-fit)
        val r2 = src("SingleRound2.kt").substringAfter("private fun drawDetail(")
        assertTrue(r2.contains("SingleType.TITLE") && r2.contains("SingleType.SMALL") && r2.contains("SingleType.BODY"))
        assertFalse(r2.substringBefore("private fun aGlyph").contains("textSize -="))
    }

    // ---------------------------------------------------------------- Q3: the docked chat's tap, Type

    @Test fun theChipsNeverRunUnderType() {
        val w = listOf(61f, 80f, 80f, 106f, 66f, 84f)
        assertEquals(0..5, SingleRound2.chipsShown(w, 32f, 600f, 0))
        // too narrow: the last chips go, the lit one stays (chips before it go when it is near the end)
        val r = SingleRound2.chipsShown(w, 32f, 400f, 0)
        assertEquals(0, r.first); assertTrue(r.last < 5)
        val lit = SingleRound2.chipsShown(w, 32f, 300f, 5)
        assertTrue(5 in lit)
        val end = 32f + lit.sumOf { w[it].toDouble() }.toFloat() + 8f * (lit.last - lit.first)
        assertTrue(end <= 300f)
    }

    @Test fun theChatWiring() {
        val home = src("HomeView.kt")
        assertTrue(home.contains("if (e.actionMasked == MotionEvent.ACTION_UP && !(docked(this) && onDockChatTap?.invoke() == true)) openRoom(Room.CHAT)"))
        val host = src("CompanionHost.kt")
        assertTrue(host.contains("homeView.onDockChatTap = {"))
        assertTrue(host.contains("if (SingleVision.round2 && room == Room.HOME) { if (!chatSheet) chatSheetSet(true, \"a tap on the docked chat\"); true } else false"))
        assertTrue(host.contains("\"PAD1\" -> { chatType(\"A\"); true }"))
        val type = host.substringAfter("private fun chatType(why: String) {").substringBefore("\n    }")
        assertTrue(type.contains("chatSheetSet(false, \"Type\")") && type.contains("InputSink.gameEnter()") && type.contains("homeView.openTypeTool(1)"))
        assertTrue(host.contains("chatTypeBox.set(SingleRound2.chatHead("))
        assertTrue(host.contains("d.sheetView.onTap = { kind, x, y -> if (kind == \"chat\" && chatTypeBox.contains(x, y))"))
        // the word is translated
        assertTrue(asset("i18n/es.json").contains("\"Type\": \"Escribir\""))
        assertTrue(asset("i18n/fr.json").contains("\"Type\": \"Écrire\""))
    }

    // ---------------------------------------------------------------- Q4 / 1609 "A": the quest dock draws Home's own look

    @Test fun theDockFollowsHomesLook() {
        // 1609 (the user's pick "A"): the dock draws the page's own look, so a tap cycles the same three looks as Home - the name ->
        // one line -> all details -> the name, every tap a change; L kept (all details, a tap changes nothing)
        var page = HomeLayout(cardSize = HomeLayout.ModSize.S, cardLook = QuestCardSize.NAME)
        val seen = mutableListOf<QuestCardSize>()
        repeat(4) { seen.add(QuestCardSize.homeLook(page, QuestCardSize.FULL)); page = QuestCardSize.tap(page, QuestCardSize.FULL) }
        assertEquals(listOf(QuestCardSize.NAME, QuestCardSize.LINE, QuestCardSize.FULL, QuestCardSize.NAME), seen)
        val big = HomeLayout(cardSize = HomeLayout.ModSize.L)
        assertEquals(QuestCardSize.FULL, QuestCardSize.homeLook(big, QuestCardSize.FULL))
        assertEquals(big, QuestCardSize.tap(big, QuestCardSize.FULL))
        val home = src("HomeView.kt")
        assertTrue(home.contains("val look = (if (docked) dockCardLook() else cardLook()).look(h,"))
        val h = home.substringAfter("fun dockQuestH(fold: Boolean): Int? {").substringBefore("\n    }")
        assertTrue(h.contains("val look = dockCardLook()"))
        assertTrue(h.contains("UiKit.questCardHeight(q, dockCardScale(), collapsed = look.collapsed, keepLine = look.keepLine)"))
        assertTrue(home.contains("QuestCardSize.homeLook(HomeSettings.layout.forTab(tabNow()), HomeSettings.questSize)"))
        assertFalse(home.contains("QuestCardSize.shown(dockCardSize())"))
        // the tap writes the one record Home and the dock both read (both screens)
        assertTrue(home.contains("val to = QuestCardSize.tap(page, fold)") && home.contains("HomeSettings.saveLayout(rec.withTab(t, to))"))
    }
}

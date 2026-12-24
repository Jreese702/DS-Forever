package com.jrees.wowcompanion

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * issue 716 (a whisper to a player who is offline closed the composer as if it went): Chat.lua tells the app {type "chatt", op
 * "bounce", why "offline"} when the game answers the player's own whisper with "No player named ... is currently playing." The app
 * shows "Not delivered: that player isn't online" over Home's chat and the Chat room's log (NoticeModel's notice list), whatever the
 * checklist; the game's own line for it (bounce = true) shows on All / a Whisper tab even with System unticked; the whisper target
 * stays; a bounce is never an answer to any tap (ChatStream).
 */
class WhisperBounce716Test {
    private val src = listOf(File("../companion/app/src/main/java/com/jrees/wowcompanion"), File("companion/app/src/main/java/com/jrees/wowcompanion"))
        .first { it.isDirectory }

    private fun read(name: String) = File(src, name).readText()

    /** a function's body, cut at its first "\n    }\n" */
    private fun body(text: String, head: String): String {
        val at = text.indexOf(head)
        assertTrue("no $head", at >= 0)
        return text.substring(at, text.indexOf("\n    }\n", at))
    }

    // ---------------------------------------------------------------- the note

    @Test fun aBounceIsOneNoteOnTopThatFades() {
        val l = NoticeModel.bounce(emptyList(), 1_000L)
        assertEquals(1, l.size)
        assertEquals(NoticeModel.T_BOUNCE, l[0].t)
        assertEquals(null, l[0].who)
        assertEquals(1f, l[0].alpha(1_000L + 5_900L), 0f)
        assertEquals(0f, l[0].alpha(1_000L + NoticeModel.BOUNCE_HOLD_MS + NoticeModel.BNET_FADE_MS), 0f)
        assertTrue(NoticeModel.liveBnet(l, 1_000L + NoticeModel.BOUNCE_HOLD_MS + NoticeModel.BNET_FADE_MS).isEmpty())
    }

    @Test fun aSecondBounceReplacesTheFirstAndBnNoticesStayUnderIt() {
        val one = NoticeModel.bounce(emptyList(), 1_000L)
        val two = NoticeModel.bounce(one, 2_000L)
        assertEquals(1, two.size)
        assertEquals(2_000L, two[0].at)
        var bn = emptyList<NoticeModel.Bnet>()
        bn = NoticeModel.applyBnet(bn, JSONObject().put("type", "notice").put("kind", "bnet").put("id", "a").put("t", "on"), 10L)
        bn = NoticeModel.applyBnet(bn, JSONObject().put("type", "notice").put("kind", "bnet").put("id", "b").put("t", "off"), 20L)
        val mixed = NoticeModel.bounce(bn, 30L)
        assertEquals(NoticeModel.BNET_MAX, mixed.size)
        assertEquals(NoticeModel.T_BOUNCE, mixed[0].t)
        assertEquals("b", mixed[1].id)
    }

    @Test fun aNoticeDocumentNeverMakesABounce() {
        val l = NoticeModel.applyBnet(emptyList(),
            JSONObject().put("type", "notice").put("kind", "bnet").put("id", "x").put("t", "bounce"), 10L)
        assertTrue(l.isEmpty())
    }

    // ---------------------------------------------------------------- the stream: a bounce answers nothing

    /** Chat.lua's typed buffers: the cells land in [buf] / [tgt]; 15 and 23 answer when [deliver] is called */
    private inner class FakeChat {
        var buf = ""; var tgt = ""; var ty = "SAY"; var into = "body"
        var sentText: String? = null
        val queued = ArrayList<ChatStream.Heard>()
        var answer: ((ChatStream.Heard) -> Unit)? = null
        fun deliver() { while (queued.isNotEmpty()) answer?.invoke(queued.removeAt(0)) }
        fun heard(op: String) = ChatStream.Heard("chatt", op, true, null, ty, ChatStream.bytes(buf), ChatStream.hash(buf),
            ChatStream.bytes(tgt), ChatStream.hash(tgt), into)
        fun tap(c: Pair<String, Int>) {
            val (row, col) = c
            when {
                row == "chq" && col == ChatStream.TGT -> into = "tgt"
                row == "chq" && col == ChatStream.BODY -> { into = "body"; queued.add(heard("body")) }
                row == "chq" && col == ChatStream.CLEAR -> if (into == "tgt") tgt = "" else buf = ""
                row == "chq" && col == ChatStream.BACK -> if (into == "tgt") tgt = tgt.dropLast(1) else buf = buf.dropLast(1)
                row == "chq" && col == ChatStream.SEND -> { sentText = buf; buf = ""; queued.add(heard("send")) }
                row == "chq" && col == 22 -> ty = "WHISPER"
                row == "chq" && col in 16..21 -> {}
                row == "chs" && (col == 36 || col == 39) -> {}
                else -> {
                    val ch = when (row) { "chq" -> (col + 8).toChar(); "chr" -> (col + 48).toChar(); else -> (col + 88).toChar() }
                    if (into == "tgt") tgt += ch else buf += ch
                }
            }
        }
    }

    @Test fun aBounceIsNotAnAnswerAndTheSendStillGoes() {
        var clock = 0L
        val f = FakeChat()
        lateinit var s: ChatStream
        s = ChatStream({ cells, _ -> cells.forEach { f.tap(it) }; true }, { clock }, field = false)
        f.answer = { h -> s.heard(h) }
        val events = ArrayList<ChatStream.Event>()
        s.onEvent = { events.add(it) }
        assertTrue(s.setType("WHISPER"))
        assertTrue(s.setTarget("Nobodyhere"))
        assertTrue(s.setBody("hi"))
        f.deliver()
        assertTrue(s.send())
        assertTrue(s.sending)
        s.heard(ChatStream.Heard("chatt", "bounce", false, "offline", "WHISPER"))
        assertTrue("a bounce changes nothing", s.sending)
        assertTrue(events.isEmpty())
        clock += 100
        f.deliver()                                  // the check's real answer, then the send's
        f.deliver()
        assertEquals("hi", f.sentText)
        assertEquals(listOf<ChatStream.Event>(ChatStream.Event.Sent), events)
        assertEquals("the whisper target stays for a retry", "Nobodyhere", s.target)
        assertEquals("WHISPER", s.type)
    }

    // ---------------------------------------------------------------- Home's tail keeps the flag

    @Test fun homesTailKeepsTheBounceFlag() {
        val tail = HomeChatTail(keep = 3, counts = { it.bounce || false })
        val lines = JSONArray()
            .put(JSONObject().put("i", 1).put("ch", "system").put("text", "x").put("bounce", true))
            .put(JSONObject().put("i", 2).put("ch", "system").put("text", "y"))
        tail.update(JSONObject().put("s", 7L).put("lines", lines))
        assertTrue(tail.all[0].bounce)
        assertFalse(tail.all[1].bounce)
        assertTrue(tail.all.any { it.text == "x" })
    }

    // ---------------------------------------------------------------- the words

    @Test fun theNoteIsTranslated() {
        val dir = listOf("../companion/app/src/main/assets/companion/i18n", "companion/app/src/main/assets/companion/i18n")
            .map { File(it) }.first { it.isDirectory }
        Tr.load("es", File(dir, "es.json").readText())
        Tr.load("fr", File(dir, "fr.json").readText())
        assertEquals("No entregado: ese jugador no está conectado", Tr.t("Not delivered: that player isn't online", "es"))
        assertEquals("Non remis : ce joueur n'est pas en ligne", Tr.t("Not delivered: that player isn't online", "fr"))
    }

    // ---------------------------------------------------------------- the wiring (source pins)

    @Test fun theWiringIsInPlace() {
        val host = read("CompanionHost.kt")
        assertTrue(host.contains("op\") == \"bounce\""))
        assertTrue(host.contains("homeView.onBounce()"))
        val cv = read("ChatView.kt")
        assertFalse("sent() keeps the whisper target", body(cv, "private fun sent()").contains("whisperName"))
        assertTrue(body(cv, "private fun lineShows(").contains("l.bounce"))
        val hv = read("HomeView.kt")
        assertTrue(hv.contains("chatView.tabShows(l.ch, l.chan, l.person, l.bounce)"))
        assertTrue(hv.contains("chatView.tabShows(it.ch, it.chan, it.person, it.bounce)"))
        assertTrue(body(hv, "fun onBounce()").contains("NoticeModel.bounce("))
        val heard = body(read("ChatStream.kt"), "private fun hear(h: Heard) {")
        assertTrue(heard.lines()[1].trim().startsWith("if (h.op == \"bounce\") return"))
        val ui = read("UiKit.kt")
        assertTrue(ui.contains("Tr.t(\"Not delivered: that player isn't online\")"))
    }
}

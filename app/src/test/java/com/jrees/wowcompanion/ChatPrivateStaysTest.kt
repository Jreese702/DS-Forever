package com.jrees.wowcompanion

import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper

/**
 * WHAT IS WRITTEN TO ONE PERSON NEVER GOES OUT IN PUBLIC BY ITSELF (2026-12-23). The friend's whisper tab was open with words in the bar;
 * three other people wrote, the tab dropped out of the newest three, the room fell back to All and Send said the words in Say. On the real
 * [ChatView]: that case, and the other ways the chat moved under the words. The player's own pick of a tab moves it as before.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ChatPrivateStaysTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val taps = ArrayList<Pair<String, Int>>()
    private var lineN = 0
    private val friend = "WHISPER:Friendly"

    @Before @After fun clean() { ChatTabKeep.reset(); TalkKeep.reset() }

    private fun idle() = ShadowLooper.idleMainLooper()
    private fun whisper(who: String) = JSONObject().put("i", ++lineN).put("ch", "whisper").put("who", who).put("text", "hi").put("cls", "MAGE")
        .put("chan", "").put("idx", 0)

    private fun doc(vararg lines: JSONObject, s: Long = 77L, party: Boolean = false, guild: Boolean = true): JSONObject =
        JSONObject().put("v", "chat49").put("s", s).put("n", lineN).put("lines", JSONArray().apply { lines.forEach { put(it) } })
            .put("can", JSONObject().put("party", party).put("guild", guild).put("raid", false).put("chans", JSONArray()))

    private fun view(): ChatView {
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L); GameInput.gate.note(now)                   // the game is live
        val v = ChatView(app) { }
        v.tapper = { cells, _ -> taps += cells; true }
        Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(v, android.view.ViewGroup.LayoutParams(1240, 1000))
        v.measure(View.MeasureSpec.makeMeasureSpec(1240, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, 1240, 1000)
        return v
    }

    /** the friend's tab open, words to them in the bar */
    private fun writing(v: ChatView = view()): ChatView {
        v.update(doc(whisper("Friendly"))); idle()
        call(v, "openTab", friend, true)
        call(v, "setTyped", "between us only"); idle()
        assertEquals("WHISPER", field<String>(v, "type"))
        return v
    }

    private fun call(v: ChatView, name: String, vararg args: Any) {
        ChatView::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }.apply { isAccessible = true }.invoke(v, *args)
    }
    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: Any, name: String): T = v.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(v) as T

    private fun stillToFriend(v: ChatView, why: String) {
        assertEquals(why, "between us only", field<String>(v, "typed"))
        assertEquals(why, "WHISPER", field<String>(v, "type"))
        assertEquals(why, "Friendly", field<String>(v, "whisperName"))
        assertEquals(why, "→ Friendly", v.chipLabel())
    }

    @Test fun threeOthersWritingLeaveTheOpenTab() {
        val v = writing()
        for (who in listOf("Aaa", "Bbb", "Ccc")) { v.update(doc(whisper(who))); idle() }
        stillToFriend(v, "three others wrote")
        assertEquals(friend, v.tabFace().id)
        assertEquals("the three newest have their tabs too", listOf("WHISPER:Ccc", "WHISPER:Bbb", "WHISPER:Aaa", friend),
            v.tabFaces().map { it.id }.filter { it.startsWith("WHISPER:") })
        call(v, "doSend"); idle()
        assertEquals("Send goes to them", "Friendly", field<Pair<String, String>>(v, "sendingTo").second)
        assertFalse("chq" to ChatStream.TYPES.getValue("SAY") in taps.takeLast(3))
    }

    @Test fun thePlayersOwnPickOfATabStillMovesIt() {
        val v = writing()
        for (who in listOf("Aaa", "Bbb", "Ccc")) v.update(doc(whisper(who)))
        v.pickTab("GUILD"); idle()
        assertEquals("GUILD", field<String>(v, "type"))
        assertFalse("left: an older person's tab goes, as before", v.tabFaces().any { it.id == friend })
        v.pickTab("ALL"); idle()
        assertEquals("SAY", field<String>(v, "type"))
    }

    /** Home's list was drawn before the others wrote: the person picked on it opens, not All */
    @Test fun aPersonPickedOnHomesListOpens() {
        val v = view()
        v.update(doc(whisper("Friendly"), whisper("Aaa"), whisper("Bbb"), whisper("Ccc"))); idle()
        v.pickTab(friend); idle()
        assertEquals("Friendly", field<String>(v, "whisperName"))
        assertEquals("WHISPER", field<String>(v, "type"))
    }

    /** a /reload the player types and a logout both end in the game's bye */
    @Test fun aLogoutOrAReloadKeepsThePerson() {
        val v = writing()
        v.loggedOut(); idle()
        stillToFriend(v, "logged out")
        v.update(doc(whisper("Aaa"), s = 78L)); idle()
        stillToFriend(v, "back")
    }

    @Test fun withNothingWrittenALogoutStillEndsOnAll() {
        val v = writing()
        call(v, "setTyped", "")
        v.loggedOut(); idle()
        assertEquals("ALL", v.tabFace().id)
    }

    @Test fun aCharacterNamedKeepsThePerson() {
        val v = view()                                              // (the store is read as the room is made: the picks after it)
        ChatTabKeep.character("Alt-Realm"); ChatTabKeep.pick("GUILD"); ChatTabKeep.character("Main-Realm")
        writing(v)
        ChatTabKeep.character("Alt-Realm"); idle()                  // their kept tab is Guild
        stillToFriend(v, "another character")
        ChatTabKeep.character(null); idle()                         // named, the realm not known yet
        stillToFriend(v, "no character")
        v.update(doc(whisper("Aaa"), party = true)); idle()
        stillToFriend(v, "a group and a line later")
    }

    /** the kept Guild tab is not there yet; All sends to the friend meanwhile; the guild is learnt */
    @Test fun aKeptTabThatComesLaterDoesNotTakeTheWords() {
        val v = view()
        ChatTabKeep.character("Main-Realm"); ChatTabKeep.pick("GUILD"); ChatTabKeep.character(null)
        v.update(doc(whisper("Friendly"), guild = false)); idle()
        ChatTabKeep.character("Main-Realm"); idle()
        call(v, "chooseType", friend); call(v, "setTyped", "between us only"); idle()
        v.update(doc(guild = true)); idle()
        stillToFriend(v, "the guild came")
    }

    /** the remembered tab is the friend's, who has not written yet this login; the player writes to the guild on All; the friend writes */
    @Test fun wordsForTheGuildDoNotMoveToAPersonWhoseTabComesBack() {
        val v = view()
        ChatTabKeep.character("Main-Realm"); ChatTabKeep.pick(friend); ChatTabKeep.character(null)
        v.update(doc()); idle()
        ChatTabKeep.character("Main-Realm"); idle()
        assertEquals("ALL", v.tabFace().id)
        call(v, "chooseType", "GUILD"); call(v, "setTyped", "for the guild"); idle()
        v.update(doc(whisper("Friendly"))); idle()
        assertEquals("GUILD", field<String>(v, "type")); assertEquals("ALL", v.tabFace().id)
        assertEquals("for the guild", field<String>(v, "typed"))
        call(v, "setTyped", ""); v.update(doc(whisper("Friendly"))); idle()
        assertEquals("sent: it does not open late either", "ALL", v.tabFace().id)
    }

    /** the same with no target picked: words for Say when the kept Guild tab comes; with nothing written the tab opens as before */
    @Test fun wordsForSayDoNotMoveToALateGuildTab() {
        for (words in listOf("for everyone here", "")) {
            clean()
            val v = view()
            ChatTabKeep.character("Main-Realm"); ChatTabKeep.pick("GUILD"); ChatTabKeep.character(null)
            v.update(doc(guild = false)); idle()
            ChatTabKeep.character("Main-Realm"); idle()
            call(v, "setTyped", words); idle()
            v.update(doc(guild = true)); idle()
            assertEquals(words, if (words.isEmpty()) "GUILD" else "SAY", field<String>(v, "type"))
        }
    }

    /** the chip picked and nothing typed yet: the pick stands */
    @Test fun aTargetPickedWithTheChipStands() {
        val v = view()
        ChatTabKeep.character("Main-Realm"); ChatTabKeep.pick(friend); ChatTabKeep.character(null)
        v.update(doc()); idle()
        ChatTabKeep.character("Main-Realm"); idle()
        call(v, "chooseType", "GUILD"); idle()
        v.update(doc(whisper("Friendly"))); idle()
        assertEquals("GUILD", field<String>(v, "type")); assertEquals("ALL", v.tabFace().id)
    }

    @Test fun aRoomMadeAgainKeepsThePerson() {
        val v = writing()
        for (who in listOf("Aaa", "Bbb", "Ccc")) v.update(doc(whisper(who)))
        val kept = HashMap(v.keepUi()).apply { put("tab", friend); put("typed", "between us only") }
        val again = view()
        again.restoreUi(kept); idle()
        stillToFriend(again, "made again")
    }

    @Test fun homesFiltersKeepThePerson() {
        val v = writing()
        v.openFilters(); idle()
        assertEquals("ALL", v.tabFace().id)
        stillToFriend(v, "the checklist opened")
    }

    /** the picker is open on the friend and somebody else writes: A still picks the row it stood on */
    @Test fun thePickersRowsStandStill() {
        val v = view()
        v.update(doc(whisper("Friendly"))); idle()
        call(v, "setPicker", true)
        // Say, Yell, Guild, then the friend
        val row = 3
        v.update(doc(whisper("Aaa"), party = true)); idle()
        call(v, "chooseTarget", row); idle()
        assertEquals("Friendly", field<String>(v, "whisperName"))
        assertEquals("WHISPER", field<String>(v, "type"))
    }

    /**
     * a quick phrase after a /reload: the new add-on stands on Say with no person. It must learn both and say so before the phrase goes
     * (the app went by the old one's last word and tapped the phrase at once: "On my way" to a friend came out in Say)
     */
    @Test fun aQuickPhraseAfterAReloadWaitsForTheNewAddOn() {
        val v = writing()
        call(v, "setTyped", "")
        fun heard() {
            v.onDoc(JSONObject().put("type", "chatt").put("op", "body").put("ok", true).put("len", 0).put("h", 0)
                .put("tlen", 8).put("th", ChatStream.hash("Friendly")).put("ty", "WHISPER")); idle()
        }
        val stream = field<ChatStream>(v, "stream")
        heard()
        ChatStream::class.java.getDeclaredField("busyUntil").apply { isAccessible = true }.setLong(stream, 0L)
        v.update(doc(whisper("Friendly"), s = 78L)); idle()        // the new add-on's first document
        taps.clear()
        call(v, "fillQuick", 2); call(v, "doSend"); idle()
        assertFalse("not before the new add-on said where it stands: $taps", "chq" to 2 in taps)
        assertTrue("it is told Whisper", "chq" to ChatStream.TYPES.getValue("WHISPER") in taps)
        assertTrue("and the person", "chq" to ChatStream.TGT in taps)
    }
}

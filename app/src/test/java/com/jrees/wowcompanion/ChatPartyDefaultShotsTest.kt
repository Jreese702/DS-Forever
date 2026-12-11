package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.EditText
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import java.io.File

/**
 * THE CHAT FOLLOWS THE GROUP (the user, 2026-12-08: "When joining a party the default chat should swap to party, instead of say. I keep
 * typing not in party my accident."). The real ChatView fed Chat.lua's documents: joining a party puts the composer on Party, a raid on
 * Raid, leaving or a disband back on Say; a pick by hand stays until the group changes; a whisper stays a whisper; a start already
 * grouped starts on Party; a rebuild of the room (RoomKeep) is not a change. Only the app's own type moves (the add-on learns it as it
 * learns any type): no CVar, no edit box.
 *
 * The checks run always; PNGs when CHAT_SHOTS_DIR is set (CHAT_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "369dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ChatPartyDefaultShotsTest {
    private val out: File? = System.getenv("CHAT_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    @Before fun clean() {
        ChatFilter.reset(); ChatTabKeep.reset()
        System.getenv("CHAT_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    @After fun after() { ChatFilter.reset(); ChatTabKeep.reset() }

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }

    private fun idle() { ShadowLooper.idleMainLooper() }

    private var lineN = 0

    /** a chat document as Chat.lua sends it: one new line, and where the player can talk (party = IsInGroup, raid = IsInRaid) */
    private fun doc(party: Boolean, raid: Boolean = false, ch: String = "say", who: String = "Brannock", text: String = "hello"): JSONObject {
        val line = JSONObject().put("i", ++lineN).put("ch", ch).put("who", who).put("text", text).put("cls", "WARRIOR")
        val chans = JSONArray().put(JSONObject().put("i", 1).put("n", "General")).put(JSONObject().put("i", 2).put("n", "Trade"))
        return JSONObject().put("v", "chat43").put("s", 77L).put("n", lineN).put("lines", JSONArray().put(line))
            .put("can", JSONObject().put("party", party).put("guild", true).put("raid", raid).put("chans", chans))
    }

    private val taps = ArrayList<Pair<String, Int>>()

    /** the game is live: two documents ten seconds apart (InputGate's span), the newest now */
    private fun live() {
        val now = System.currentTimeMillis()
        GameInput.gate.note(now - 11_000L)
        GameInput.gate.note(now)
    }

    private fun chat(party: Boolean, raid: Boolean = false): ChatView {
        live()
        val v = ChatView(app) { }
        v.tapper = { cells, _ -> taps.addAll(cells); true }
        call(v, "fonts")
        v.update(doc(party, raid))
        lay(v); idle(); lay(v)
        (field<Runnable>(v, "watch")).run(); idle(); lay(v)      // the game's watch: the send state from the gate
        return v
    }

    private fun feed(v: ChatView, party: Boolean, raid: Boolean = false) { v.update(doc(party, raid)); idle(); lay(v) }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: ChatView, name: String): T =
        ChatView::class.java.getDeclaredField(name).apply { isAccessible = true }.get(v) as T

    private fun call(v: ChatView, name: String, vararg args: Any) {
        val m = ChatView::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }
        m.isAccessible = true
        m.invoke(v, *args)
    }

    private fun type(v: ChatView): String = field(v, "type")

    /** the player's pick by hand (RB / LB on the type row, a tap on its tab) */
    private fun pick(v: ChatView, key: String) { call(v, "chooseType", key); idle(); lay(v) }

    /** issue 693: where the message goes is the CHIP left of the field now (its words, the game's header for it, its colour); the field
     *  holds the words only. Read as one line, as the field read before: "Party: Message" */
    private fun fieldText(v: ChatView): Pair<String, Int> = (v.headerText() + " " + field<EditText>(v, "input").text) to v.chipColour()

    private fun shot(v: View, name: String) {
        val d = out ?: return
        d.mkdirs()
        lay(v)
        val bm = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val strip = Strip(app) { }.apply { active = Room.CHAT }
        for (pass in 0..1) {
            val c = Canvas(bm); c.drawColor(Theme.ink)
            v.draw(c)
            lay(strip, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); strip.draw(c); c.restore()
            if (pass == 0) { idle(); Thread.sleep(120); idle() }
        }
        File(d, "$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun joiningAPartyPutsTheChatOnPartyAndLeavingPutsItBackOnSay() {
        val v = chat(party = false)
        assertEquals("SAY", type(v))
        assertEquals("Say: Message" to Color.WHITE, fieldText(v))
        shot(v, "chat_solo_say")
        feed(v, party = true)                                    // the invite accepted
        assertEquals("PARTY", type(v))
        assertEquals("Party: Message" to Color.parseColor("#AAABFE"), fieldText(v))
        shot(v, "chat_joined_party")
        feed(v, party = true)                                    // another member joins: the same group, nothing moves
        assertEquals("PARTY", type(v))
        feed(v, party = false)                                   // left the group
        assertEquals("SAY", type(v))
        assertEquals("Say: Message", fieldText(v).first)
        shot(v, "chat_left_say")
    }

    @Test fun aDisbandGoesBackToSayAndARaidGoesToRaid() {
        val v = chat(party = false)
        feed(v, party = true)
        feed(v, party = true, raid = true)                       // the leader made it a raid
        assertEquals("RAID", type(v))
        assertTrue(fieldText(v).first.startsWith("Raid: "))
        shot(v, "chat_joined_raid")
        feed(v, party = false)                                   // the raid disbanded
        assertEquals("SAY", type(v))
    }

    @Test fun aPickByHandWhileGroupedStaysUntilTheGroupChanges() {
        val v = chat(party = false)
        feed(v, party = true)
        pick(v, "GUILD")
        feed(v, party = true)
        feed(v, party = true)
        assertEquals("the player's own pick stays", "GUILD", type(v))
        pick(v, "SAY")
        feed(v, party = true)
        assertEquals("Say by hand stays too", "SAY", type(v))
        feed(v, party = false)                                   // left: a pick that is not Party stays as it is
        assertEquals("SAY", type(v))
        feed(v, party = true)                                    // a new group: Party again
        assertEquals("PARTY", type(v))
    }

    @Test fun aWhisperStaysAWhisper() {
        val v = chat(party = false)
        assertTrue(v.whisperTo("Thrall", keyboard = false))
        feed(v, party = true)
        assertEquals("WHISPER", type(v))
        assertTrue(fieldText(v).first.startsWith("Tell Thrall: "))
        feed(v, party = false)
        assertEquals("WHISPER", type(v))
    }

    @Test fun theAppsStartAlreadyGroupedStartsOnParty() {
        val v = chat(party = true)
        assertEquals("PARTY", type(v))
        assertEquals("Party: Message", fieldText(v).first)
        val r = chat(party = true, raid = true)
        assertEquals("RAID", type(r))
        val s = chat(party = false)
        assertEquals("solo at the start: Say as before", "SAY", type(s))
    }

    @Test fun aNewLoginLearnsTheGroupAfresh() {
        val v = chat(party = true)
        pick(v, "GUILD")
        v.loggedOut()                                            // the game's bye: the next login may start grouped
        feed(v, party = true)
        assertEquals("PARTY", type(v))
    }

    @Test fun aRebuildOfTheRoomIsNotAGroupChange() {
        val v = chat(party = true)
        pick(v, "GUILD")
        val kept = v.keepUi()
        // the host made again: the room's landing feeds the log first, its kept state is laid back after it (posted: a window)
        for (logFirst in listOf(true, false)) {
            val again = ChatView(app) { }
            again.tapper = { cells, _ -> taps.addAll(cells); true }
            org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(again)
            if (logFirst) again.update(doc(party = true))
            again.restoreUi(kept)
            idle()
            again.update(doc(party = true))
            idle(); lay(again)
            assertEquals("the hand pick survives the rebuild (log first: $logFirst)", "GUILD", type(again))
        }
    }

    @Test fun nothingIsTappedToTheAddonWhileTheRoomIsAway() {
        val v = chat(party = false)
        v.visibility = View.GONE
        taps.clear()
        feed(v, party = true)
        assertEquals("PARTY", type(v))
        assertTrue("the add-on learns it at the next landing or send, not now: $taps", taps.isEmpty())
    }

    // ---------------------------------------------------------------- issue 693: the group moves All's target, never the tab

    private fun tab(v: ChatView): String = field(v, "tabId")
    private fun openTab(v: ChatView, id: String) { call(v, "openTab", id, true); idle(); lay(v) }

    @Test fun aGroupJoinMovesAllsTargetNotTheTab() {
        val v = chat(party = false)
        openTab(v, "GUILD")
        feed(v, party = true)                                    // joined a party while reading the Guild tab
        assertEquals("the tab stays", "GUILD", tab(v))
        assertEquals("the Guild tab sends to Guild", "GUILD", type(v))
        openTab(v, "ALL")
        assertEquals("All's own target moved to Party", "PARTY", type(v))
        shot(v, "chat693_all_party_after_join")
    }

    @Test fun allsTargetSurvivesTabSwitching() {
        val v = chat(party = true)
        pick(v, "GUILD")                                         // All's target by hand
        openTab(v, "SAY"); assertEquals("SAY", type(v))
        openTab(v, "PARTY"); assertEquals("PARTY", type(v))
        openTab(v, "ALL")
        assertEquals("GUILD", type(v))
        assertEquals("Guild", v.chipLabel())
    }

    @Test fun aTabThatWentFallsBackToAll() {
        val v = chat(party = true)
        openTab(v, "PARTY")
        feed(v, party = false)                                   // left the group: the Party tab went
        assertEquals("ALL", tab(v))
        assertEquals("SAY", type(v))
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 * ISSUE 693, THE CHAT'S TABS AND THE SEND-TARGET CHIP (a player: "when one clicks on a chat, like a whisper or party chat, it aggregates
 * all the chat text into the one window ... Sometimes I have to scroll a lot to find a whisper"; the owner: "we should have a button to
 * the left of the message bar that indicates where I am currently typing to", "Rather than a no tab is selected maybe an all tab").
 * The real ChatView fed Chat.lua's documents: each tab shows its own lines, the chip says where a message goes (pressable on All only,
 * its picker changes only All's target), whisper tabs per partner (3 at most), Home's chat pane follows the tab with its own button and
 * pop-up. The checks run always; PNGs when CHAT_SHOTS_DIR is set (CHAT_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "369dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class ChatTabsShotsTest {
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
    private fun line(ch: String, who: String, text: String, cls: String = "", chan: String = "", idx: Int = 0, out: Boolean = false) =
        JSONObject().put("i", ++lineN).put("ch", ch).put("who", who).put("text", text).put("cls", cls).put("chan", chan).put("idx", idx)
            .apply { if (out) put("dir", "out") }

    private val chans = JSONArray().put(JSONObject().put("i", 1).put("n", "General")).put(JSONObject().put("i", 2).put("n", "Trade"))
        .put(JSONObject().put("i", 4).put("n", "LookingForGroup"))

    private fun doc(lines: List<JSONObject>, party: Boolean = true, raid: Boolean = false, cs: JSONArray = chans): JSONObject =
        JSONObject().put("v", "chat43").put("s", 77L).put("n", lineN).put("lines", JSONArray().apply { lines.forEach { put(it) } })
            .put("can", JSONObject().put("party", party).put("guild", true).put("raid", raid).put("chans", cs))

    private fun log(): List<JSONObject> = listOf(
        line("say", "Brannock", "anyone up for the Deadmines?", "WARRIOR"),
        line("channel", "Tarlo", "WTS [Copper Bar] x20, cheap", "ROGUE", "2. Trade - City", 2),
        line("whisper", "Thrall", "are you still selling the bracers?", "SHAMAN"),
        line("party", "Mirelle", "need one more healer for DM", "PRIEST"),
        line("loot", "", "You receive loot: [Linen Cloth]x2."),
        line("whisper", "Thrall", "yes, 2g each", out = true),
        line("guild", "Sennah", "grats on 20!", "MAGE"),
        line("officer", "Sennah", "raid sign-ups close tonight", "MAGE"),
        line("channel", "Oakhart", "LF1M Deadmines, need tank", "WARRIOR", "1. General - Elwynn Forest", 1),
        line("whisper", "Jaina-Proudmoore", "meet me in Theramore", "MAGE"),
        line("party", "Mirelle", "omw", "PRIEST"),
        line("yell", "Brannock", "FOR THE ALLIANCE", "WARRIOR"),
        line("whisper", "Kael", "Battle.net hi!", "MAGE"),
        line("whisper", "Anduin", "the bracers please", "PRIEST"),
    )

    private fun live() { val now = System.currentTimeMillis(); GameInput.gate.note(now - 11_000L); GameInput.gate.note(now) }

    private fun chat(lines: List<JSONObject> = log()): ChatView {
        live()
        val v = ChatView(app) { }
        v.tapper = { _, _ -> true }
        call(v, "fonts")
        v.update(doc(lines))
        lay(v); idle(); lay(v)
        (field<Runnable>(v, "watch")).run(); idle(); lay(v)
        return v
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: Any, name: String): T =
        v.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(v) as T

    private fun call(v: ChatView, name: String, vararg args: Any) {
        val m = ChatView::class.java.declaredMethods.first { it.name == name && it.parameterCount == args.size }
        m.isAccessible = true
        m.invoke(v, *args)
    }

    private var n = 0
    private fun press(v: ChatView, k: String) {
        v.onPad(JSONObject().put("type", "guestpad").put("id", "chat").put("k", k).put("n", ++n))
        idle(); lay(v)
    }

    private fun openTab(v: ChatView, id: String) { call(v, "openTab", id, true); idle(); lay(v) }
    private fun tab(v: ChatView): String = field(v, "tabId")
    private fun shown(v: ChatView): List<Any> = field<java.util.ArrayList<Any>>(v, "shown")
    private fun shownTexts(v: ChatView): List<String> = shown(v).map { l -> l.javaClass.getDeclaredField("text").apply { isAccessible = true }.get(l) as String }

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

    // ---------------------------------------------------------------- the tabs

    @Test fun allIsFirstAndShowsTheChecklistsLines() {
        val v = chat()
        val tabs = v.tabFaces().map { it.id }
        assertEquals(listOf("ALL", "SAY", "PARTY", "GUILD", "CHANNEL:General", "CHANNEL:Trade", "CHANNEL:LookingForGroup",
            "WHISPER:Anduin", "WHISPER:Kael", "WHISPER:Jaina-Proudmoore"), tabs)
        assertEquals("ALL", tab(v))
        assertEquals(log().size, shown(v).size)
        shot(v, "chat693_all_tab")
    }

    @Test fun eachTabShowsItsOwnLines() {
        val v = chat()
        ChatFilter.character("Korvash-Realm")
        ChatFilter.toggle("party")                               // the checklist hides party lines: on All only
        idle()
        assertFalse(shownTexts(v).contains("omw"))
        openTab(v, "PARTY")
        assertEquals(listOf("need one more healer for DM", "omw"), shownTexts(v))
        assertEquals("the Party tab sends to Party", "PARTY", field<String>(v, "type"))
        shot(v, "chat693_party_tab")
        openTab(v, "GUILD")
        assertEquals("guild and officer", listOf("grats on 20!", "raid sign-ups close tonight"), shownTexts(v))
        openTab(v, "SAY")
        assertEquals("say and yell", listOf("anyone up for the Deadmines?", "FOR THE ALLIANCE"), shownTexts(v))
        openTab(v, "CHANNEL:Trade")
        assertEquals(listOf("WTS [Copper Bar] x20, cheap"), shownTexts(v))
        assertEquals("CHANNEL:2", field<String>(v, "type"))
        shot(v, "chat693_trade_tab")
    }

    @Test fun aWhisperTabShowsBothDirectionsAndSendsToThem() {
        val v = chat()
        // Thrall is the 4th partner (older than Anduin, Kael, Jaina): no tab of their own, but the chip's picker offers them
        assertFalse(v.tabFaces().any { it.id == "WHISPER:Thrall" })
        assertTrue(v.whisperTo("Thrall", keyboard = false))        // another room's door: their tab, first
        assertEquals("WHISPER:Thrall", tab(v))
        assertEquals(listOf("are you still selling the bracers?", "yes, 2g each"), shownTexts(v))
        assertEquals("WHISPER", field<String>(v, "type"))
        assertEquals(3, v.tabFaces().count { it.id.startsWith("WHISPER:") })
        assertEquals("→ Thrall", v.chipLabel())
        shot(v, "chat693_whisper_tab")
        // a realm-less line from a partner kept with a realm (and the other way) is theirs
        v.update(doc(listOf(line("whisper", "Jaina", "are you coming?", "MAGE"))))
        idle(); lay(v)
        openTab(v, "WHISPER:Jaina-Proudmoore")
        assertEquals(listOf("meet me in Theramore", "are you coming?"), shownTexts(v))
    }

    @Test fun theChipIsPressableOnlyOnAllAndItsPickerChangesOnlyAllsTarget() {
        val v = chat()
        call(v, "chooseType", "SAY")
        press(v, "PADDLEFT")                                     // from the field onto the chip (All: the first tab)
        assertEquals(ChatPad.Focus.Chip, field<ChatPad>(v, "pad").focus)
        shot(v, "chat693_chip_focus")
        press(v, "PAD1")                                         // its picker
        assertTrue(field<Boolean>(v, "pickerOpen"))
        assertFalse(v.bLeadsHome())
        shot(v, "chat693_chip_picker")
        press(v, "PADDDOWN"); press(v, "PADDDOWN")               // Say, Yell, Party
        press(v, "PAD1")
        assertFalse(field<Boolean>(v, "pickerOpen"))
        assertEquals("ALL", tab(v))
        assertEquals("PARTY", field<String>(v, "type"))
        assertEquals("Party", v.chipLabel())
        shot(v, "chat693_chip_party")
        // another tab: the chip shows its target, dimmed; no stop, no picker
        openTab(v, "GUILD")
        press(v, "PADDLEFT")
        assertEquals("left changes the tab there", "PARTY", tab(v))
        assertEquals("Party", v.chipLabel())
        val chip = field<View>(v, "chip")
        val t = android.os.SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, 20f, 20f, 0).also { chip.dispatchTouchEvent(it); it.recycle() }
        assertFalse("a finger on an inert chip opens nothing", field<Boolean>(v, "pickerOpen"))
        openTab(v, "GUILD")
        shot(v, "chat693_guild_tab_chip_dim")
        openTab(v, "ALL")
        assertEquals("All kept its target", "PARTY", field<String>(v, "type"))
        // a finger on All's chip opens the picker
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) MotionEvent.obtain(t, t, a, 20f, 20f, 0).also { chip.dispatchTouchEvent(it); it.recycle() }
        assertTrue(field<Boolean>(v, "pickerOpen"))
    }

    @Test fun theChecklistIsAllsOnly() {
        val v = chat()
        openTab(v, "PARTY")
        press(v, "PADBACK")                                      // Select on the Party tab: nothing
        assertFalse(field<Boolean>(v, "menuOpen"))
        openTab(v, "ALL")
        press(v, "PADBACK")
        assertTrue(field<Boolean>(v, "menuOpen"))
        press(v, "PADRSHOULDER")                                 // a tab with the checklist open: it closes
        assertFalse(field<Boolean>(v, "menuOpen"))
    }

    @Test fun unreadDotsPerTabAndOpeningClearsThem() {
        val v = chat()
        openTab(v, "SAY")
        v.update(doc(listOf(line("party", "Mirelle", "ready?", "PRIEST"), line("whisper", "Kael", "you there?", "MAGE"))))
        idle(); lay(v)
        assertTrue(v.tabFaces().first { it.id == "PARTY" }.unread)
        assertTrue(v.tabFaces().first { it.id == "WHISPER:Kael" }.unread)
        assertTrue(v.otherTabUnread())
        shot(v, "chat693_unread_dots")
        openTab(v, "PARTY")
        assertFalse(v.tabFaces().first { it.id == "PARTY" }.unread)
    }

    @Test fun aRebuildAndTheCharacterKeepTheTab() {
        val v = chat()
        ChatTabKeep.character("Korvash-Realm")
        openTab(v, "GUILD")
        call(v, "chooseType", "PARTY")                           // All's target (the tab stays Guild)
        val kept = v.keepUi()
        val again = ChatView(app) { }
        again.tapper = { _, _ -> true }
        org.robolectric.Robolectric.buildActivity(android.app.Activity::class.java).setup().get().setContentView(again)
        again.update(doc(log()))
        again.restoreUi(kept)
        idle()
        assertEquals("GUILD", tab(again))
        // another character: their own tab (All until they pick one); back: Guild again
        ChatTabKeep.character("Alt-Realm"); idle()
        assertEquals("ALL", tab(again))
        ChatTabKeep.character("Korvash-Realm"); idle()
        assertEquals("GUILD", tab(again))
        openTab(again, "ALL")
        assertEquals("All's target came back too", "PARTY", field<String>(again, "type"))
    }

    @Test fun aNarrowRowKeepsAllAndTheChosenTab() {
        val many = JSONArray()
        for ((i, nm) in listOf("General", "Trade", "LocalDefense", "LookingForGroup", "Services", "Crafters", "Newcomers").withIndex())
            many.put(JSONObject().put("i", i + 1).put("n", nm))
        live()
        val v = ChatView(app) { }
        v.tapper = { _, _ -> true }
        call(v, "fonts")
        v.update(doc(log(), raid = true, cs = many))
        lay(v); idle(); lay(v)
        openTab(v, "WHISPER:Jaina-Proudmoore")
        shot(v, "chat693_narrow_row")
        // the row is laid out as it draws: draw it here too (shot() draws only when a shots folder is given)
        v.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        val keys = field<List<String>>(field<Any>(v, "head"), "keys")
        assertEquals("ALL", keys.first())
        assertTrue(keys.contains("WHISPER:Jaina-Proudmoore"))
        assertTrue("fewer than all ${v.tabFaces().size} tabs: $keys", keys.size < v.tabFaces().size)
    }

    // ---------------------------------------------------------------- Home's chat pane: its tab button and pop-up

    @Test fun homesChatPaneHasTheTabButtonAndPopUp() {
        HomeSettings.init(app)
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = chat()
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        home.borrow()
        lay(home)
        home.onChat(doc(log()))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Westfall").put("pvp", "contested"))
            .put("actionbar", JSONObject().put("hud", JSONObject().put("ok", true))), true)
        home.tick(); idle(); lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        idle(); lay(home)
        shot(home, "home693_chat_all")
        val pane = field<View>(home, "chatPane")
        home.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        val btn = field<android.graphics.RectF>(pane, "tabBtn")
        assertFalse("the tab button is drawn on the pane", btn.isEmpty)
        // a finger on it: the pop-up (never the Chat room)
        val t = android.os.SystemClock.uptimeMillis()
        for (a in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP))
            MotionEvent.obtain(t, t, a, btn.centerX(), btn.centerY(), 0).also { pane.dispatchTouchEvent(it); it.recycle() }
        assertTrue(home.chatTabsOpen)
        idle(); lay(home)
        shot(home, "home693_chat_popup")
        home.draw(Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)))
        @Suppress("UNCHECKED_CAST")
        val rows = field<List<Pair<String, android.graphics.RectF>>>(home, "chatTabRows")
        assertEquals(chat.tabFaces().map { it.id }, rows.map { it.first })
        // a finger on Party: Home's pane and the room show the Party tab
        val party = rows.first { it.first == "PARTY" }.second
        MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, party.centerX(), party.centerY(), 0).also { home.dispatchTouchEvent(it); it.recycle() }
        MotionEvent.obtain(t, t, MotionEvent.ACTION_UP, party.centerX(), party.centerY(), 0).also { home.dispatchTouchEvent(it); it.recycle() }
        assertFalse(home.chatTabsOpen)
        assertEquals("PARTY", tab(chat))
        assertEquals("PARTY", ChatTabKeep.tab)
        idle(); lay(home)
        shot(home, "home693_chat_party")
        // B closes the pop-up (Home's guard back)
        home.chatTabs(true)
        assertTrue(home.guardBack())
        assertFalse(home.chatTabsOpen)
    }
}

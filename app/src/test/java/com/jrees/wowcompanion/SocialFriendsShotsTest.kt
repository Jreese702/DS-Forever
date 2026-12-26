package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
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
 * THE FRIENDS SCREENS (the user 2026-12-11: "Make the friends screens better now. Also it doesnt even show my full friend or guild list";
 * their picks: the game's window look, easier to find people, bigger rows / less clutter, a friend card). The real SocialView fed so17
 * documents (invented names only): Online / Offline groups with counts, Show and Sort, the controller's Down walks EVERY line (it
 * stopped at the last one on screen), the Guild list scrolls to its last line, the card's Whisper / Invite / Remove / More.
 * The checks run always; PNGs when SOCIAL_SHOTS_DIR is set (SOCIAL_ART_ROOT = an art root laid out like the app's).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], qualifiers = "369dpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class SocialFriendsShotsTest {
    private val out: File? = System.getenv("SOCIAL_SHOTS_DIR")?.let { File(it) }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    @Before fun art() {
        System.getenv("SOCIAL_ART_ROOT")?.let { root ->
            ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) }
    }

    private val first = listOf("Aldric", "Bryn", "Cassia", "Doran", "Elowen", "Fenwick", "Gwyn", "Halric", "Isolde", "Jorund", "Kestrel",
        "Lysa", "Marrow", "Nyla", "Orrin", "Perrin", "Quill", "Rowan", "Seren", "Tamsin", "Ulric", "Vesna", "Wren", "Yorick", "Zara")
    private val classes = listOf("WARRIOR", "MAGE", "PRIEST", "ROGUE", "DRUID", "HUNTER", "PALADIN", "SHAMAN", "WARLOCK")
    private val zones = listOf("Stormwind City", "Westfall", "Ashenvale", "Stranglethorn Vale", "Ironforge", "The Barrens", "Duskwood",
        "Tanaris", "Feralas", "Blackrock Depths")

    private fun doc(k: String, s: JSONObject) = JSONObject().put("type", "social").put("k", k).put("v", "so17").put("s", s)

    private val codes = JSONObject().put("vfriends", 28).put("vguild", 30).put("vignore", 29).put("vreq", 24).put("vallies", 25)
        .put("swdn", 34).put("swup", 35).put("invite", 0).put("unfriend", 6).put("ignore", 7).put("gremove", 10)

    /** [on] online Battle.net friends (playing a character), [off] offline ones, three character friends */
    private fun friendsDoc(on: Int = 18, off: Int = 40): JSONObject {
        val bn = JSONArray()
        for (i in 0 until on + off) {
            val n = first[i % first.size] + (if (i >= first.size) "${i / first.size}" else "")
            val o = JSONObject().put("tag", "$n#${1000 + i}").put("on", i < on)
            if (i < on) o.put("char", n).put("realm", "Realm").put("lvl", 20 + (i * 7) % 41).put("cls", classes[i % classes.size])
                .put("area", zones[i % zones.size]).put("game", "WoW").put("slot", i)
            else o.put("last", System.currentTimeMillis() / 1000 - (i - on + 1) * 86400L)
            if (i == 0 || i == on + 1) o.put("fav", true)
            if (i == 3) o.put("afk", true)
            bn.put(o)
        }
        val list = JSONArray()
            .put(JSONObject().put("n", "Thornwick").put("on", true).put("lvl", 44).put("cls", "PALADIN").put("area", "Hinterlands").put("slot", on))
            .put(JSONObject().put("n", "Mossbeard").put("on", false).put("slot", on + 1))
        return JSONObject().put("bn", bn).put("list", list).put("n", 2).put("bnN", on + off).put("req", 0).put("sb", 0).put("sn", on + 2)
    }

    private fun guildDoc(n: Int = 71, on: Int = 4): JSONObject {
        val ranks = listOf("Guild Master", "Officer", "Veteran", "Member", "Initiate")
        val list = JSONArray()
        for (i in 0 until n) {
            val o = JSONObject().put("n", "Member${"%02d".format(i + 1)}").put("on", i < on).put("lvl", 10 + (i * 3) % 51)
                .put("cls", classes[i % classes.size]).put("ri", minOf(4, i % 6)).put("rank", ranks[minOf(4, i % 6)])
            if (i < on) o.put("zone", zones[i % zones.size]) else o.put("ago", (i - on + 1) * 9)
            if (i < 40) o.put("slot", i)
            list.put(o)
        }
        return JSONObject().put("inGuild", true).put("name", "Order of the Lantern").put("n", n).put("on", on).put("list", list)
            .put("motd", "Raid Friday at 8. Bring flasks.").put("sb", 0).put("sn", n)
            .put("can", JSONObject().put("invite", true).put("remove", true).put("promote", true).put("demote", true))
    }

    private fun room(view: String = "friends"): SocialView {
        val v = SocialView(app)
        v.onDoc(doc("me", JSONObject().put("view", view).put("rows", true).put("held", true).put("n", "Tester").put("codes", codes)
            .put("sys", JSONObject().put("recentAllies", true))))
        v.onDoc(doc("friends", friendsDoc()))
        v.onDoc(doc("guild", guildDoc()))
        lay(v); draw(v)
        return v
    }

    private fun lay(v: View) {
        v.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, W, H)
    }

    private fun draw(v: View): Bitmap = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888).also { v.draw(Canvas(it)) }

    private var padN = 0
    private fun pad(v: SocialView, k: String) {
        v.onPad(JSONObject().put("type", "socialpad").put("k", k).put("n", ++padN)); draw(v)
    }

    private fun touch(v: View, x: Float, y: Float) {
        val t = System.currentTimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 40, MotionEvent.ACTION_UP, x, y, 0))
        draw(v)
    }

    private fun drag(v: View, x: Float, y0: Float, y1: Float) {
        val t = System.currentTimeMillis()
        v.dispatchTouchEvent(MotionEvent.obtain(t, t, MotionEvent.ACTION_DOWN, x, y0, 0))
        for (s in 1..10) v.dispatchTouchEvent(MotionEvent.obtain(t, t + s * 10L, MotionEvent.ACTION_MOVE, x, y0 + (y1 - y0) * s / 10f, 0))
        v.dispatchTouchEvent(MotionEvent.obtain(t, t + 120, MotionEvent.ACTION_UP, x, y1, 0))
        draw(v)
    }

    @Suppress("UNCHECKED_CAST")
    private fun <T> field(v: Any, name: String): T = v.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(v) as T

    private fun order(v: SocialView): List<String> = field(v, "listOrder")
    private fun focusLabel(v: SocialView): String? = field<Any?>(v, "focus")?.let { f ->
        runCatching { f.javaClass.getDeclaredField("label").apply { isAccessible = true }.get(f) as String }.getOrNull() }

    /** issue 764: a friend request says that the game hides its sender's name, and where to see it */
    @Test fun aRequestSaysWhereItsNameStands() {
        val v = room()
        v.onDoc(doc("requests", JSONObject().put("n", 1).put("sb", 0).put("sn", 1)
            .put("list", JSONArray().put(JSONObject().put("rk", 1).put("days", 0).put("slot", 0)))))
        val sub = SocialView::class.java.getDeclaredField("sub").apply { isAccessible = true }
        sub.set(v, sub.type.enumConstants.first { it.toString() == "REQUESTS" })
        val said = ArrayList<String>()
        v.draw(object : Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)) {
            override fun drawText(text: String, x: Float, y: Float, paint: android.graphics.Paint) { said += text; super.drawText(text, x, y, paint) }
        })
        shot(v, "friend_request")
        assertTrue("$said", said.any { it.contains("hides the sender's name") } && said.any { it.contains("own friends list") })
    }

    private fun shot(v: View, name: String) {
        val d = out ?: return
        d.mkdirs()
        val bm = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val strip = Strip(app) { }.apply { active = Room.SOCIAL }
        for (pass in 0..1) {
            val c = Canvas(bm); c.drawColor(Theme.ink)
            v.draw(c)
            strip.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            strip.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); strip.draw(c); c.restore()
            if (pass == 0) { ShadowLooper.idleMainLooper(); Thread.sleep(120); ShadowLooper.idleMainLooper() }
        }
        File(d, "$name.png").outputStream().use { bm.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun friendsComeInOnlineAndOfflineGroupsAndEveryLineIsListed() {
        val v = room()
        val ids = order(v)
        assertEquals(18 + 40 + 2, ids.size)
        // online first (favourite first, the game's order), then offline
        assertEquals("Aldric#1000", ids[0])
        assertTrue(ids.indexOf("Thornwick") < ids.indexOf("Mossbeard"))
        assertTrue(ids.take(19).none { it == "Mossbeard" })
        shot(v, "social_friends")
    }

    @Test fun theControllerWalksPastTheFirstScreenToTheLastFriend() {
        val v = room()
        // from the page's tab: Down to the Show button, Down to the first line, then the list
        // from the page's tab, Down until the cursor reaches the list (the header buttons and Show / Sort come first)
        var n = 0
        while (focusLabel(v) == null && n++ < 8) pad(v, "PADDDOWN")
        assertEquals("Aldric#1000", focusLabel(v))
        repeat(80) { pad(v, "PADDDOWN") }
        assertEquals(order(v).last(), focusLabel(v))
        val s: Map<String, Float> = field(v, "scroll")
        assertTrue("the list scrolled", (s["friends"] ?: 0f) > 1000f)
        shot(v, "social_friends_end")
        repeat(order(v).size - 1) { pad(v, "PADDUP") }
        assertEquals("Aldric#1000", focusLabel(v))
        pad(v, "PADDUP")                                     // off the top: the Show / Sort buttons, as before
        assertEquals(null, focusLabel(v))
    }

    @Test fun showOnlineAndSortByName() {
        val v = room()
        val dy = RoomTabRow.DY
        touch(v, 130f, dy + 68f + 80f + 29f)                 // Show: All -> Online
        assertEquals(19, order(v).size)
        touch(v, 380f, dy + 68f + 80f + 29f)                 // Sort: Default -> Name
        val ids = order(v)
        assertEquals(ids.sortedBy { it.lowercase() }, ids)
        shot(v, "social_friends_online_by_name")
    }

    @Test fun theGuildScrollsToItsLastMember() {
        val v = room("guild")
        v.openPage(SocialModel.Tab.GUILD); draw(v)
        assertEquals(71, order(v).size)
        shot(v, "social_guild")
        repeat(20) { drag(v, 300f, 900f, 300f) }
        val s: Map<String, Float> = field(v, "scroll"); val c: Map<String, Float> = field(v, "content"); val h: Map<String, Float> = field(v, "viewH")
        assertEquals((c["guild"] ?: 0f) - (h["guild"] ?: 0f), s["guild"] ?: -1f, 0.5f)
        shot(v, "social_guild_end")
    }

    @Test fun theFriendCard() {
        val v = room()
        var n = 0
        while (focusLabel(v) == null && n++ < 8) pad(v, "PADDDOWN")
        pad(v, "PADDDOWN")                                   // the second friend (online, playing)
        pad(v, "PAD1")                                       // A chooses
        shot(v, "social_card")
        val g = room("guild")
        g.openPage(SocialModel.Tab.GUILD); draw(g)
        n = 0
        while (focusLabel(g) == null && n++ < 8) pad(g, "PADDDOWN")
        pad(g, "PADDDOWN")
        pad(g, "PAD1")
        shot(g, "social_card_guild")
        // the 50th member: past the add-on's first 40 slots (the room slides the window; here no game: the card still shows)
        repeat(50) { pad(g, "PADDDOWN") }
        pad(g, "PAD1")
        shot(g, "social_card_guild_offline")
    }
}

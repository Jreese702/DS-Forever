package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * SETTINGS > ADD-ONS AS PICTURE CARDS, off-device (the beautify pass, 2026-11-17; the user: "I REALLY REALLY love what you did with the
 * top screen settings menu with the pictures and want to do something similar to the other menus"): the room built as the host builds
 * it, the Add-ons tab's Import button over ONE row of standard tiles (Polestar, Spoken, Manners; QuestTrail only while a copy is there),
 * the Top screen's geometry, Top's badges, the band under the row with the ONE action first, Uninstall twice, lines that cannot act not
 * drawn, the controller's walk (A opens, the cursor stays on the card, Down into the band, B back on the card, then the tab row).
 *
 * With ADDON_TILES_SHOTS_DIR set it also renders the tab and each band (es / fr, no kit) and a sheet of the pictures; THEME_ART_ROOT =
 * an art root laid out like the app's (E:/wow-build/runtime-art/r1/files).
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AddonTilesRoomTest {
    private val app get() = RuntimeEnvironment.getApplication()
    private val out: File? = System.getenv("ADDON_TILES_SHOTS_DIR")?.let { File(it) }
    private var n = 0
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT

    private val dirF = ThirdPartyAddons::class.java.getDeclaredField("dir").apply { isAccessible = true }
    private val stateF = ThirdPartyAddons::class.java.getDeclaredField("stateJ").apply { isAccessible = true }
    private val noFetchF = ThirdPartyAddons::class.java.getDeclaredField("noFetch").apply { isAccessible = true }
    private var savedDir: Any? = null
    private var savedState: Any? = null
    private var savedNoFetch = false

    private fun art(root: String? = System.getenv("THEME_ART_ROOT")) {
        val f = ArtHarvest::class.java.getDeclaredField("rootDir"); f.isAccessible = true; f.set(null, root?.let { File(it) })
        UiKit.root = UiKit.root                                         // the kit's caches forget (a font, a texture missing before)
        for (n in listOf("castCache", "castMissing")) when (val o = UiKit::class.java.getDeclaredField(n).apply { isAccessible = true }.get(UiKit)) {
            is MutableMap<*, *> -> o.clear(); is MutableSet<*> -> o.clear()
        }
        Icons.refresh()
        MinimapTiles.refresh()
    }

    @Before fun start() {
        Settings.init(app); SettingsTabs.init(app); GameUi.init(app); PolestarQol.init(app)
        ThirdPartyAddons.init(app)
        savedNoFetch = noFetchF.getBoolean(null)
        noFetchF.setBoolean(null, true)                                 // no downloads here (put back in forget)
        savedDir = dirF.get(ThirdPartyAddons); savedState = stateF.get(ThirdPartyAddons)
        dirF.set(ThirdPartyAddons, null)
        installed()                                                     // nothing in the game
        for (a in ThirdPartyAddons.ALL) if (!a.base) ThirdPartyAddons.setCore(a, false)
        Settings.polestarGuide = null
    }

    /** the add-ons whose core (and [modules]: "<addon>/<module>") the launcher's step has moved in */
    private fun installed(vararg ids: String) {
        val j = JSONObject()
        for (id in ids) {
            val (a, key) = id.split("/").let { ThirdPartyAddons.ALL.first { x -> x.id == it[0] } to it.getOrElse(1) { "core" } }
            j.put("${a.id}/$key", JSONObject().put("in", a.pkgs().first { it.first == key }.second.tag))
        }
        stateF.set(ThirdPartyAddons, j)
    }

    /** what the worker says it is doing for [a]'s package [key] (ThirdPartyAddons' live status, as its renders set it) */
    private fun live(a: ThirdPartyAddons.Addon, key: String, s: ThirdPartyAddons.Status?) {
        @Suppress("UNCHECKED_CAST")
        val m = ThirdPartyAddons::class.java.getDeclaredField("live").apply { isAccessible = true }.get(ThirdPartyAddons) as HashMap<String, ThirdPartyAddons.Status>
        synchronized(m) { if (s == null) m.remove("${a.id}/$key") else m["${a.id}/$key"] = s }
        ThirdPartyAddons::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(ThirdPartyAddons)
    }

    @After fun forget() {
        for (a in ThirdPartyAddons.ALL) for ((k, _) in a.pkgs()) live(a, k, null)
        for (a in ThirdPartyAddons.ALL) { if (!a.base) ThirdPartyAddons.setCore(a, false); a.modules.forEach { ThirdPartyAddons.setModule(a, it, false) } }
        dirF.set(ThirdPartyAddons, savedDir); stateF.set(ThirdPartyAddons, savedState)
        noFetchF.setBoolean(null, savedNoFetch)
        Theme.use(ThemePresets.CLASSIC.id)
        Settings.polestarGuide = null
        GameUi.character = null
        AddonTiles.kit = true
        Tr.setChoice(app, "auto")
        art(null)
    }

    private fun room(kit: Boolean = true, game: Boolean = false): SettingsRoom {
        if (kit) art() else art(null)
        AddonTiles.kit = kit
        val v = SettingsView(app) { }
        v.loginRow = true
        v.gameRunning = { game }
        return SettingsRoom(app, v) { null }.also { it.show(SettingsTabs.Tab.ADDONS); lay(it) }
    }

    /** ONE scratch canvas for every layout pass (a new 1240 x 935 bitmap per pass ran the test JVM out of native memory) */
    private val scratch by lazy { Canvas(Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)) }

    private fun lay(r: View) {
        for (k in 0..2) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper()
            r.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(H, View.MeasureSpec.EXACTLY))
            r.layout(0, 0, W, H)
            r.draw(scratch)
        }
    }

    private fun cards(r: SettingsRoom) = r.addonTiles.single()

    private fun contentTop(r: SettingsRoom, v: View): Float {
        val sc = SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView
        val content = sc.getChildAt(0)
        var y = 0f; var cur: View = v
        while (cur !== content) { y += cur.top; cur = cur.parent as View }
        return y
    }

    /** each card's box in the page's content coordinates, by add-on id */
    private fun cardBoxes(r: SettingsRoom): Map<String, RectF> {
        val p = cards(r); val top = contentTop(r, p)
        return p.cardIds().zip(p.focusTargets()).associate { (id, b) -> id to RectF(b).apply { offset(0f, top) } }
    }

    /** the open band's buttons (the card part's own coordinates) */
    private fun bandButtons(r: SettingsRoom): List<RectF> = cards(r).let { it.focusTargets().drop(it.cardIds().size) }

    private fun tap(v: View, b: RectF) {
        val d = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, b.centerX(), b.centerY(), 0); v.dispatchTouchEvent(d); d.recycle()
        val u = MotionEvent.obtain(0, 40, MotionEvent.ACTION_UP, b.centerX(), b.centerY(), 0); v.dispatchTouchEvent(u); u.recycle()
    }
    private fun open(r: SettingsRoom, id: String) { val p = cards(r); tap(p, p.focusTargets()[p.cardIds().indexOf(id)]); lay(r) }

    private fun press(r: SettingsRoom, k: String) { r.pad.onPad(JSONObject().put("k", k).put("n", ++n)); lay(r) }
    private fun hold(r: SettingsRoom) {
        r.pad.enter(); r.show(SettingsTabs.Tab.ADDONS, force = true)
        r.pad.onGuestAck(JSONObject().put("op", "hold").put("ok", true)); lay(r)
    }

    private fun shot(r: SettingsRoom, name: String, scrollTo: Float = 0f) {
        val d = out ?: return
        lay(r)
        val sc = SettingsRoom::class.java.getDeclaredField("scroll").apply { isAccessible = true }.get(r) as android.widget.ScrollView
        sc.scrollTo(0, scrollTo.toInt()); lay(r)
        Thread.sleep(300); lay(r)                                       // the map tile decodes off the UI thread
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink); r.draw(c)
        d.mkdirs()
        File(d, "$name.png").outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun lang(l: String) {
        if (l != "en") {
            val f = listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json")).first { it.canRead() }
            // this area's new words (the integrator merges them into es / fr; ADDON_TILES_I18N = scratchpad/res/i18n/addons.json)
            val j = JSONObject(f.readText())
            System.getenv("ADDON_TILES_I18N")?.let { File(it) }?.takeIf { it.canRead() }?.let { add ->
                val plain = j.getJSONObject("plain"); val a = JSONObject(add.readText())
                for (k in a.keys()) a.getJSONObject(k).optString(l).takeIf { it.isNotEmpty() }?.let { plain.put(k, it) }
            }
            Tr.load(l, j.toString())
        }
        Tr.setChoice(app, l)
    }

    // ---------------------------------------------------------------- the tab

    /** Import first, then ONE headless row of standard cards (232 x 184, the Top screen's numbers), no heading over them */
    @Test fun addOnsAreOneRowOfStandardCards() {
        Settings.polestarGuide = PolestarGuide.ON; installed("polestar")
        val r = room()
        val gb = r.groupBoxes.first { it.group == SettingsTabs.Group.CARDS }
        assertEquals(View.VISIBLE, gb.box.visibility)
        assertEquals("no heading", View.GONE, gb.heading.visibility)
        assertTrue(SettingsTabs.Group.CARDS in r.open)
        // Forever Smart Graphics' card in every build (2026-12-03, release builds: "show the card"), after Loot Sparkles
        assertEquals(listOf("polestar", "spoken", "manners", "foreverlootsparkles", "foreversmartgraphics", "levelsmith"), cards(r).cardIds())
        val boxes = cardBoxes(r).values.toList()
        for (b in boxes) { assertEquals(GameUiTiles.TILE_W, b.width(), 0.5f); assertEquals(GameUiTiles.TILE_H, b.height(), 0.01f) }
        assertEquals("LevelSmith, the sixth, starts a second row", 2, boxes.map { it.top }.distinct().size)
        assertEquals(16f, boxes[0].left, 0.5f)
        // under the Import button
        val imp = r.groupBoxes.first { it.group == SettingsTabs.Group.IMPORT }.box
        assertTrue(boxes[0].top >= imp.bottom)
        // the lists fold, and open folded (the cards are the tab's content)
        assertEquals(setOf(SettingsTabs.Group.IMPORT, SettingsTabs.Group.CARDS), r.open)
        shot(r, "add_01_tab")
    }

    /** Top's badges (C2) and the value words: installed = ON, on its way = SENT, failed nothing new, not installed = none + dim */
    @Test fun badgesAreTopsSet() {
        assertNull(AddonCards.badge(ThirdPartyAddons.SPOKEN))
        assertTrue(AddonCards.dimmed(ThirdPartyAddons.SPOKEN))
        assertEquals("73 MB", AddonCards.value(ThirdPartyAddons.SPOKEN))
        installed("spoken"); ThirdPartyAddons.setCore(ThirdPartyAddons.SPOKEN, true)
        assertEquals(GameUiTiles.Badge.ON, AddonCards.badge(ThirdPartyAddons.SPOKEN))
        assertFalse(AddonCards.dimmed(ThirdPartyAddons.SPOKEN))
        assertEquals("Installed", AddonCards.value(ThirdPartyAddons.SPOKEN))
        ThirdPartyAddons.setCore(ThirdPartyAddons.MANNERS, true)
        live(ThirdPartyAddons.MANNERS, "core", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.DOWNLOADING, "Downloading", 42))
        assertEquals(GameUiTiles.Badge.SENT, AddonCards.badge(ThirdPartyAddons.MANNERS))
        assertEquals("42%", AddonCards.value(ThirdPartyAddons.MANNERS))
        assertTrue("on its way in: still Off, dimmed", AddonCards.dimmed(ThirdPartyAddons.MANNERS))
        // moving out at the next start: Off, dimmed, the hourglass
        ThirdPartyAddons.setCore(ThirdPartyAddons.SPOKEN, false)
        assertTrue(AddonCards.dimmed(ThirdPartyAddons.SPOKEN))
        assertEquals("Next start", AddonCards.value(ThirdPartyAddons.SPOKEN))
        // nothing to press while it downloads: Version and its bar in the action's place (the % is the card's value word)
        assertTrue(AddonCards.lines(ThirdPartyAddons.MANNERS, AddonCards.Env()).single().isBar)
    }

    /** not installed: the band is its ONE action (Install, with its size); its own lines only once it is in */
    @Test fun notInstalledBandIsInstallAlone() {
        val r = room()
        open(r, "spoken")
        assertEquals("spoken", cards(r).openCard)
        assertEquals(listOf("core"), cards(r).bandKeys())
        shot(r, "add_02_band_spoken_not_installed")
        // Install: one tap, the old row's write
        tap(cards(r), bandButtons(r).single()); lay(r)
        assertTrue(ThirdPartyAddons.coreWanted(ThirdPartyAddons.SPOKEN))
        // waiting to download: Cancel; no word repeated (the value says Waiting, the status line nothing more)
        assertEquals(listOf("core"), cards(r).bandKeys())
        val l = AddonCards.lines(ThirdPartyAddons.SPOKEN, AddonCards.Env()).single()
        assertEquals("Cancel", l.words.single())
        assertEquals("Version", l.label)
        assertEquals("Waiting", AddonCards.value(ThirdPartyAddons.SPOKEN))
        assertEquals("", AddonCards.status(ThirdPartyAddons.SPOKEN, AddonCards.Env()))
        shot(r, "add_03_band_spoken_waiting")
    }

    /** installed: Uninstall first (twice within 3 s), then the modules and the stop rules; a module On downloads, its % its value */
    @Test fun installedBandUninstallsTwice() {
        installed("spoken", "spoken/quests"); ThirdPartyAddons.setCore(ThirdPartyAddons.SPOKEN, true)
        ThirdPartyAddons.setModule(ThirdPartyAddons.SPOKEN, ThirdPartyAddons.SPOKEN.modules[0], true)
        ThirdPartyAddons.setModule(ThirdPartyAddons.SPOKEN, ThirdPartyAddons.SPOKEN.modules[1], true)
        live(ThirdPartyAddons.SPOKEN, "places", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.DOWNLOADING, "Downloading", 37))
        val r = room()
        open(r, "spoken")
        // Spoken 3.6+ (2026-11-27, PR 628): Places (was Zones), Readables (was Books), Bosses
        assertEquals(listOf("core", "m.quests", "m.places", "m.readables", "m.bosses", "o.stopClose", "o.stopAccept", "read"), cards(r).bandKeys())
        // one short word per option, so every label can stay at Top's 25 px (it was "Stop on Accept", which shrank the band)
        assertEquals(listOf("Version", "Quests", "Places", "Readables", "Bosses", "Stop on B", "On Accept", "Read quests"),
            AddonCards.lines(ThirdPartyAddons.SPOKEN, AddonCards.Env()).map { it.label })
        assertEquals("3.13.2", AddonCards.lines(ThirdPartyAddons.SPOKEN, AddonCards.Env()).first().value)
        val places = AddonCards.lines(ThirdPartyAddons.SPOKEN, AddonCards.Env()).first { it.key == "m.places" }
        assertEquals("37%", places.value)
        shot(r, "add_04_band_spoken_installed")
        shot(r, "add_04b_band_spoken_installed_foot", scrollTo = 400f)
        // Uninstall: the first tap arms it ("Tap again"), the second does it
        tap(cards(r), bandButtons(r).first()); lay(r)
        assertTrue(ThirdPartyAddons.coreWanted(ThirdPartyAddons.SPOKEN))
        shot(r, "add_05_band_uninstall_armed")
        tap(cards(r), bandButtons(r).first()); lay(r)
        assertFalse(ThirdPartyAddons.coreWanted(ThirdPartyAddons.SPOKEN))
        // moving out at the next start: Keep it alone (its own lines go with it: Off = dimmed, nothing to set), the badge the hourglass
        assertEquals(GameUiTiles.Badge.SENT, AddonCards.badge(ThirdPartyAddons.SPOKEN))
        assertEquals("Keep it", AddonCards.lines(ThirdPartyAddons.SPOKEN, AddonCards.Env()).first().words.single())
        assertEquals(listOf("core"), cards(r).bandKeys())
    }

    /** Spoken's own Read quests: with no word from the game its state alone (no buttons), with one On / Off as Spoken has it */
    @Test fun spokensOwnReadQuests() {
        val a = ThirdPartyAddons.SPOKEN
        SpokenRead.gone()
        try {
            installed("spoken", "spoken/quests"); ThirdPartyAddons.setCore(a, true); ThirdPartyAddons.setModule(a, a.modules[0], true)
            val r = room(game = true); open(r, "spoken")
            val none = bandButtons(r).size
            shot(r, "add_23_band_spoken_read_unknown", scrollTo = 400f)
            SpokenRead.onDoc(JSONObject().put("spoken", JSONObject().put("read", false).put("readCells", JSONObject().put("on", 7).put("off", 8))),
                android.os.SystemClock.elapsedRealtime())
            lay(r)
            assertEquals("On and Off, last", none + 2, bandButtons(r).size)
            assertTrue(cards(r).bandKeys().last() == "read")
            shot(r, "add_24_band_spoken_read_off", scrollTo = 400f)
            // a press with no game to take it: Spoken's value stays shown
            tap(cards(r), bandButtons(r)[none]); lay(r)
            assertEquals(SpokenRead.View(false, "No answer"), SpokenRead.view(true, android.os.SystemClock.elapsedRealtime()))
        } finally { SpokenRead.gone() }
    }

    /** Open compendium, the card's last line: only once the game gives its cell; a press with nobody to take it says so */
    @Test fun spokensCompendium() {
        val a = ThirdPartyAddons.SPOKEN
        SpokenRead.gone()
        try {
            installed("spoken", "spoken/quests"); ThirdPartyAddons.setCore(a, true); ThirdPartyAddons.setModule(a, a.modules[0], true)
            for (l in listOf("en", "es", "fr")) {
                lang(l)
                SpokenRead.gone()
                val r = room(game = true); open(r, "spoken")
                assertEquals("$l: no word from the game, no line", "read", cards(r).bandKeys().last())
                val w = JSONObject().put("read", true).put("readCells", JSONObject().put("on", 7).put("off", 8)).put("book", 34)
                SpokenRead.onDoc(JSONObject().put("spoken", w), android.os.SystemClock.elapsedRealtime())
                lay(r)
                assertEquals(listOf("read", "book"), cards(r).bandKeys().takeLast(2))
                shot(r, "add_25_band_spoken_book_$l", scrollTo = 500f)
                tap(cards(r), bandButtons(r).last()); lay(r)
                assertEquals("No answer", SpokenRead.book(true, android.os.SystemClock.elapsedRealtime()))
                SpokenRead.bookAck(false, "After the fight", android.os.SystemClock.elapsedRealtime()); lay(r)
                shot(r, "add_26_band_spoken_book_fight_$l", scrollTo = 500f)
            }
        } finally { SpokenRead.gone(); lang("en") }
    }

    /** Spoken with no voice pack on, or one waiting for the restart, says so on the status line (player reports, 2026-12-22) */
    @Test fun spokenSaysItNeedsAVoicePack() {
        val a = ThirdPartyAddons.SPOKEN
        val up = AddonCards.Env(gameRunning = true)
        val downloaded = ThirdPartyAddons.Status(ThirdPartyAddons.Kind.DOWNLOADED, "Downloaded")
        ThirdPartyAddons.setCore(a, true)
        // the core alone downloaded: ready, no word of a pack
        live(a, "core", downloaded)
        assertEquals("", AddonCards.status(a, AddonCards.Env()))
        assertEquals("Ready: restart the game", AddonCards.status(a, up))
        assertTrue(AddonCards.lines(a, up).any { it.key == "restart" })
        // in, no pack on
        live(a, "core", null); installed("spoken")
        for (e in listOf(AddonCards.Env(), up)) assertEquals("No voice pack switched on here", AddonCards.status(a, e))
        val r = room(); open(r, "spoken"); shot(r, "add_19_band_spoken_no_pack")
        // a pack on: nothing while it is on its way, then the restart while the game runs
        ThirdPartyAddons.setModule(a, a.modules[0], true)
        assertEquals("", AddonCards.status(a, up))
        live(a, "quests", downloaded)
        assertEquals("Voice pack ready: restart the game", AddonCards.status(a, up))
        assertTrue(AddonCards.lines(a, up).any { it.key == "restart" })
        assertEquals("", AddonCards.status(a, AddonCards.Env()))
        assertEquals("Restarting...", AddonCards.status(a, AddonCards.Env(gameRunning = true, restarting = true)))
        // the pack in: nothing to say; switched off, it is still read until it moves out
        live(a, "quests", null); installed("spoken", "spoken/quests")
        assertEquals("", AddonCards.status(a, up))
        ThirdPartyAddons.setModule(a, a.modules[0], false)
        assertEquals("", AddonCards.status(a, up))
        // no other card
        installed("manners"); ThirdPartyAddons.setCore(ThirdPartyAddons.MANNERS, true)
        assertEquals("", AddonCards.status(ThirdPartyAddons.MANNERS, up))
    }

    /** a pack that waits says for what; a stopped download has its Try again, Uninstall kept */
    @Test fun aWaitingPackSaysWhyAndAStoppedOneIsTriedAgain() {
        val a = ThirdPartyAddons.SPOKEN
        installed("spoken"); ThirdPartyAddons.setCore(a, true); ThirdPartyAddons.setModule(a, a.modules[0], true)
        fun quests() = AddonCards.lines(a, AddonCards.Env()).first { it.key == "m.quests" }.value
        assertEquals("Waiting", quests())
        live(a, "quests", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.WAITING_WIFI, "Waiting for Wi-Fi"))
        assertEquals("No Wi-Fi", quests())
        live(a, "quests", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.NO_SPACE, "Needs room"))
        assertEquals("No space", quests())
        assertFalse(AddonCards.lines(a, AddonCards.Env()).any { it.key == "retry" })
        live(a, "quests", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.FAILED, "Download stopped"))
        assertEquals("Failed", quests())
        val l = AddonCards.lines(a, AddonCards.Env())
        assertEquals(listOf("core", "retry"), l.take(2).map { it.key })
        assertEquals("Uninstall", l[0].words.single()); assertEquals("Try again", l[1].words.single())
        val r = room(); open(r, "spoken"); shot(r, "add_20_band_spoken_stopped")
        // the core's own download stopped: Cancel and Try again
        installed(); live(a, "core", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.FAILED, "Download stopped"))
        assertEquals(listOf("Cancel", "Try again"), AddonCards.lines(a, AddonCards.Env()).map { it.words.single() })
    }

    /** opening Settings > Add-ons (its Import slice on screen) takes a stopped download up again; another slice, or leaving, does not */
    @Test fun openingTheTabCarriesOnAWaitingDownload() {
        val a = ThirdPartyAddons.MANNERS
        val apiF = DependencyAddons::class.java.getDeclaredField("api").apply { isAccessible = true }
        val savedApi = apiF.get(null)
        val tmp = java.nio.file.Files.createTempDirectory("addontiles").toFile()
        Settings.polestarGuide = PolestarGuide.OFF                      // nothing fetched ahead
        ThirdPartyAddons.setCore(a, true)
        val r = room()
        fun slice(g: SettingsTabs.Group) = r.groupBoxes.first { it.group == g }.parts.filterIsInstance<SettingsView>().single()
        fun st() = ThirdPartyAddons.status(a, "core")
        try {
            apiF.set(null, "http://127.0.0.1:9")                        // nobody answers: no network here
            live(a, "core", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.FAILED, "before"))
            dirF.set(ThirdPartyAddons, tmp); installed(); noFetchF.setBoolean(null, false)
            slice(SettingsTabs.Group.IMPORT).onVisibilityAggregated(false)
            slice(SettingsTabs.Group.IMPORTED).onVisibilityAggregated(true)
            assertEquals("before", st().line)
            slice(SettingsTabs.Group.IMPORT).onVisibilityAggregated(true)
            assertTrue("taken up again", st().line != "before")
            // its try ends here (stopped again, or no Wi-Fi)
            val until = System.currentTimeMillis() + 20_000
            while (st().kind == ThirdPartyAddons.Kind.DOWNLOADING && System.currentTimeMillis() < until) Thread.sleep(20)
        } finally {
            noFetchF.setBoolean(null, true); apiF.set(null, savedApi); tmp.deleteRecursively()
        }
    }

    /** Polestar: its first line is the quest guide's own On / Off (the user, 2026-11-12: "add a toggle in settings to turn it on and
     *  off"; for a base add-on Install / Uninstall IS that choice), one tap each way; when installed and on, the design's Quest tracking
     *  Vanilla / Polestar (the line ThirdPartyAddons.POLESTAR.usedIn names), then the QoL switches only with a character; Restart only
     *  while the game runs and a change waits for it */
    @Test fun polestarBand() {
        Settings.polestarGuide = PolestarGuide.ON; installed("polestar")
        GameUi.character = "Sample-Realm"
        val r = room(game = true)
        open(r, "polestar")
        assertEquals(listOf("core", "qt", "pq.1", "pq.2", "pq.4"), cards(r).bandKeys())
        val first = AddonCards.lines(ThirdPartyAddons.POLESTAR, AddonCards.Env()).first()
        assertEquals("Quest guide", first.label); assertEquals(listOf("On", "Off"), first.words); assertEquals(0, first.chosen)
        val qt = AddonCards.lines(ThirdPartyAddons.POLESTAR, AddonCards.Env())[1]
        assertTrue("usedIn names this line", ThirdPartyAddons.POLESTAR.usedIn!!.endsWith(qt.label!!))
        assertEquals(listOf("Vanilla", "Polestar"), qt.words); assertEquals(1, qt.chosen)
        shot(r, "add_06_band_polestar")
        // Auto vendor On (per character): guide On, Off, tracking Vanilla, Polestar, quest On, Off, vendor On
        tap(cards(r), bandButtons(r)[6]); lay(r)
        assertTrue(PolestarQol.on("Sample-Realm", PolestarQol.VENDOR))
        // no character: no per-character lines (no dead stops)
        GameUi.character = null; lay(r)
        assertEquals(listOf("core", "qt"), cards(r).bandKeys())
        // Quest tracking Vanilla = the guide Off (one choice): it moves out at the next start, Restart game while the game runs
        tap(cards(r), bandButtons(r)[2]); lay(r)
        assertEquals(PolestarGuide.OFF, Settings.polestarGuide)
        assertEquals("vanilla", Settings.questTracking)
        assertEquals(listOf("core", "restart"), cards(r).bandKeys())
        assertTrue("Off: dimmed", AddonCards.dimmed(ThirdPartyAddons.POLESTAR))
        assertEquals("", AddonCards.status(ThirdPartyAddons.POLESTAR, AddonCards.Env(gameRunning = true)))
        shot(r, "add_07_band_polestar_restart")
        // On: back (one tap)
        tap(cards(r), bandButtons(r)[0]); lay(r)
        assertEquals(PolestarGuide.ON, Settings.polestarGuide)
        // Off: one tap too (it was Uninstall twice)
        tap(cards(r), bandButtons(r)[1]); lay(r)
        assertEquals(PolestarGuide.OFF, Settings.polestarGuide)
    }

    /** Polestar not asked yet and not here: the guide line with neither lit; Off is ONE tap (no download started and stopped) */
    @Test fun polestarNotAskedOffInOneTap() {
        val r = room()
        open(r, "polestar")
        assertEquals(listOf("core"), cards(r).bandKeys())
        assertEquals(-1, AddonCards.lines(ThirdPartyAddons.POLESTAR, AddonCards.Env()).first().chosen)
        shot(r, "add_06b_band_polestar_not_asked")
        tap(cards(r), bandButtons(r)[1]); lay(r)
        assertEquals(PolestarGuide.OFF, Settings.polestarGuide)
        assertFalse(ThirdPartyAddons.coreWanted(ThirdPartyAddons.POLESTAR))
    }

    /** QuestTrail: only while a copy is there, last (so it never leaves a hole); its band its Uninstall */
    @Test fun questTrailCardOnlyWhileThere() {
        installed("questtrail"); ThirdPartyAddons.setCore(ThirdPartyAddons.QUESTTRAIL, true)
        Settings.polestarGuide = PolestarGuide.ON; installed("polestar", "questtrail")
        val r = room()
        assertEquals(listOf("polestar", "spoken", "manners", "foreverlootsparkles", "foreversmartgraphics", "levelsmith", "questtrail"), cards(r).cardIds())
        open(r, "questtrail")
        assertEquals(listOf("core"), cards(r).bandKeys())
        shot(r, "add_08_band_questtrail")
    }

    /** a download under way: the card's value its %, the hourglass; the band keeps its shape - Version, and the gold bar in the action's
     *  place (not a stop: nothing to press) */
    @Test fun downloadingCard() {
        ThirdPartyAddons.setCore(ThirdPartyAddons.MANNERS, true)
        live(ThirdPartyAddons.MANNERS, "core", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.DOWNLOADING, "Downloading", 42))
        val r = room()
        open(r, "manners")
        assertEquals(listOf("core"), cards(r).bandKeys())
        val l = AddonCards.lines(ThirdPartyAddons.MANNERS, AddonCards.Env()).single()
        assertEquals("Version", l.label); assertEquals(42, l.bar); assertFalse(l.action)
        assertTrue("the bar is not a stop", bandButtons(r).isEmpty())
        assertEquals("the % is the value word", "", AddonCards.status(ThirdPartyAddons.MANNERS, AddonCards.Env()))
        shot(r, "add_09_band_manners_downloading")
    }

    /** FOREVER LOOT SPARKLES (the user, 2026-11-30: "Add it, optional and off"): its card is there, off (no badge, dimmed, its size),
     *  and its band says - before Install and after - what it does and the game setting it leaves on, in full, wrapped under the lines
     *  (never cut with an ellipsis); es / fr have their own words, the console line itself untranslated */
    @Test fun lootSparklesCardSaysTheSettingItLeaves() {
        val a = ThirdPartyAddons.SPARKLES
        val r = room()
        assertTrue("its card", "foreverlootsparkles" in cards(r).cardIds())
        assertNull("off: no badge", AddonCards.badge(a)); assertTrue(AddonCards.dimmed(a))
        assertEquals("1 MB", AddonCards.value(a))
        open(r, "foreverlootsparkles")
        assertEquals(listOf("core"), cards(r).bandKeys())
        assertEquals("Install", AddonCards.lines(a, AddonCards.Env()).single().words.single())
        val en = cards(r).noteLines()
        assertTrue("wrapped onto lines of its own: $en", en.size >= 2)
        assertEquals("every word, none cut", a.note, en.joinToString(" "))
        assertTrue(en.none { it.endsWith("…") })
        assertTrue("under the band's lines", cards(r).noteBox()!!.top >= bandButtons(r).maxOf { it.bottom })
        shot(r, "add_18_band_lootsparkles")
        // installed, the same words with its Uninstall
        installed("foreverlootsparkles"); ThirdPartyAddons.setCore(a, true); lay(r)
        assertEquals("Uninstall", AddonCards.lines(a, AddonCards.Env()).first().words.single())
        assertEquals(a.note, cards(r).noteLines().joinToString(" "))
        // no other card carries a note
        open(r, "manners"); assertTrue(cards(r).noteLines().isEmpty()); assertNull(cards(r).noteBox())
        for (l in listOf("es", "fr")) {
            lang(l)
            val t = Tr.t(a.note!!)
            assertTrue("$l: its own words", t != a.note)
            assertTrue("$l: the console line as typed", t.contains("/console outlineModeShowLootEffectWhenDisabled 0"))
            assertTrue("$l: what it does", Tr.t(a.what) != a.what)
            val r2 = room(); open(r2, "foreverlootsparkles")
            assertEquals(t, cards(r2).noteLines().joinToString(" "))
            shot(r2, "add_18_band_lootsparkles_$l")
        }
        lang("en")
    }

    /** Manners installed with the game up: the design's "Settings" action has no page to open - the registry gives Manners (and every
     *  add-on) no settings page (ThirdPartyAddons.MANNERS.settings == null) - so the band is Uninstall alone, as without the game (no
     *  dead stops); a registry page would add its Open line after the add-on's own lines */
    @Test fun mannersBandWithTheGameUp() {
        installed("manners"); ThirdPartyAddons.setCore(ThirdPartyAddons.MANNERS, true)
        assertNull(ThirdPartyAddons.MANNERS.settings)
        val r = room(game = true)
        open(r, "manners")
        assertEquals(listOf("core"), cards(r).bandKeys())
        shot(r, "add_17_band_manners_game_up")
    }

    /** the rest of the tab under the cards: Voice (the first folding group, open as the tab shows: the user's "first open" pick) and
     *  Imported (folded), then both open - shots of the compact rows with their ONE button */
    @Test fun voiceAndImportedUnderTheCards() {
        val wasOffered = VoiceModels.offered
        val cache = ImportedAddons::class.java.getDeclaredField("listCache").apply { isAccessible = true }
        val savedList = cache.get(ImportedAddons)
        try {
            VoiceModels.offered = { true }
            cache.set(ImportedAddons, listOf(ImportedAddons.Imported("Bagnon", "Bagnon", "11.0", 1_400_000L, 0L),
                ImportedAddons.Imported("Details", "Details! Damage Meter", "3.4.1", 6_200_000L, 0L)))
            installed("polestar"); Settings.polestarGuide = PolestarGuide.ON
            val r = room()
            assertTrue("Voice opens with the tab", SettingsTabs.Group.VOICE in r.open)
            assertTrue("Imported folded", SettingsTabs.Group.IMPORTED !in r.open)
            assertTrue("the cards always open", SettingsTabs.Group.CARDS in r.open)
            shot(r, "add_18_voice_imported", scrollTo = 300f)
            r.toggle(SettingsTabs.Group.IMPORTED); lay(r)
            assertTrue(SettingsTabs.Group.IMPORTED in r.open)
            shot(r, "add_18b_voice_imported_open", scrollTo = 600f)
        } finally {
            VoiceModels.offered = wasOffered
            cache.set(ImportedAddons, savedList)
        }
    }

    // ---------------------------------------------------------------- the controller

    /** Down from the tabs: Import, then the cards; A opens a band with the cursor on its card; Down into the band; B back on the card;
     *  B again the tab row */
    @Test fun aOpensTheBandAndBStepsBack() {
        installed("manners"); ThirdPartyAddons.setCore(ThirdPartyAddons.MANNERS, true)
        val r = room(); hold(r)
        var left = false
        r.pad.onLeave = { left = true }
        assertTrue(r.pad.onTabRow)
        shot(r, "add_00_landing")                                       // the room's landing: the tab row (core's SettingsPad)
        press(r, "PADDDOWN")                                            // Import
        press(r, "PADDDOWN")                                            // the cards' row, the card nearest in x (the middle one)
        val boxes = cardBoxes(r)
        val manners = boxes.getValue("manners")
        assertEquals(manners, r.pad.focusBox())
        shot(r, "add_14_cursor_on_card")
        press(r, "PADDLEFT"); press(r, "PADDLEFT")
        assertEquals(boxes.values.first(), r.pad.focusBox())
        press(r, "PADDLEFT")                                            // the row's end: it stays
        assertEquals(boxes.values.first(), r.pad.focusBox())
        press(r, "PADDRIGHT"); press(r, "PADDRIGHT")
        assertEquals(manners, r.pad.focusBox())
        press(r, "PAD1")
        assertEquals("manners", cards(r).openCard)
        assertEquals("the cursor stays on the card", manners, r.pad.focusBox())
        shot(r, "add_15_cursor_on_open_card")
        press(r, "PADDDOWN")
        val inBand = r.pad.focusBox()!!
        assertTrue("into the band", inBand.top > manners.bottom)
        shot(r, "add_10_cursor_in_band")
        press(r, "PAD2")
        assertNull(cards(r).openCard)
        assertEquals("back on its card", manners, r.pad.focusBox())
        press(r, "PAD2")
        assertTrue(r.pad.onTabRow)
        assertFalse(left)
        // every card is a stop
        val stops = r.pad.targetBoxes()
        for ((id, b) in cardBoxes(r)) assertTrue("$id is a stop", stops.any { it == b })
    }

    /** one band in the room: a card's band closes when another opens, and leaving the tab closes it */
    @Test fun oneBandAtATime() {
        val r = room()
        open(r, "spoken"); open(r, "manners")
        assertEquals("manners", cards(r).openCard)
        open(r, "manners")
        assertNull(cards(r).openCard)
        open(r, "spoken")
        r.show(SettingsTabs.Tab.TOP); lay(r)
        assertNull(cards(r).openCard)
    }

    // ---------------------------------------------------------------- the themes (shots only)

    /** the tab and an open band under the OLED and dark presets (there is no light preset: ThemePresets.ALL is Classic, OLED x7,
     *  Dark x3) - the themes area's own render set: OLED Bronze, OLED Rose, Dark Silver */
    @Test fun shotsThemes() {
        out ?: return
        installed("spoken", "polestar"); ThirdPartyAddons.setCore(ThirdPartyAddons.SPOKEN, true); Settings.polestarGuide = PolestarGuide.ON
        for (t in listOf("oled_bronze", "oled_rose", "dark_silver")) {
            Theme.use(t)
            val r = room()
            shot(r, "add_16_${t}_tab")
            open(r, "spoken"); shot(r, "add_16_${t}_band")
        }
    }

    // ---------------------------------------------------------------- the pictures (shots only)

    /** es / fr, no kit, and a sheet of the four pictures at band size, kit and no kit */
    @Test fun shotsLanguagesNoKitAndSheet() {
        val d = out ?: return
        installed("spoken"); ThirdPartyAddons.setCore(ThirdPartyAddons.SPOKEN, true)
        Settings.polestarGuide = PolestarGuide.ON; installed("polestar", "spoken")
        for (l in listOf("es", "fr")) {
            lang(l)
            val r = room(); open(r, "spoken"); shot(r, "add_11_$l")
        }
        lang("en")
        val nk = room(kit = false); shot(nk, "add_12_nokit")
        open(nk, "spoken"); shot(nk, "add_13_nokit_band")
        // the sheet: each picture at the band's 438 x 220, kit (top row) and no kit (bottom row)
        installed("polestar", "spoken", "manners", "foreverlootsparkles", "questtrail"); ThirdPartyAddons.setCore(ThirdPartyAddons.QUESTTRAIL, true)
        val sheet = Bitmap.createBitmap(5 * 458 + 20, 2 * 260 + 20, Bitmap.Config.ARGB_8888)
        val c = Canvas(sheet); c.drawColor(Theme.ink)
        val p = Paint().apply { color = android.graphics.Color.WHITE; textSize = 18f }
        for ((row, kit) in listOf(true, false).withIndex()) {
            if (kit) art() else art(null)
            val adds = listOf(ThirdPartyAddons.POLESTAR, ThirdPartyAddons.SPOKEN, ThirdPartyAddons.MANNERS, ThirdPartyAddons.SPARKLES,
                ThirdPartyAddons.QUESTTRAIL)
            repeat(2) {
                for ((i, a) in adds.withIndex()) {
                    val r = RectF(20f + i * 458f, 30f + row * 260f, 20f + i * 458f + 438f, 30f + row * 260f + 220f)
                    AddonPictures.draw(c, app, a, r, kit = kit)
                    c.drawText("${a.title}${if (kit) "" else " (no kit)"}", r.left, r.top - 8f, p)
                }
                org.robolectric.shadows.ShadowLooper.idleMainLooper(); Thread.sleep(300); org.robolectric.shadows.ShadowLooper.idleMainLooper()
            }
        }
        d.mkdirs()
        File(d, "add_pictures_sheet.png").outputStream().use { sheet.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    /**
     * NEWER VERSIONS ON THE CARD (the user, 2026-11-29: "new version notices that can be updated from the apps addons"): a newer GitHub
     * release is a notice in the band's status line with its own line "Not tested / by DS Forever" and Update (its size); only the press
     * takes it; then "Tested version" with Go back; an untested version in says so; Go back says when it happens. es / fr words.
     */
    @Test fun aNewerVersionIsANoticeWithUpdateThenGoBack() {
        // int/1549: Spoken is HELD on 3.13.2 since fix/spoken-hold (no notice, no Update), so the notice / Update / Go back flow is
        // shown on an unheld copy of it, put in the registry for this test only
        val all = ThirdPartyAddons.ALL
        val a = ThirdPartyAddons.SPOKEN.copy(held = null)
        val reg = ThirdPartyAddons::class.java.getDeclaredField("ALL").apply { isAccessible = true }   // its setter is the module's own
        reg.set(null, all.map { if (it.id == a.id) a else it })
        try { newerVersionFlow(a) } finally { reg.set(null, all) }
    }

    private fun newerVersionFlow(a: ThirdPartyAddons.Addon) {
        // a voice pack in: without one the status line says that first
        installed("spoken", "spoken/quests"); ThirdPartyAddons.setCore(a, true); ThirdPartyAddons.setModule(a, a.modules[0], true)
        val st = stateF.get(ThirdPartyAddons) as JSONObject
        st.put("spoken/core/latest", JSONObject().put("tag", "spoken/v3.14.0").put("asset", "Spoken-3.14.0.zip").put("bytes", 73_000_000L)
            .put("sha256", "b".repeat(64)))
        var ls = AddonCards.lines(a, AddonCards.Env())
        assertEquals(listOf("core", "update"), ls.map { it.key }.take(2))
        ls.first { it.key == "update" }.let { u ->
            assertEquals("Not tested", u.label); assertEquals("by DS Forever", u.value); assertEquals(listOf("Update (73 MB)"), u.words); assertTrue(u.action)
        }
        assertEquals("3.13.2", ls.first().value)
        assertEquals("A newer version is out: Spoken 3.14.0 (you have 3.13.2)", AddonCards.status(a, AddonCards.Env()))
        assertEquals(GameUiTiles.Badge.ON, AddonCards.badge(a))
        lang("es")
        try {
            assertEquals("Hay una versión nueva: Spoken 3.14.0 (tienes 3.13.2)", AddonCards.status(a, AddonCards.Env()) { Tr.t(it) })
            assertEquals("Actualizar (73 MB)", Tr.t("Update (73 MB)"))
            assertEquals("Sin probar", Tr.t("Not tested"))
        } finally { lang("en") }
        var r = room(); open(r, "spoken"); shot(r, "add_21_band_update_notice")
        // the press (the band's Update): the way back offered, the notice gone, the version in still in use
        assertTrue(ThirdPartyAddons.takeUpdate(a))
        ls = AddonCards.lines(a, AddonCards.Env())
        assertFalse("update" in ls.map { it.key })
        ls.first { it.key == "goback" }.let { g -> assertEquals("Tested version", g.label); assertEquals("3.13.2", g.value); assertEquals(listOf("Go back"), g.words) }
        assertEquals("Update to Spoken 3.14.0: not tested by DS Forever", AddonCards.status(a, AddonCards.Env()))
        assertTrue(ThirdPartyAddons.coreInstalled(a))
        // in (the start step moved it): untested, said so; the Version is the one in the game
        st.put("spoken/core", JSONObject().put("in", "spoken/v3.14.0").put("taken", "spoken/v3.14.0")
            .put("prev", JSONObject().put("tag", "spoken/v3.13.2").put("dirs", JSONObject().put("Spoken", "Spoken-3.13.2-20261129-120000"))))
        assertEquals("Spoken 3.14.0 is not tested by DS Forever", AddonCards.status(a, AddonCards.Env()))
        assertEquals("3.14.0", AddonCards.lines(a, AddonCards.Env()).first().value)
        assertEquals(GameUiTiles.Badge.ON, AddonCards.badge(a))
        lang("fr")
        try { assertEquals("Spoken 3.14.0 n'est pas testé par DS Forever", AddonCards.status(a, AddonCards.Env()) { Tr.t(it) }) }
        finally { lang("en") }
        r = room(); open(r, "spoken"); shot(r, "add_22_band_untested_goback")
        // Go back: it happens at the next start, the line goes
        ThirdPartyAddons.goBack(a)
        assertEquals("Going back to the tested version at the next start", AddonCards.status(a, AddonCards.Env()))
        assertFalse("goback" in AddonCards.lines(a, AddonCards.Env()).map { it.key })
        assertTrue("Restart offered while the game runs", AddonCards.waitsForStart(a))
    }
}

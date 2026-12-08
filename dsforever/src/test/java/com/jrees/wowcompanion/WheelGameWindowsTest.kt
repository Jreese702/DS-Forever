package com.jrees.wowcompanion

import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE PAUSE WHEEL'S GAME WINDOWS (feat/wheel-game-windows; the owner's ruling 2026-12-02, issue 651 "no collections tab at all": "Open
 * game windows" - Collections, Clock and Minimap Settings open the GAME'S OWN windows, no longer "Coming later"; B closes back to Home
 * as other rooms; a window that cannot open in a fight says "After the fight") and the chooser's MOUNTS TAB ("Also mounds should be
 * options in controller bindings"), off-device: [HomePauseModel], [GameWindows], [ChooserTabs], and the add-on's own numbers read from
 * Radial.lua / PadTabCtl.lua / Book.lua. tools/test_wheel_windows.py proves the add-on's half under the stubbed game.
 */
class WheelGameWindowsTest {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }
    private val addons = File(src, "../../../../assets/companion/addons")
    private fun lua(name: String) = File(addons, "WowCompanionSpells/$name").readText()

    @After fun down() = GameWindows.reset()

    private fun doc(why: String = "login", shown: String = "", fight: Boolean = false, trk: Boolean = true, has: String = "collections,time,tracking",
                    x: String = """"time":27""") = JSONObject("""{"type":"gwin","v":"w1","why":"$why","row":"radial",
        "cols":{"collections":24,"time":25},"x":{$x},
        "has":{${has.split(",").filter { it.isNotEmpty() }.joinToString(",") { "\"$it\":true" }}},
        "shown":{${shown.split(",").filter { it.isNotEmpty() }.joinToString(",") { "\"$it\":true" }}},
        ${if (trk) """"trk":{"x":900,"y":80,"w":20,"h":20},""" else ""}"fight":$fight}""")

    private fun slice(key: String): HomePauseModel.Slice =
        HomePauseModel.PAGES.flatten().filterNotNull().first { it.key == key }

    // ---------------------------------------------------------------- the wheel: three slices are the game's windows now

    @Test fun theThreeSlicesAreGameWindowsNotComingLater() {
        for (k in listOf(GameWindows.CLOCK, GameWindows.TRACKING)) {
            val s = slice(k)
            assertEquals("$k is a game window", HomePauseModel.Kind.WINDOW, s.kind)
            assertTrue("$k can be picked", s.enabled)
        }
        // feat/collections-room (the user, 2026-12-08, "Own room, all tabs"): Collections opens our room; the game's window is the
        // room's "Game window" button (GameWindows.COLLECTIONS kept for it)
        assertEquals(HomePauseModel.Kind.ROOM, slice(GameWindows.COLLECTIONS).kind)
        assertEquals("COLLECTIONS", slice(GameWindows.COLLECTIONS).room)
        assertTrue(slice(GameWindows.COLLECTIONS).enabled)
        assertEquals("Collections", slice("collections").label)
        assertEquals("Clock", slice("time").label)
        assertEquals("Minimap Settings", slice("tracking").label)
        // feat/shop-slice (the user, 2026-12-08): the Shop is a game window too; (the 1610 merge) Legacy is feat/legacy-room's own room
        assertEquals(HomePauseModel.Kind.WINDOW, slice("store").kind)
        assertEquals("Shop", slice("store").label)
        assertEquals(HomePauseModel.Kind.ROOM, slice("legacy").kind)
        assertEquals("LEGACY", slice("legacy").room)
    }

    @Test fun theirPlacesOnTheWheelAreTheGamesOwn() {
        // page 1: Minimap Settings S, Collections SE (the game's 7 / 8); page 3: Clock E (the game's 1), kit order 0 = up, clockwise
        assertEquals("tracking", HomePauseModel.PAGES[0][HomePauseModel.fromGame(6)]?.key)
        assertEquals("collections", HomePauseModel.PAGES[0][HomePauseModel.fromGame(7)]?.key)
        assertEquals("time", HomePauseModel.PAGES[2][HomePauseModel.fromGame(0)]?.key)
    }

    @Test fun aGreyFromTheViewKeepsTheWheelOpenWithItsLine() {
        val f = HomePauseModel.Flow()
        f.turn(-1)                                                       // page 1 (LEFT): Minimap Settings and Collections
        f.winOff = mapOf(GameWindows.TRACKING to GameWindows.FIGHT_LINE, GameWindows.COLLECTIONS to GameWindows.FIGHT_LINE)
        val s = f.slices()[HomePauseModel.fromGame(6)]!!
        assertFalse(s.enabled)
        assertEquals("After the fight", s.offLine)
        val a = f.touch(HomePauseModel.fromGame(6))
        assertTrue("a refusal: the wheel stays", a is HomePauseModel.Act.Refuse)
        // the Collections ROOM is not a game window: a fight does not grey it (the room itself refuses what a fight forbids)
        assertEquals("Collections (our room) is not greyed", true, f.slices()[HomePauseModel.fromGame(7)]?.enabled)
        f.winOff = emptyMap()
        assertEquals(HomePauseModel.Act.Pick(slice("tracking")), f.touch(HomePauseModel.fromGame(6)))
    }

    // ---------------------------------------------------------------- GameWindows: where a pick goes

    @Test fun collectionsAndClockTapTheirSecureCells() {
        val d = GameWindows.parse(doc())
        assertEquals(GameWindows.Open.Cell("radial", 24), GameWindows.open(GameWindows.COLLECTIONS, d, fight = false))
        assertEquals(GameWindows.Open.Cell("radial", 25), GameWindows.open(GameWindows.CLOCK, d, fight = false))
        assertEquals("Minimap Settings asks for the box first", GameWindows.Open.Info, GameWindows.open(GameWindows.TRACKING, d, fight = false))
    }

    @Test fun aFightGreysCollectionsAndMinimapSettingsNotTheClock() {
        val d = GameWindows.parse(doc(fight = true))
        assertEquals(GameWindows.Open.Refuse("After the fight"), GameWindows.open(GameWindows.COLLECTIONS, d, fight = true))
        assertEquals(GameWindows.Open.Refuse("After the fight"), GameWindows.open(GameWindows.TRACKING, d, fight = true))
        assertEquals(GameWindows.Open.Cell("radial", 25), GameWindows.open(GameWindows.CLOCK, d, fight = true))
        assertEquals("After the fight", GameWindows.offLine(GameWindows.COLLECTIONS, d, true))
        assertNull(GameWindows.offLine(GameWindows.CLOCK, d, true))
    }

    @Test fun anOlderAddOnOrAMissingButtonSaysWhy() {
        assertEquals(GameWindows.Open.Refuse(GameWindows.NO_ADDON_LINE), GameWindows.open(GameWindows.COLLECTIONS, null, fight = false))
        val none = GameWindows.parse(doc(has = "time", trk = false))
        assertEquals(GameWindows.Open.Refuse(GameWindows.NOT_HERE_LINE), GameWindows.open(GameWindows.COLLECTIONS, none, fight = false))
        assertEquals(GameWindows.Open.Refuse(GameWindows.NOT_HERE_LINE), GameWindows.open(GameWindows.TRACKING, none, fight = false))
        assertNull(GameWindows.trackingBox(none))
    }

    @Test fun aWindowAlreadyShownJustClosesTheWheel() {
        val d = GameWindows.parse(doc(shown = "collections"))
        assertEquals(GameWindows.Open.Shown, GameWindows.open(GameWindows.COLLECTIONS, d, fight = false))
    }

    @Test fun theTrackingBoxIsPressedAtItsCentre() {
        val b = GameWindows.trackingBox(GameWindows.parse(doc(why = "info")))!!
        assertEquals(910.0, b.cx, 0.001)
        assertEquals(90.0, b.cy, 0.001)
    }

    // ---------------------------------------------------------------- B closes back to Home

    @Test fun bClosesTheWindowTheWheelOpenedNewestFirst() {
        GameWindows.onDoc(doc(), 0L)
        GameWindows.markOpened(GameWindows.CLOCK, 0L)
        assertNull("not shown yet: B is Home's", GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
        GameWindows.onDoc(doc(why = "show", shown = "time"), 100L)
        assertEquals(GameWindows.Open.Cell("radial", 27), GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
        // both open, Collections the newer: its close cell first
        GameWindows.markOpened(GameWindows.COLLECTIONS, 200L)
        GameWindows.onDoc(doc(why = "show", shown = "time,collections", x = """"time":27,"collections":26"""), 300L)
        assertEquals(GameWindows.Open.Cell("radial", 26), GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
    }

    @Test fun aWindowThePlayerOpenedIsNotBs() {
        GameWindows.onDoc(doc(shown = "time"), 0L)
        assertNull("the clock shows, but the wheel did not open it", GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
    }

    @Test fun aWindowClosedElsewhereIsForgottenAfterTheGrace() {
        GameWindows.markOpened(GameWindows.CLOCK, 0L)
        GameWindows.onDoc(doc(), 500L)
        assertEquals("a document right after the tap keeps the mark", listOf(GameWindows.CLOCK), GameWindows.opened)
        GameWindows.onDoc(doc(), GameWindows.GRACE_MS + 10L)
        assertTrue("closed in the game: forgotten", GameWindows.opened.isEmpty())
    }

    // ---------------------------------------------------------------- the Shop (feat/shop-slice; the user, 2026-12-08: "make the shop
    // button link to the shop menu on the top screen"): Radial.lua r33's cells 28 (open) / 29 (close), both a click on StoreMicroButton

    private fun shopDoc(why: String = "login", shown: Boolean = false, fight: Boolean = false, has: Boolean = true, off: String? = null,
                        offt: String? = null, v: String = "w2") = JSONObject("""{"type":"gwin","v":"$v","why":"$why","row":"radial",
        "cols":{"collections":24,"time":25,"store":28},"x":{"time":27${if (shown) ""","store":29""" else ""}},
        "has":{"collections":true,"time":true,"tracking":true${if (has) ""","store":true""" else ""}},
        "shown":{${if (shown) """"store":true""" else ""}},
        ${off?.let { """"off":{"store":"$it"},""" } ?: ""}${offt?.let { """"offt":{"store":"$it"},""" } ?: ""}"fight":$fight}""")

    @Test fun shopIsPage1sNorthSliceAGameWindow() {
        // the game's slice 3 (N) on page 1, as gamepadradial.lua's "store"
        assertEquals("store", HomePauseModel.PAGES[0][HomePauseModel.fromGame(2)]?.key)
        assertEquals(GameWindows.STORE, slice("store").key)
        assertTrue(GameWindows.STORE in GameWindows.KEYS)
    }

    @Test fun shopTapsItsSecureCell() {
        val d = GameWindows.parse(shopDoc())!!
        assertEquals(2, d.ver)
        assertEquals(GameWindows.Open.Cell("radial", 28), GameWindows.open(GameWindows.STORE, d, fight = false))
        assertNull("lit on the wheel", GameWindows.offLine(GameWindows.STORE, d, false))
    }

    @Test fun shopGreysWithTheGamesReason() {
        assertEquals("the game's own words when short", "The Shop is currently unavailable.",
            GameWindows.offLine(GameWindows.STORE, GameWindows.parse(shopDoc(has = false, off = "unavailable", offt = "The Shop is currently unavailable.")), false))
        assertEquals(GameWindows.SHOP_OFF_LINE, GameWindows.offLine(GameWindows.STORE, GameWindows.parse(shopDoc(has = false, off = "unavailable")), false))
        assertEquals(GameWindows.SHOP_KIOSK_LINE, GameWindows.offLine(GameWindows.STORE, GameWindows.parse(shopDoc(has = false, off = "kiosk")), false))
        assertEquals(GameWindows.NOT_HERE_LINE, GameWindows.offLine(GameWindows.STORE, GameWindows.parse(shopDoc(has = false, off = "hidden")), false))
        val long = "x".repeat(GameWindows.OFF_TEXT_MAX + 1)
        assertEquals("too long for the line: ours", GameWindows.SHOP_OFF_LINE,
            GameWindows.offLine(GameWindows.STORE, GameWindows.parse(shopDoc(has = false, off = "unavailable", offt = long)), false))
        assertEquals("a fight", GameWindows.FIGHT_LINE, GameWindows.offLine(GameWindows.STORE, GameWindows.parse(shopDoc(fight = true)), true))
    }

    @Test fun anOlderAddOnHasNoShop() {
        assertEquals(GameWindows.Open.Refuse(GameWindows.NO_ADDON_LINE), GameWindows.open(GameWindows.STORE, GameWindows.parse(doc()), fight = false))
        assertEquals(GameWindows.Open.Refuse(GameWindows.NO_ADDON_LINE), GameWindows.open(GameWindows.STORE, null, fight = false))
        // Collections is unchanged by the older document
        assertEquals(GameWindows.Open.Cell("radial", 24), GameWindows.open(GameWindows.COLLECTIONS, GameWindows.parse(doc()), fight = false))
    }

    @Test fun shopAlreadyShownJustClosesTheWheel() {
        assertEquals(GameWindows.Open.Shown, GameWindows.open(GameWindows.STORE, GameWindows.parse(shopDoc(shown = true)), fight = false))
    }

    @Test fun bClosesTheShopTheWheelOpened() {
        GameWindows.onDoc(shopDoc(), 0L)
        GameWindows.markOpened(GameWindows.STORE, 0L)
        assertNull("not shown yet: B is Home's", GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
        GameWindows.onDoc(shopDoc(why = "store", shown = true), 300L)
        assertEquals(GameWindows.Open.Cell("radial", 29), GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
        GameWindows.onDoc(shopDoc(why = "store"), GameWindows.GRACE_MS + 400L)
        assertTrue("closed: forgotten", GameWindows.opened.isEmpty())
    }

    @Test fun aShopThePlayerOpenedIsNotBs() {
        GameWindows.onDoc(shopDoc(shown = true), 0L)
        assertNull(GameWindows.closeFor(GameWindows.doc, GameWindows.opened))
    }

    @Test fun theWheelGreysTheShopFromTheView() {
        val f = HomePauseModel.Flow()
        f.turn(-1)
        val at = HomePauseModel.fromGame(2)
        f.winOff = mapOf(GameWindows.STORE to GameWindows.SHOP_OFF_LINE)
        val a = f.touch(at)
        assertTrue("greyed: the wheel stays", a is HomePauseModel.Act.Refuse)
        assertEquals(GameWindows.SHOP_OFF_LINE, (a as HomePauseModel.Act.Refuse).slice.offLine)
        f.winOff = emptyMap()
        assertEquals(HomePauseModel.Act.Pick(slice("store")), f.touch(at))
    }

    // ---------------------------------------------------------------- the add-on agrees

    @Test fun theAddOnsColumnsAndTagsMatch() {
        val rad = lua("Radial.lua")
        assertTrue(Regex("""local RV = "r(\d+)"""").find(rad)!!.groupValues[1].toInt() >= 33)
        assertTrue("the Shop's cells", rad.contains("GW = { V = \"w2\", N = 6") && rad.contains("store = CELLS + 4") &&
            rad.contains("store = CELLS + 5") && rad.contains("store = \"StoreMicroButton\""))
        assertTrue("the pause row's wininfo", rad.contains("[11] = \"wininfo\"") && GameWindows.INFO_COL == 11)
        assertTrue("the six cells after the 24 items (r33: the Shop's two)", rad.contains("GW.COL = { collections = CELLS, time = CELLS + 1, store = CELLS + 4 }")
            && rad.contains("local ROW, CELLS = \"radial\", 24"))
        assertTrue("the game's own buttons", rad.contains("collections = \"CollectionsMicroButton\", time = \"TimeManagerClockButton\""))
        val code = rad.lines().joinToString("\n") { it.substringBefore("--") }
        for (bad in listOf("SetBinding", "SetCVar", "CreateMacro", "ToggleCollectionsJournal", "TimeManager_Toggle", "ShowUIPanel",
                "ToggleStoreUI", "StoreFrame_SetShown"))
            assertFalse("Radial.lua calls no $bad", code.contains(bad))
    }

    // ---------------------------------------------------------------- the chooser's Mounts tab

    @Test fun mountsIsATabOfItsOwnBesideTheSpellTabs() {
        // PadTabCtl p70: an add-on from p70 merges Professions and Mounts into General; p67-p69 keep the six
        assertEquals(listOf("spells", "general", "professions", "mounts", "extra", "macros"), ChooserTabs.keys(false, merged = false))
        assertEquals("a fight spell's chooser: the spell tabs only", listOf("spells", "general", "professions"), ChooserTabs.keys(true, merged = false))
        assertFalse("Extra has no Mounts category", "mount" in ChooserTabs.CATS)
        assertEquals("Mounts", ChooserTabs.tabWord("mounts"))
        assertFalse("a list, not an icon grid (names read better)", "mounts" in ChooserTabs.GRID_TABS)
        // the add-on's lists, the same order
        assertTrue(lua("PadTabCtl.lua").contains("local CTABS = { \"spells\", \"general\", \"extra\", \"macros\" }"))     // p70
        assertTrue(lua("PadTabCtl.lua").contains("CATS = { \"cmd\", \"ds\", \"bind\", \"item\" }"))
    }

    @Test fun anOlderAddOnKeepsMountsInExtra() {
        assertTrue(ChooserTabs.mountsTab(67)); assertTrue(ChooserTabs.mountsTab(null))
        assertFalse(ChooserTabs.mountsTab(66))
        assertEquals(ChooserTabs.LEGACY_TABS, ChooserTabs.keys(false, mountsTab = false, merged = false))
        assertTrue("mount" in ChooserTabs.cats(false))
        val ctl = PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p66","c":{"on":true}}"""))!!
        assertFalse(ctl.mountsTab)
        assertTrue(PadMapModel.parseCtl(JSONObject("""{"type":"padtabctl","v":"p67","c":{"on":true}}"""))!!.mountsTab)
    }

    @Test fun theTabsByTouchKeepTheirCodesAndTheSixthIs34() {
        assertEquals(CastStripModel.page2(6), ChooserTabs.touchCells("spells"))
        assertEquals(CastStripModel.page2(9), ChooserTabs.touchCells("mounts"))
        assertEquals(CastStripModel.page2(10), ChooserTabs.touchCells("extra"))
        assertEquals(PadMapModel.page4(34), ChooserTabs.touchCells("macros"))
        assertTrue("Book b96 answers 34 with the sixth tab", lua("Book.lua").contains("P2.P4[34] = function(pt)") &&
            lua("Book.lua").contains("pt.touchChooserTab(6)"))
    }
}

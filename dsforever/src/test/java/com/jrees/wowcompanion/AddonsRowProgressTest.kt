package com.jrees.wowcompanion

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * 1545 (the user, on test 1545 with the new third-party pins downloading after the update: "Why does the screen show addons complete
 * while downloading addons? It should show a progress bar there"). The start screen's Add-ons row counted only our own WowCompanion set
 * (SetupFlow.checks: "Add-ons: installed" with the tick) while ThirdPartyAddons' worker downloaded Polestar 0.4.3.1, Spoken 3.13.2 and
 * its packs and Manners 1.12.6 behind it. Now: while a package is on its way the row says what, with the worker's real bytes and a bar
 * (SetupFlow.bar), "still downloading" once Play can start, and "installed" only once every wanted add-on is in. Play's gating is as
 * before (the downloads never hold it).
 */
class AddonsRowProgressTest {
    private lateinit var tmp: File
    private val choices = HashMap<String, Boolean>()
    private val realBaseChoice = ThirdPartyAddons.baseChoice

    @Before fun up() {
        tmp = Files.createTempDirectory("addonsrow").toFile()
        ThirdPartyAddons.noFetch = true
        ThirdPartyAddons.ALL = listOf(ThirdPartyAddons.SPOKEN, ThirdPartyAddons.POLESTAR, ThirdPartyAddons.QUESTTRAIL, ThirdPartyAddons.MANNERS)
        ThirdPartyAddons.baseChoice = { a -> if (a.id == ThirdPartyAddons.POLESTAR.id) true else null }   // Polestar: Yes
        ThirdPartyAddons.start(object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = choices[k] ?: d
            override fun put(k: String, v: Boolean) { choices[k] = v }
        }, File(tmp, "private"))
    }

    @After fun down() {
        ThirdPartyAddons.noFetch = false
        ThirdPartyAddons.baseChoice = realBaseChoice
        tmp.deleteRecursively()
    }

    /** the start screen as on the Thor after 1545's update: our set in, the art ready (Play can start) */
    private val ready = SetupFlow.Inputs(path = "/storage/emulated/0/WoW Forever", folderFound = true, loginSaved = true,
        art = SetupFlow.Art.READY, addonsInstalled = true, client = "1.60.1.70685 (up to date)", maps = true)

    private fun row(i: SetupFlow.Inputs) = SetupFlow.checks(i).first { it.label.startsWith("Add-ons") || it.label.startsWith("Installing add-ons") }

    private fun polestarDownloading(got: Long) = ThirdPartyAddons.previewLive(ThirdPartyAddons.POLESTAR, "core",
        ThirdPartyAddons.Status(ThirdPartyAddons.Kind.DOWNLOADING, "Downloading", (got * 100 / ThirdPartyAddons.POLESTAR.core.bytes).toInt(),
            got, ThirdPartyAddons.POLESTAR.core.bytes))

    @Test fun aDownloadRunningIsTheRowWithItsBytesNeverTheTick() {
        polestarDownloading(42_000_000)
        val g = ThirdPartyAddons.getting()
        assertNotNull("the worker's download is seen", g)
        assertEquals(SetupFlow.AddonsGet.Kind.DOWNLOADING, g!!.kind)
        assertEquals("Polestar 0.4.3.1", g.name)
        assertEquals(42_000_000L, g.got)
        assertEquals(ThirdPartyAddons.POLESTAR.core.bytes, g.total)
        val i = ready.copy(addonsGet = g)
        val r = row(i)
        assertTrue(SetupFlow.canPlay(i))                                                     // the download never holds Play
        assertEquals(SetupFlow.Mark.WAIT, r.mark)                                            // no tick while it downloads
        assertTrue(r.full)
        val total = (ThirdPartyAddons.POLESTAR.core.bytes + 500_000) / 1_000_000
        assertEquals("Add-ons: still downloading Polestar 0.4.3.1: 42 of $total MB", r.label)
        val bar = SetupFlow.bar(r, i)
        assertNotNull("a bar under the row", bar)
        assertEquals(42_000_000f / ThirdPartyAddons.POLESTAR.core.bytes, bar!!, 0.001f)
        // the terse top box keeps all its words (not just "Add-ons")
        assertEquals(r.label, SetupFlow.terse(listOf(r)).single().label)
    }

    @Test fun beforePlayCanStartItSaysDownloadingAndTheBarMoves() {
        polestarDownloading(80_000_000)
        val i = ready.copy(art = SetupFlow.Art.RUNNING, artPercent = 40, addonsGet = ThirdPartyAddons.getting())
        assertFalse(SetupFlow.canPlay(i))
        assertTrue(row(i).label.startsWith("Add-ons: downloading Polestar 0.4.3.1: 80 of "))
        val a = SetupFlow.bar(row(i), i)!!
        polestarDownloading(90_000_000)
        val j = i.copy(addonsGet = ThirdPartyAddons.getting())
        assertTrue("the bar follows the worker ($a -> ${SetupFlow.bar(row(j), j)})", SetupFlow.bar(row(j), j)!! > a)
    }

    @Test fun theOthersStillToComeAreCountedAndAWaitingOneIsAMovingBar() {
        choices["${ThirdPartyAddons.MANNERS.id}.core"] = true                                 // Manners installed from Add-ons too
        polestarDownloading(10_000_000)
        val g = ThirdPartyAddons.getting()!!
        assertEquals("Polestar 0.4.3.1", g.name)
        assertEquals(1, g.more)                                                              // Manners waits its turn on the worker
        assertTrue(row(ready.copy(addonsGet = g)).label.contains("Polestar 0.4.3.1 +1: "))
        // the running download comes first, whichever add-on it is
        ThirdPartyAddons.previewLive(ThirdPartyAddons.POLESTAR, "core", null)
        ThirdPartyAddons.previewLive(ThirdPartyAddons.MANNERS, "core", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.DOWNLOADING, "Downloading",
            50, 8_000_000, 16_270_902))
        val m = ThirdPartyAddons.getting()!!
        assertEquals("Manners 1.12.6", m.name)
        assertEquals("Add-ons: still downloading Manners 1.12.6 +1: 8 of 16 MB", row(ready.copy(addonsGet = m)).label)
        // none running, both waiting their turn: a moving bar
        ThirdPartyAddons.previewLive(ThirdPartyAddons.MANNERS, "core", null)
        val w = ThirdPartyAddons.getting()!!
        assertEquals(SetupFlow.AddonsGet.Kind.QUEUED, w.kind)
        val i = ready.copy(addonsGet = w)
        assertEquals("Add-ons: still to download Polestar 0.4.3.1 +1", row(i).label)
        assertEquals(SetupFlow.BAR_MOVING, SetupFlow.bar(row(i), i))
    }

    @Test fun completeOnlyWhenEveryWantedAddOnIsIn() {
        // nothing wanted beyond our set: the row as before, the tick
        ThirdPartyAddons.baseChoice = { null }
        assertNull(ThirdPartyAddons.getting())
        val r = row(ready.copy(addonsGet = ThirdPartyAddons.getting()))
        assertEquals("Add-ons: installed", r.label)
        assertEquals(SetupFlow.Mark.OK, r.mark)
        assertNull(SetupFlow.bar(r, ready))
        // our set in, Polestar wanted and not downloaded yet: not complete
        ThirdPartyAddons.baseChoice = { a -> if (a.id == ThirdPartyAddons.POLESTAR.id) true else null }
        val g = ThirdPartyAddons.getting()
        assertNotNull(g)
        assertEquals(SetupFlow.Mark.WAIT, row(ready.copy(addonsGet = g)).mark)
    }

    @Test fun waitingForWifiAndDownloadedRowsSayWhy() {
        ThirdPartyAddons.previewLive(ThirdPartyAddons.POLESTAR, "core", ThirdPartyAddons.Status(ThirdPartyAddons.Kind.WAITING_WIFI, "Waiting for Wi-Fi"))
        val i = ready.copy(addonsGet = ThirdPartyAddons.getting())
        assertEquals("Add-ons: Polestar 0.4.3.1 waits for Wi-Fi", row(i).label)
        assertNull("no bar while nothing moves", SetupFlow.bar(row(i), i))
        val d = ready.copy(addonsGet = SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.NEXT_START, "Polestar 0.4.3.1"))
        assertEquals("Add-ons: Polestar 0.4.3.1 goes in with Play", row(d).label)
        assertEquals(SetupFlow.Mark.WAIT, row(d).mark)
    }

    @Test fun aPackageUnpackingInTheBackgroundStepIsTheRowWithItsBar() {
        val i = ready.copy(dependencies = ThirdPartyAddons.backgroundLine(ThirdPartyAddons.installLine("Spoken Quests", 42)))
        val r = row(i)
        assertEquals("Installing add-ons: Spoken Quests 42%... Keep DS Forever open", r.label)
        assertEquals(SetupFlow.Mark.WAIT, r.mark)
        assertEquals(0.42f, SetupFlow.bar(r, i)!!, 0.001f)
    }

    @Test fun playsGatingIsUnchanged() {
        polestarDownloading(42_000_000)
        val i = ready.copy(addonsGet = ThirdPartyAddons.getting())
        assertEquals(SetupFlow.canPlay(ready), SetupFlow.canPlay(i))
        assertEquals(SetupFlow.checksPass(ready), SetupFlow.checksPass(i))
        assertEquals(SetupFlow.screen(ready).play, SetupFlow.screen(i).play)
    }

    @Test fun theSizeWords() {
        assertEquals("42 of 95 MB", SetupFlow.ofSize(42_000_000, 95_000_000))
        assertEquals("0.6 of 1.5 GB", SetupFlow.ofSize(600_000_000, 1_479_966_451))
        assertEquals("95 of 95 MB", SetupFlow.ofSize(99_000_000, 95_000_000))                // never past the size
    }

    @Test fun everyNewRowIsTranslated() {
        val rows = listOf(
            SetupFlow.addonsGetRow(SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, "Polestar 0.4.3.1", 42_000_000, 95_000_000), true),
            SetupFlow.addonsGetRow(SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, "Polestar 0.4.3.1", 42_000_000, 95_000_000), false),
            SetupFlow.addonsGetRow(SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, "Spoken Quests 2.5.0", 600_000_000, 1_479_966_451), true),
            SetupFlow.addonsGetRow(SetupFlow.AddonsGet(SetupFlow.AddonsGet.Kind.DOWNLOADING, "Spoken Quests 2.5.0", 600_000_000, 1_479_966_451), false),
        ) + SetupFlow.AddonsGet.Kind.values().filter { it != SetupFlow.AddonsGet.Kind.DOWNLOADING }.flatMap { k ->
            listOf(true, false).map { SetupFlow.addonsGetRow(SetupFlow.AddonsGet(k, "Manners 1.12.6", more = 2), it) }
        }
        for (l in listOf("es", "fr")) {
            val f = listOf(File("../companion/app/src/main/assets/companion/i18n/$l.json"), File("companion/app/src/main/assets/companion/i18n/$l.json"))
                .first { it.canRead() }
            Tr.load(l, f.readText())
            for (r in rows) {
                val t = Tr.t(r, l)
                assertTrue("$l: \"$r\" is translated ($t)", t != r && !t.startsWith("Add-ons: "))
                assertTrue("$l: the name kept ($t)", t.contains("Polestar 0.4.3.1") || t.contains("Spoken Quests 2.5.0") || t.contains("Manners 1.12.6 +2"))
            }
        }
    }
}

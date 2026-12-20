package com.jrees.wowcompanion

import android.content.SharedPreferences
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * THE OWNER'S PICKS 12-19 "Logging: 56 + 722" AND ISSUE 56's "Turn it on once":
 * - issue 56: the report's key lines prove what the launch engaged (every choice of the vcap part, the launch's memory lines), the game's
 *   own swap on the 5 s line, a jump of our own memory walks the owners at once;
 * - issue 56: the Video memory cap back on once on the 12 GB Thors, a later Off kept;
 * - issue 722: the stall lines past the first 20 kept in a ring of the newest 40 (long ones written at once), the last 5 minutes in the
 *   report; the re-login file no longer written and deleted every ~5 s while the add-ons' documents flow in a silent world.
 */
class Logging1219Test {
    private val src = listOf("../companion/app/src/main/java/com/jrees/wowcompanion", "companion/app/src/main/java/com/jrees/wowcompanion")
        .map { File(it) }.first { it.isDirectory }

    @After fun reset() { Settings.startForTest(null) }

    // ---------------------------------------------------------------- issue 56: the key lines

    private val sample = "11-19 08:04:47 pss 1085 MB (java 31, native 907, gfx 40, code 19, stk 1, oth 40, sys 12; swp 13) heap 180/200 MB | " +
        "game 4120 MB (13, rss), free 216 MB, swap 109/4096 MB, game swap 1830 MB | kit 6, scenes 41 | room map, game up, " +
        "vcap 3072, vbud 3072, dx8, kill, light8 on | low 180 MB, jheap 31/512 MB, gpu 880 MB, lmk fr 310 fc 1800 sh 120 sf 109"

    @Test fun theShortLineKeepsEveryLaunchChoiceAndTheGamesSwap() {
        val s = MemWatch.shortLine(sample)!!
        assertEquals("08:04:47 pss 1085 (j 31 n 907 gx 40 sw 13) game 4120 free 216 low 180 gpu 880 gsw 1830 vcap 3072 vbud 3072 dx8 kill " +
            "lmk fr 310 fc 1800 sh 120 sf 109 | scenes 41 kit 6", s)
        assertTrue(s.length < 230)
        // the cap off says so (591 / 594 had no vcap token at all)
        assertTrue(MemWatch.shortLine(sample.replace("vcap 3072, vbud 3072, dx8, kill", "vcap off"))!!.contains(" vcap off lmk"))
        assertTrue(MemWatch.shortLine(sample.replace("vcap 3072, vbud 3072, dx8, kill", "vcap 4096, swap"))!!.contains(" vcap 4096 swap lmk"))
        // GameVideoMemory's own words are what the line carries
        assertEquals("vcap 3072, vbud 3072, dx8, swap, kill", GameVideoMemory.short(3072, true, 3072, true, true, true))
        assertEquals("vcap off", GameVideoMemory.short(3072, false, null, false, true, true))
    }

    @Test fun theLaunchesMemoryLinesAreKeyLinesOfTheirOwn() {
        val launch = listOf(
            "launch: video memory cap 3072 MB (11265 MB RAM), BCn native (emulation none)",
            "launch: swap at Play: 3432 of 4096 MB used: tight (other apps hold it), the 8 GB protections for this launch (budget cap, Light 8)",
            "launch: low-memory kill 12 min ago: tight, the 8 GB protections for this launch only (budget cap, Light 8)",
            "launch: video memory budget cap 3072 MB (WRAPPER_VMEM_MAX_SIZE=3072, VK_EXT_memory_budget hidden; 11265 MB RAM, X; 12 GB class)")
        for (l in launch) { assertTrue(l, MemWatch.isLaunch(l)); assertTrue(MemWatch.isEvent(l)) }
        assertFalse(MemWatch.isLaunch("launch: compress idle memory on (Wine helpers)"))
        val lines = launch.mapIndexed { i, l -> "11-19 08:00:0$i $l" } +
            (0 until 10).map { "11-19 08:1$it:00 trim from Android: running-low: let go safepath 12 MB" } +
            (0 until 4).map { "11-19 08:20:0$it " + sample.substring(15) }
        val k = MemWatch.keyLines(lines)
        // the four launch lines stay beside six trims and three samples: the trims never push them out
        assertEquals(4, k.count { MemWatch.isLaunch(it.substring(9)) })
        assertEquals(6, k.count { it.substring(9).startsWith("trim from Android") })
        assertEquals(3, k.count { it.substring(9).startsWith("pss ") })
        assertTrue(k.first().startsWith("08:00:00 launch: video memory cap 3072"))
        val record = listOf("DS Forever: how the last run ended", "", ReportUpload.MEMORY_MARK) + lines + listOf("", "---------- Trace ----------")
        val d = StartupDiag.memKeyLines(record.joinToString("\n"), null)
        assertTrue(d.any { it.startsWith("Mem event: 08:00:03 launch: video memory budget cap 3072 MB") })
        // a killed run's record keeps the launch lines before its last lines too
        val hist = (launch.mapIndexed { i, l -> "11-19 08:00:0$i $l" } + (0 until 100).map { "11-19 08:2${it / 60}:${"%02d".format(it % 60)} " +
            sample.substring(15) }).joinToString("\n")
        val w = MemWatch.withEvents(hist, java.text.SimpleDateFormat("yyyy MM-dd HH:mm:ss", java.util.Locale.US)
            .parse("${java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)} 11-19 08:59:00")!!.time)
        assertEquals(4, w.count { it.length > 15 && MemWatch.isLaunch(it.substring(15)) })
    }

    @Test fun aJumpOfOurOwnMemoryWalksTheOwnersAtOnceAtMostOnceAMinute() {
        assertEquals("spike: native 210 -> 907 MB", MemWatch.spikeWhy(700, 800, 210, 907, 0L, 1_000L))
        assertEquals("spike: pss 400 -> 1085 MB, native 210 -> 907 MB", MemWatch.spikeWhy(400, 1085, 210, 907, 0L, 1_000L))
        assertNull(MemWatch.spikeWhy(400, 640, 210, 450, 0L, 1_000L))                       // under 250 MB each
        assertNull(MemWatch.spikeWhy(0, 1085, -1, 907, 0L, 1_000L))                         // the first line: nothing to compare
        assertNull(MemWatch.spikeWhy(400, 1085, 210, 907, 100_000L, 150_000L))              // 50 s after the last one
        assertTrue(MemWatch.spikeWhy(400, 1085, 210, 907, 100_000L, 160_000L) != null)
        val mem = File(src, "MemWatch.kt").readText()
        assertTrue(mem.contains("spikeWhy(pss0, lastPssMb, native0, lastNativeMb, spikeAt, now)?.let { spikeAt = now; ownersLine(\"\$it, room \$room\") }"))
    }

    @Test fun theGamesSwapComesFromItsStatusFiles() {
        assertEquals(1830L * 1024, MemWatch.vmSwapKb(listOf("Name:\twine", "VmRSS:\t 100 kB", "VmSwap:\t 1873920 kB")))
        assertNull(MemWatch.vmSwapKb(listOf("Name:\twine")))
        assertEquals(", game swap 1830 MB", MemWatch.gameSwapPart(1830L * 1024))
        assertEquals("", MemWatch.gameSwapPart(null))
        val mem = File(src, "MemWatch.kt").readText()
        assertTrue(mem.contains("return \"\$game, \$free, \$swap\" + gameSwapPart(runCatching { gameSwapKb() }.getOrNull())"))
        // a pid that became another uid's is skipped
        assertTrue(mem.contains("if (st.firstOrNull { it.startsWith(\"Uid:\") }?.split(SPACES)?.getOrNull(1)?.toIntOrNull() != uid) continue"))
    }

    // ---------------------------------------------------------------- issue 56: "Turn it on once"

    @Test fun theVideoMemoryCapComesBackOnOnceOnTwelveGbThors() {
        val p = Prefs(); Settings.startForTest(p)
        Settings.vramCap = false
        val line = Settings.vramCapOnce(11265, false, "AYN Odin2 Portal Pro")
        assertTrue(line!!.startsWith("Video memory cap: switched back on once"))
        assertTrue(Settings.vramCap)
        // the player turns it off again: it stays off at every later start
        Settings.vramCap = false
        assertNull(Settings.vramCapOnce(11265, false, "AYN Odin2 Portal Pro"))
        assertFalse(Settings.vramCap)
        // already on (or never touched): nothing to log, the mark set
        val q = Prefs(); Settings.startForTest(q)
        assertNull(Settings.vramCapOnce(11265, false, "AYN Odin2 Portal Pro"))
        assertTrue(Settings.vramCap)
        Settings.vramCap = false
        assertNull(Settings.vramCapOnce(11265, false, "AYN Odin2 Portal Pro"))
        assertFalse(Settings.vramCap)
    }

    @Test fun eightAndSixteenGbThorsAndOtherDevicesAreUntouched() {
        for ((mb, name) in listOf(7191L to "AYN Odin2 Portal", 15255L to "AYN Odin2 Portal Max", 11265L to "Retroid Pocket 5")) {
            val p = Prefs(); Settings.startForTest(p)
            Settings.vramCap = false
            assertNull(Settings.vramCapOnce(mb, false, name))
            assertFalse("$mb $name", Settings.vramCap)
        }
        // the Lite is the 8 GB class whatever its count
        val p = Prefs(); Settings.startForTest(p); Settings.vramCap = false
        assertNull(Settings.vramCapOnce(11265, true, "AYN Odin2 Portal")); assertFalse(Settings.vramCap)
        // an unknown RAM: nothing yet, no mark - the next start decides
        val q = Prefs(); Settings.startForTest(q); Settings.vramCap = false
        assertNull(Settings.vramCapOnce(0, false, "AYN Odin2 Portal Pro")); assertFalse(Settings.vramCap)
        assertTrue(Settings.vramCapOnce(11265, false, "AYN Odin2 Portal Pro") != null); assertTrue(Settings.vramCap)
        // run at the app's settings start, logged once
        val s = File(src, "Settings.kt").readText()
        assertTrue(s.contains("vramCapOnce(DeviceTier.totalMb, DeviceTier.isLite(), \"\${android.os.Build.MANUFACTURER} \${android.os.Build.MODEL}\")"))
        assertTrue(s.contains("GameVideoMemory.isThor(deviceName) && GameVideoMemory.twelveGbClass(totalMb, lite, deviceName)"))
        // review: the diag log opened for the line (the first init after an update can come before CompanionHost opens it)
        assertTrue(s.contains("runCatching { DiagLog.init(c); DiagLog.event(\"settings\", l) }"))
    }

    // ---------------------------------------------------------------- issue 722: the stall lines and the last 5 minutes

    @Test fun theFirstTwentyLinesThenTheNewestFortyAndEveryLongStall() {
        val k = NetStall.Keeper()
        val now = (1..78).filter { k.offer("stall $it", if (it == 50) 29 else 4) }
        assertEquals((1..20).toList() + 50, now)                                     // the first 20 and the 29 s one, as they came
        val w = k.waiting()
        assertEquals(40, w.size)
        assertEquals("stall 78", w.last())                                            // the freeze's own stalls are there
        assertEquals("stall 38", w.first())
        assertEquals(17, k.dropped)                                                   // 21..37 (not 50) were dropped
        assertEquals(w, k.drain()); assertTrue(k.waiting().isEmpty())
        k.reset(); assertTrue(k.offer("again", 3))
    }

    @Test fun theStallLineSaysWhenItStarted() {
        var t = 1_766_000_000_000L
        val tr = NetStall.Tracker({ t }) { "wifi -9 dBm" to "100 wifi" }
        tr.feed(5_000, 100, true)
        for (i in 0 until 5) { tr.feed(0, 0, true); t += 1000 }
        val s = tr.feed(5_000, 100, true)!!
        assertEquals(1_766_000_000_000L, s.startMs)
        val hm = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(1_766_000_000_000L))
        assertTrue(NetStall.line(s, "100 wifi", "game latency ?", 1, 5).startsWith("net stall from $hm: nothing received for 5 s"))
        assertEquals("", NetStall.startWords(0L))
    }

    @Test fun theReportSaysTheLastFiveMinutes() {
        val r = NetStall.Recent()
        assertEquals("no traffic read in the last 5 min", r.words(1_000))
        for (s in 0 until 400) r.add(1_000L + s, if (s % 2 == 0) 0 else 3_000, 30, true)   // every other second quiet
        // the newest 300 s: 150 quiet; the last minute: 30 loud seconds of 3000 B, 60 x 30 B sent
        assertEquals("in the last 5 min 150 s quiet in the world; the last minute rx 87.9 KB, tx 1.8 KB", r.words(1_399))
        // out of the world, quiet is not counted
        val o = NetStall.Recent(); for (s in 0 until 10) o.add(2_000L + s, 0, 0, false)
        assertEquals("in the last 5 min 0 s quiet in the world; the last minute rx 0 B, tx 0 B", o.words(2_009))
        val ns = File(src, "NetStall.kt").readText()
        assertTrue(ns.contains("synchronized(recent) { recent.add(atS, rx, tx, inWorld) }"))
        assertTrue(ns.contains("if (!synchronized(keeper) { keeper.offer(l, s.seconds) }) return"))
        assertTrue(ns.contains("fun runEnds() = onWorker { tracker.end()?.let { said(it) }; flush() }"))
        assertFalse(ns.contains("MAX_LINES"))
    }

    // ---------------------------------------------------------------- issue 722: no re-login file loop while the documents flow

    /** NativeLogin.worldTraffic's own steps around [NativeLogin.TrafficRearm], with worldSeen's "the world is back" (the old loop) */
    private class Timeline {
        var quietFor = 0; var quiet = false; var outOfWorld = false; var docAt = 0L
        var writes = 0; var deletes = 0
        fun second(rx: Long, now: Long) {
            if (rx < 200) { quietFor++; if (NativeLogin.TrafficRearm.due(quietFor, quiet, docAt, now)) { quiet = true; outOfWorld = true; writes++ } }
            else { quietFor = 0; if (rx >= 1_000) quiet = false }
        }
        fun doc(now: Long) { docAt = now; if (outOfWorld) { outOfWorld = false; quietFor = 0; quiet = false; deletes++ } }
        fun bye() { if (!outOfWorld) { outOfWorld = true; writes++ } }
    }

    @Test fun aSilentWorldWithTheDocumentsFlowingWritesNothing() {
        val t = Timeline()
        var now = 1_000_000L
        for (s in 0 until 600) {                          // 10 minutes of a silent server, the add-ons' documents every 2 s
            t.second(if (s % 40 < 30) 50 else 3_000, now)
            if (s % 2 == 0) t.doc(now)
            now += 1000
        }
        assertEquals(0, t.writes); assertEquals(0, t.deletes)
        // a real disconnect: the traffic AND the documents stop: one write, 5 s after the documents stopped
        val stopAt = now
        for (s in 0 until 20) { t.second(0, now); now += 1000 }
        assertEquals(1, t.writes)
        assertTrue(now - stopAt >= NativeLogin.TrafficRearm.DOCS_QUIET_MS)
        // the logout word still writes at once (from the world)
        val b = Timeline(); b.doc(now); b.bye(); assertEquals(1, b.writes)
    }

    @Test fun theOldRuleLoopedEveryFiveSeconds() {
        // the same timeline with no document test (docAt never set): the 1.0.61 loop the report showed, a write and a delete ~every 5 s
        var writes = 0; var quietFor = 0; var quiet = false; var out = false
        for (s in 0 until 60) {
            quietFor++
            if (NativeLogin.TrafficRearm.due(quietFor, quiet, 0L, 1_000_000L + s * 1000L)) { quiet = true; out = true; writes++ }
            if (s % 2 == 0 && out) { out = false; quietFor = 0; quiet = false }
        }
        assertTrue(writes >= 8)
        val login = File(src, "NativeLogin.kt").readText()
        assertTrue(login.contains("if (TrafficRearm.due(quietFor, quiet, docAt, System.currentTimeMillis())) { quiet = true; rearm(\"the world's traffic stopped\") }"))
        assertTrue(login.contains("docAt = now"))
    }

    private class Prefs(val m: HashMap<String, Any?> = HashMap()) : SharedPreferences {
        override fun getAll(): MutableMap<String, *> = m
        override fun getString(k: String?, d: String?) = m[k] as? String ?: d
        @Suppress("UNCHECKED_CAST")
        override fun getStringSet(k: String?, d: MutableSet<String>?) = m[k] as? MutableSet<String> ?: d
        override fun getInt(k: String?, d: Int) = m[k] as? Int ?: d
        override fun getLong(k: String?, d: Long) = m[k] as? Long ?: d
        override fun getFloat(k: String?, d: Float) = m[k] as? Float ?: d
        override fun getBoolean(k: String?, d: Boolean) = m[k] as? Boolean ?: d
        override fun contains(k: String?) = m.containsKey(k)
        override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
        override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
            val put = HashMap<String, Any?>(); val gone = HashSet<String>()
            override fun putString(k: String, v: String?) = apply { put[k] = v }
            override fun putStringSet(k: String, v: MutableSet<String>?) = apply { put[k] = v }
            override fun putInt(k: String, v: Int) = apply { put[k] = v }
            override fun putLong(k: String, v: Long) = apply { put[k] = v }
            override fun putFloat(k: String, v: Float) = apply { put[k] = v }
            override fun putBoolean(k: String, v: Boolean) = apply { put[k] = v }
            override fun remove(k: String) = apply { gone.add(k) }
            override fun clear() = apply { gone.addAll(m.keys) }
            override fun commit(): Boolean { apply(); return true }
            override fun apply() { for (k in gone) m.remove(k); m.putAll(put) }
        }
    }
}

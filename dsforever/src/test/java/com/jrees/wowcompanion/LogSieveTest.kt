package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** issue #9 (1.0.8 "crashing on launch"): a report full of expected misses and nothing about the crash. Off-device. */
class LogSieveTest {
    private fun l(t: String, pid: Int, lvl: Char, tag: String, msg: String) = "10-16 $t  $pid  $pid $lvl $tag: $msg"

    private val raw = buildList {
        add(l("01:10:00.000", 1000, 'I', "WCSETUP", "launcher: Play pressed"))
        add(l("01:10:01.000", 1000, 'E', "AndroidRuntime", "FATAL EXCEPTION: main"))                  // a previous DS Forever process
        add(l("01:10:02.000", 2000, 'E', "", "E: Guest program terminated with status: 3"))             // the launcher's ReleaseTree line
        add(l("01:10:02.500", 2000, 'I', "", "I: Env Vars (Container Base): x"))                       // ordinary launcher chatter
        for (i in 0 until 500) add(l("01:11:%02d.%03d".format(i / 10 % 60, i), 2000, 'W', "WCCASC", "open failed: /storage/x/data/$i (errno 2)"))
        for (i in 0 until 200) add(l("01:12:%02d.%03d".format(i / 10 % 60, i), 2000, 'I', "WCHARVEST", "cdn archives: fetched k$i (3323 bytes)"))
        add(l("01:13:00.000", 2000, 'I', "WCINTERIORS", "baked b1 in 900 ms"))
        add(l("01:13:01.000", 2000, 'I', "ActivityManager", "unrelated"))
        add(l("01:13:02.000", 2000, 'I', "WCCHAT", "Jaina: hi"))
    }

    @Test fun theNoiseIsSummarisedAndTheCrashSurvivesLast() {
        val s = LogSieve.sieve(raw)
        assertTrue(s.contains("500 x CascLib's expected misses"))
        assertTrue(s.contains("200 x game files fetched from the CDN"))
        assertEquals(LogSieve.SAMPLES * 2 * 2, s.lines().count { it.startsWith("  10-16") })    // 3 first + 3 last of each kind
        assertTrue(s.contains("… 494 more"))
        val crashAt = s.indexOf("FATAL EXCEPTION")
        val statusAt = s.indexOf("Guest program terminated with status: 3")
        assertTrue(crashAt > s.indexOf("===== errors, crashes, exits, setup and sign-in ====="))
        assertTrue(statusAt > crashAt)
        assertTrue(s.indexOf("baked b1") in 0 until s.indexOf("===== repeated lines"))                // ordinary lines first
        assertTrue(s.contains("Env Vars (Container Base)"))                                             // the launcher's own lines kept
        assertFalse(s.contains("unrelated")); assertFalse(s.contains("Jaina: hi"))                            // foreign tags, chat
        assertTrue(s.indexOf("launcher: Play pressed") > s.indexOf("===== errors"))                    // setup is important
    }

    /** issue 56, the 1690 review (2026-12-22): on the Thor Android's killer can take the game's front place a hundred times in a storm, four lines each:
     *  they have their own small part, so the setup, the errors and the memory samples stay */
    @Test fun aStormOfLostTopsLeavesTheErrorsAndTheSamples() {
        val storm = (0 until 100).flatMap { n -> listOf("the top went at $n.1 (gameOn 1 running 1 hidden 0)", "DS Forever's rank 0 -> 50 at $n.1",
            "rank 50: the game's task to the front asked from the watch at $n.2 (7 in the last minute)", "DS Forever's rank 50 -> 0 at $n.3") }
            .mapIndexed { i, m -> l("02:10:%02d.%03d".format(i / 10, i % 10 * 100), 2000, 'I', "WCMEM", "keep top: $m") }
        val setup = (0 until 120).map { l("02:00:%02d.%03d".format(it / 10, it % 10 * 100), 2000, 'I', "WCSETUP", "step $it") }
        val mem = (0 until 20).map { l("02:09:%02d.000".format(it), 2000, 'I', "WCMEM", "pss ${4000 + it} MB (java 60)") }
        val s = LogSieve.sieve(setup + mem + storm + l("02:11:00.000", 2000, 'E', "WCMEM", "keep top: the watch ended by an error"))
        assertEquals("every setup line", 120, s.lines().count { "WCSETUP: step" in it })
        assertEquals("every memory sample", 20, s.lines().count { "WCMEM: pss " in it })
        assertEquals("the newest of the storm", LogSieve.MAX_TOP, s.lines().count { " I WCMEM: keep top: " in it })
        assertTrue(s.contains("rank 50 -> 0 at 99.3")); assertTrue(s.contains("[${400 - LogSieve.MAX_TOP} older ones cut]"))
        assertTrue("an error of the watch is an error", s.indexOf("the watch ended by an error") > s.indexOf("===== errors"))
    }

    @Test fun parsesAnEmptyTag() {
        val p = LogSieve.parse(l("01:10:02.000", 2000, 'E', "", "E: Guest program terminated with status: 3"))!!
        assertEquals("", p.tag); assertTrue(LogSieve.releaseTree(p)); assertTrue(LogSieve.important(p))
    }

    @Test fun theGameCrashHeadOnly() {
        val text = (1..200).joinToString("\n") { "line $it" }
        val h = LogSieve.gameCrashHead(text, maxLines = 5)
        assertTrue(h.startsWith("line 1\n")); assertTrue(h.contains("line 5")); assertFalse(h.contains("line 6"))
        assertTrue(h.endsWith("[the rest of the game's report is left out]"))
    }
    /** #153 (1.0.37): the freeze reports' 12 key lines (the report worker: Description, "main", the first frames) held only the lock's
     *  own frames; in short the callers in our code come first */
    @Test fun anAnrsMainThreadInShortNamesOurCallers() {
        val main = listOf(
            "\"main\" prio=5 tid=1 Waiting",
            "  | group=\"main\" sCount=1 ucsCount=0 flags=1 obj=0x72a0 self=0xb4",
            "  at jdk.internal.misc.Unsafe.park(Native method)",
            "  - waiting on an unknown object",
            "  at java.util.concurrent.locks.LockSupport.park(LockSupport.java:194)",
            "  at java.util.concurrent.locks.AbstractQueuedSynchronizer.parkAndCheckInterrupt(AbstractQueuedSynchronizer.java:885)",
            "  at java.util.concurrent.locks.AbstractQueuedSynchronizer.acquireQueued(AbstractQueuedSynchronizer.java:917)",
            "  at java.util.concurrent.locks.AbstractQueuedSynchronizer.acquire(AbstractQueuedSynchronizer.java:1240)",
            "  at java.util.concurrent.locks.ReentrantLock.lock(ReentrantLock.java:267)",
            "  at com.winlator.xserver.XServer\$MultiXLock.<init>(SourceFile:153)",
            "  at com.winlator.xserver.XServer\$MultiXLock.<init>(SourceFile:0)",
            "  at com.winlator.xserver.XServer.lock(SourceFile:169)",
            "  at com.winlator.xserver.XServer.injectPointerMove(SourceFile:185)",
            "  at com.winlator.widget.TouchpadView.handleTouchscreenEvent(SourceFile:403)",
            "  at com.winlator.widget.TouchpadView.onTouchEventTimed(SourceFile:380)",
            "  at com.winlator.widget.TouchpadView.onTouchEvent(SourceFile:361)",
            "  at android.view.View.dispatchTouchEvent(View.java:15024)",
            "  at android.view.ViewGroup.dispatchTransformedTouchEvent(ViewGroup.java:3115)",
            "  at android.view.ViewGroup.dispatchTouchEvent(ViewGroup.java:2788)",
            "  at com.jrees.wowcompanion.CompanionHost\$\$ExternalSyntheticLambda467.run(SourceFile:0)",
            "  at android.os.Looper.loop(Looper.java:288)",
            "  at android.app.ActivityThread.main(ActivityThread.java:7918)")
        val short = LogSieve.compactFrames(main)
        // the report worker's key lines: the "main" header and the "at " / "- " / "native:" lines, 11 after the Description
        val keys = short.map { it.trim() }.filter { Regex("""^"main"|^native: #\d+|^at |^- (waiting|locked|sleeping)""").containsMatchIn(it) }.take(11)
        assertTrue(keys.joinToString(" / "), keys.any { it.contains("TouchpadView.handleTouchscreenEvent") })
        assertTrue(keys.any { it.contains("XServer.injectPointerMove") })
        assertEquals("at jdk.internal.misc.Unsafe.park(Native method)", keys[1])          // what it is blocked in stays first
        assertTrue(short.contains("  at ... (5 runtime frames)"))
        assertEquals(1, short.count { it.contains("XServer\$MultiXLock.<init>") })          // R8's repeat goes
        assertFalse(short.any { it.contains("ExternalSyntheticLambda") })
        assertTrue(short.contains("  | group=\"main\" sCount=1 ucsCount=0 flags=1 obj=0x72a0 self=0xb4"))
        // in the record: the short main thread first, the full one at the end, one "main" header
        val rec = "DS Forever: how the last run ended\n---------- Trace ----------\n" + main.joinToString("\n") +
            "\n\n\"Binder:1_1\" prio=5 tid=9 Native\n  at a.b(C.kt:1)\n"
        val t = LogSieve.traceFirst(rec)
        assertEquals(1, Regex("\"main\" prio=5").findAll(t).count())
        assertTrue(t.indexOf("at ... (5 runtime frames)") < t.indexOf("[the rest of the trace]"))
        assertTrue(t.indexOf("[the main thread in full]") > t.indexOf("\"Binder:1_1\""))
        assertTrue(t.substring(t.indexOf("[the main thread in full]")).contains("AbstractQueuedSynchronizer.acquireQueued"))
        // native frames: the first two, then one line
        val nat = listOf("\"main\" prio=5 tid=1 Native") + (0..9).map { "  native: #%02d pc 000a6c2c  /system/lib64/libc.so (f$it+12)".format(it) } +
            listOf("  at com.winlator.renderer.VulkanRenderer.nativeSetFrameGenerationShaders(Native method)")
        val ns = LogSieve.compactFrames(nat)
        assertEquals(listOf(nat[0], nat[1], nat[2], "  native: #02-#09 (8 more native frames)", nat.last()), ns)
    }
    /** issue 709: the blocked actions and our Lua errors (W level) are important: never trimmed with the ordinary lines */
    @Test fun blockedActionsAndLuaErrorsAreImportant() {
        val lines = buildList {
            add(l("02:00:00.000", 3000, 'W', "WCBLOCK", "WowCompanionInteract blocked: RollOnLoot() (n 1)"))
            add(l("02:00:01.000", 3000, 'W', "WCLUAERR", "Blizzard_GroupLoot: x.lua:1: bad (1 this load)"))
            for (i in 0 until LogSieve.MAX_ORDINARY + 50) add(l("02:01:%02d.%03d".format(i / 10 % 60, i % 1000), 3000, 'I', "WCROLL", "roll $i start"))
        }
        val s = LogSieve.sieve(lines)
        val head = s.indexOf("===== errors, crashes, exits, setup and sign-in =====")
        assertTrue(head > 0)
        assertTrue(s.indexOf("RollOnLoot()") > head)
        assertTrue(s.indexOf("Blizzard_GroupLoot") > head)
        assertTrue(s.contains("[50 older lines cut]"))                     // the roll lines are ordinary: the newest kept
    }
    /** a player's report on 1.0.59 (bar stuck in its In combat layout, recorded in detail): the memory watch's pss line every 5 s
     *  filled the uploaded logs.txt and not one pad / bar / recording line was left. WCMEM keeps its newest [LogSieve.MAX_MEM] in its own
     *  part; its avc refusals are summarised; its kill / warning lines stay important; the pad lines survive near the end */
    @Test fun theMemoryWatchHasAShareNotTheWholeUpload() {
        val pss = "pss 377 MB (java 47, native 182, gfx 99, code 24, stk 2, oth 12, sys 11; swp 11) heap 109/478 MB | game 2031 MB (12, rss), " +
            "free 7018 MB, swap 2334/4096 MB | kit 25, plans 0, djportraits 0, worldroom 0, lmk fr 1239 fc 5642 sh 20 sf 2344, own rss 423 MB"
        val lines = buildList {
            add(l("22:58:58.000", 4000, 'I', "WCSETUP", "settings backup: kept WowCompanionSpellsDB (475 settings)"))
            for (i in 0 until 160) {
                val t = "%02d:%02d:%02d.%03d".format(23, i * 5 / 60 % 60, i * 5 % 60, i)
                add(l(t, 4000, 'I', "WCMEM", "$pss #$i"))
                if (i % 12 == 0) add(l(t, 4000, 'I', "WCMEM", "pageout (game, world-critical, $i): rss anon 1780 -> 1608 MB"))
                if (i % 20 == 0) add(l(t, 4000, 'I', "WCMEM", "type=1400 audit(0.0:$i): avc: denied { read } for name=\"page_alloc\" dev=\"sysfs\""))
                if (i % 4 == 0) add(l(t, 4000, 'I', "WCPAD", "faceswap attack-end $i"))
                if (i % 4 == 2) add(l(t, 4000, 'I', "WCLOG", "dpad draw: fight=false $i"))
            }
            add(l("23:14:00.000", 4000, 'W', "WCMEM", "main thread stalled 2400 ms"))
            add(l("23:14:01.000", 4000, 'I', "WCMEM", "kill logging: the game was killed by lmkd (adj 0)"))
            // review: a one-off WCMEM line from the session's start (the launch settings) is not a repeating line: important, kept
            add(0, l("22:58:57.000", 4000, 'I', "WCMEM", "launch: video memory cap 1536 MB (12 GB device)"))
        }
        val s = LogSieve.sieve(lines)
        val pssKept = s.lines().count { it.contains("I WCMEM: pss ") }
        val memKept = s.lines().count { it.contains(" WCMEM: ") && !it.startsWith("  ") }
        assertTrue("WCMEM capped: $memKept", memKept <= LogSieve.MAX_MEM + 3)          // + the stall, the kill and the launch line (important)
        assertTrue(pssKept in 1..LogSieve.MAX_MEM)
        assertTrue(s.contains("WCMEM: $pss #159"))                                            // the newest kept
        assertFalse(s.contains("WCMEM: $pss #0\n"))                                           // the oldest cut
        val memHead = s.indexOf("===== memory watch (its repeating lines), the newest ${LogSieve.MAX_MEM} =====")
        val impHead = s.indexOf("===== errors, crashes, exits, setup and sign-in =====")
        assertTrue(memHead in 0 until impHead)
        assertTrue(s.contains("older ones cut]"))
        assertTrue(s.contains("8 x Android refusing the memory watch's reads (avc denied)"))
        assertTrue(s.indexOf("main thread stalled") > impHead)                             // W level: important as before
        assertTrue(s.indexOf("was killed by lmkd") > impHead)                              // a kill: important as before
        assertTrue(s.indexOf("settings backup") > impHead)
        assertTrue(s.indexOf("launch: video memory cap") > impHead)                        // a one-off WCMEM line: important, not capped
        // every pad / bar line kept (ordinary), and with the memory part and the important part the newest of them sit within the
        // report worker's ~65 KB comment cut, counted from the end
        assertEquals(40, s.lines().count { it.contains("WCPAD: faceswap") })
        assertEquals(40, s.lines().count { it.contains("WCLOG: dpad draw") })
        val tail = s.takeLast(65_000)
        assertTrue(tail.contains("faceswap attack-end 156")); assertTrue(tail.contains("dpad draw: fight=false 158"))
        // under the old rule (WCMEM important, never trimmed) the pss lines alone were bigger than this whole upload
        assertTrue(s.length < 160 * pss.length)
    }
}

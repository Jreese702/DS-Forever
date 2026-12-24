package com.jrees.wowcompanion

import java.io.File
import java.nio.file.Files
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

/**
 * ISSUE 753, the workaround (the owner's pick: "Only after it crashes"): two game ends in a row on Android's file handle check, before the
 * world and not closed by DS Forever, turn it on; it stays on until the system build changes; nobody else's game start gets the variable
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FileCheckGuardTest {
    private val t0 = 1_000_000_000_000L
    private val ctx get() = RuntimeEnvironment.getApplication()
    private var build = "maker/thor/thor:13/A/492:user/release-keys"
    private var n = 0

    @Before fun up() {
        DiagLog.useDir(Files.createTempDirectory("diag").toFile())
        clear(); GuestOutput.started()
        FileCheckGuard.fingerprint = { build }
        restartApp()
    }
    @After fun down() {
        GameLife.endLog = { ShaderCache.logcatNearEnd(it) }
        clear(); FileCheckGuard.fingerprint = { android.os.Build.FINGERPRINT ?: "unknown" }
        restartApp()
        field(LastRun::class.java, "prefs").set(LastRun, null)
        field(FileCheckGuard::class.java, "prefs").set(FileCheckGuard, null)
    }

    private fun clear() { for (p in listOf("dsf_last_run", FileCheckGuard.PREFS)) ctx.getSharedPreferences(p, 0).edit().clear().commit() }
    private fun field(c: Class<*>, f: String) = c.getDeclaredField(f).apply { isAccessible = true }
    /** DS Forever's own restart: only what the preference file kept is known */
    private fun restartApp() {
        for ((f, v) in listOf("prefs" to null, "state" to FileCheckGuard.State(), "ranWith" to null)) field(FileCheckGuard::class.java, f).set(FileCheckGuard, v)
        FileCheckGuard.init(ctx)
        field(LastRun::class.java, "prefs").set(LastRun, null); LastRun.init(ctx)
    }

    /** a fresh fatal line of the check (each crash has its own time and process) */
    private fun fdsan(): String { n++; return "12-23 10:%02d:55.492 %d 17028 F libc    : fdsan: attempted to close file descriptor 596, expected to be unowned, actually owned by FILE* 0x7739d50578".format(n % 60, 16960 + n) }
    private val abort get() = "12-23 10:27:55.600 16960 17028 F libc    : Fatal signal 11 (SIGSEGV), code -1 (SI_QUEUE) in tid 17028, pid 16960"

    /** one game as the launcher runs it; returns the variable its start got (null = none) */
    private fun game(vararg lines: String, status: Int = 0, world: Boolean = false, closer: String? = null): String? {
        val env = FileCheckGuard.launchEnv(ctx)
        GameLife.started(t0)
        if (world) GameLife.inWorld(t0 + 15_000)
        GameLife.closer = closer
        GameLife.endLog = { lines.toList() }
        GameLife.ended(status, t0 + 21_000)
        return env
    }
    private val next get() = FileCheckGuard.launchEnv(ctx)

    @Test fun twoInARowTurnItOn() {
        assertNull(game(fdsan())); assertNull("one is not enough", next)
        assertNull("the second start is still untouched", game(fdsan()))
        assertEquals("1", next)
        restartApp(); assertEquals("kept over DS Forever's restart", "1", next)
    }

    @Test fun theCountIsKeptOverDsForeversRestart() {
        game(fdsan()); restartApp(); game(fdsan()); restartApp()
        assertEquals("1", next)
    }

    @Test fun anythingElseBetweenStartsAgain() {
        val between = listOf<() -> Unit>({ game(abort) }, { game(status = 139) }, { game() }, { game(status = 3) }, { game(status = 137) },
            { game(world = true) }, { game(fdsan(), world = true) }, { game(closer = "Exit game from the menu", status = 137) })
        for ((i, b) in between.withIndex()) {
            game(fdsan()); b(); game(fdsan())
            assertNull("case $i", next)
            game()                                                      // the count empty again for the next case
        }
    }

    @Test fun theWorldReachedClearsTheCountEvenWithoutAnEnd() {
        game(fdsan())
        FileCheckGuard.launchEnv(ctx); GameLife.started(t0); GameLife.inWorld(t0 + 15_000); restartApp()   // DS Forever killed in the world
        game(fdsan()); assertNull(next)
    }

    @Test fun onlyThisCrashCounts() {
        repeat(4) { game(abort) }; assertNull("other crashes", next)
        repeat(4) { game(status = 134) }; assertNull("an abort with no word of the check", next)
        repeat(4) { game(fdsan(), world = true) }; assertNull("after the world", next)
        repeat(4) { game(fdsan(), closer = "Restart the game") }; assertNull("closed by DS Forever", next)
        repeat(4) { game(fdsan().replace(" F libc", " W libc")) }; assertNull("only a warning", next)
        repeat(4) { game() }; assertNull("closed normally", next)
        val one = fdsan(); game(one); game(one); assertNull("one line seen by two ends is one crash", next)
    }

    @Test fun onceOnItStaysOnUntilTheSystemBuildChanges() {
        game(fdsan()); game(fdsan())
        assertEquals("1", game(world = true)); assertEquals("the world reached", "1", game(world = true))
        assertEquals("1", game(abort)); assertEquals("1", game()); assertEquals("1", game(closer = "Exit game from the menu"))
        restartApp(); assertEquals("1", next)
        build = "maker/thor/thor:13/A/500:user/release-keys"
        assertNull("a new system build is tried clean", next)
        restartApp(); assertNull(next)
        game(fdsan()); assertNull("one crash there", next)
        game(fdsan()); assertEquals("two there", "1", next)
    }

    @Test fun oneCrashOnTheOldBuildDoesNotCountOnTheNew() {
        game(fdsan()); build = "other"; game(fdsan())
        assertNull(next)
    }

    @Test fun theReportSaysWhetherItIsOnAndWhy() {
        fun line() = StartupDiag.text(ctx, emptyList()).substringAfter("=== App ===").substringBefore("\n===").lines()
            .single { it.startsWith("Android's file handle check in the game: ") }
        assertTrue(line(), line().endsWith("on, as Android sets it (no workaround; crashes on it in a row before the world: 0 of 2); the last game started (none in this run)"))
        game(fdsan())
        assertTrue(line(), line().contains("in a row before the world: 1 of 2); the last game started without it"))
        game(fdsan())
        assertTrue(line(), line().contains(": OFF (workaround) since ") && line().endsWith("because the game crashed on it 2 times in a row before the " +
            "world on this system build; crashes on it since, with the workaround: 0; the last game started without it"))
        game(fdsan())
        assertTrue("a crash it did not stop is said: ${line()}", line().endsWith("with the workaround: 1; the last game started with the workaround"))
    }

    private fun src(p: String) = listOf(File("../$p"), File(p)).first { it.isFile }.readText()

    /** the launcher adds the variable only when launchEnv says so, and the preloaded library reads that very name and nothing else */
    @Test fun theLauncherAndTheLibraryAgree() {
        val l = src("app/src/main/java/com/winlator/xenvironment/components/BionicProgramLauncherComponent.java")
        assertTrue("if (fileCheckOff != null) envVars.put(com.jrees.wowcompanion.FileCheckGuard.ENV, fileCheckOff);" in l)
        assertEquals(1, Regex("FileCheckGuard\\.ENV").findAll(l).count())
        assertTrue("before the game starts", l.indexOf("FileCheckGuard.ENV") < l.indexOf("ProcessHelper.exec(command, envVars.toStringArray()"))
        assertFalse("not written by hand", FileCheckGuard.ENV in l)
        val c = src("app/src/main/cpp/gamenative_dns_v4mapped.c")
        assertTrue("#define FDSAN_OFF_ENV \"${FileCheckGuard.ENV}\"" in c)
        assertTrue("strcmp(told, \"1\") != 0) return;" in c)
        assertTrue("#define FDSAN_LEVEL_DISABLED 0 " in c)
    }

    /** the committed library is the one SOURCE_PROVENANCE.md names, with the variable in it */
    @Test fun theCommittedLibraryIsTheNotedOne() {
        val so = listOf(File("../app/src/main/jniLibs/arm64-v8a/libgamenative_dns_v4mapped.so"),
            File("app/src/main/jniLibs/arm64-v8a/libgamenative_dns_v4mapped.so")).first { it.isFile }.readBytes()
        val sha = java.security.MessageDigest.getInstance("SHA-256").digest(so).joinToString("") { "%02x".format(it) }
        assertTrue(sha, "Output: $sha" in src("SOURCE_PROVENANCE.md").substringAfter("## DNS shim").substringBefore("\n## "))
        val text = so.toString(Charsets.ISO_8859_1)
        assertTrue(FileCheckGuard.ENV in text); assertTrue("android_fdsan_set_error_level" in text)
    }
}

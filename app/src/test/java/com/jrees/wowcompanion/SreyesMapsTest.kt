package com.jrees.wowcompanion

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Santiago Reyes's maps (the user's pick, 2026-12-09: "His maps + ours for the rest"): shipped byte for byte as he published them,
 * credited, allowed by the zero-art check as exactly these four third-party files; the Dungeons page shows his for his four dungeons
 * and ours for every other Forever dungeon.
 */
class SreyesMapsTest {
    private val root: File = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "companion/app/src/main/assets").isDirectory }
    private val dir = File(root, "companion/app/src/main/assets/" + SreyesMaps.DIR)

    private fun sha256(f: File) = MessageDigest.getInstance("SHA-256").digest(f.readBytes()).joinToString("") { "%02x".format(it) }

    @Test fun shippedUntouchedAsPublished() {
        assertEquals("exactly his four files", SreyesMaps.FILES.values.toSortedSet(), dir.list()!!.toSortedSet())
        for (name in SreyesMaps.FILES.values) assertEquals("$name is his published file, byte for byte", SreyesMaps.SHA256[name], sha256(File(dir, name)))
    }

    @Test fun zeroArtCheckAllowsExactlyHisFour() {
        val sh = File(root, "companion/tools/harvest/check_apk_art.sh").readText()
        val line = sh.lines().single { "thirdparty/sreyes" in it && "grep -v" in it }
        for (name in SreyesMaps.FILES.values) assertTrue(name, name.removeSuffix(".jpg") in line)
        assertTrue("no wildcard: four names only", "[a-z" !in line && ".*" !in line)
    }

    @Test fun creditedInTheNotices() {
        for (f in listOf("THIRD_PARTY_NOTICES", "RELEASE_NOTICES.md")) {
            val t = File(root, f).readText()
            assertTrue("$f names him", "Santiago Reyes" in t)
            assertTrue("$f gives his terms' page", "https://sreyesmaps.com/post/proyecto-atlas-de-azeroth-forever" in t)
        }
        assertEquals("Map by Santiago Reyes — Atlas de Azeroth: Forever", SreyesMaps.CREDIT)
    }

    @Test fun hisFourOursForTheRest() {
        for (id in listOf("lordaeron", "dalaran", "thanes", "wetdig"))
            assertEquals(id, DungeonAtlasPane.Drawing.SREYES, DungeonAtlasPane.drawingOf(true, id))
        for (id in listOf("dfc", "andorhal", "kcrypts"))
            assertEquals(id, DungeonAtlasPane.Drawing.OURS, DungeonAtlasPane.drawingOf(true, id))
        for (id in listOf("brs", "sm", "dm"))
            assertEquals(id, DungeonAtlasPane.Drawing.PLAN, DungeonAtlasPane.drawingOf(false, id))
    }
}

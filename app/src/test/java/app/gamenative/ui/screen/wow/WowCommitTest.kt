package app.gamenative.ui.screen.wow

import java.io.File
import java.nio.file.AccessDeniedException
import java.nio.file.NoSuchFileException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** issue 773: a first install said it failed moving the game's exe, which stood in its place, whole ([WowClientDownloader.commit]) */
class WowCommitTest {
    @get:Rule val tmp = TemporaryFolder()
    private val waits = ArrayList<Long>()
    private fun staged(text: String = "the exe") = File(tmp.root, "Wow-ARM64.exe.download").apply { writeText(text) } to File(tmp.root, "Wow-ARM64.exe")

    @Test fun aMoveThatWorkedButSaidOtherwiseIsNoFailure() {
        val (t, d) = staged()
        WowClientDownloader.commit(listOf(t to d), { waits += it }) { a, b -> assertEquals(true, a.renameTo(b)); throw NoSuchFileException(a.path, b.path, null) }
        assertEquals("the exe", d.readText()); assertFalse(t.exists()); assertEquals("no second try", emptyList<Long>(), waits)
    }

    @Test fun aMoveThatFailedIsTriedAgain() {
        val (t, d) = staged(); var n = 0
        WowClientDownloader.commit(listOf(t to d), { waits += it }) { a, b -> if (++n < 3) throw AccessDeniedException(a.path, b.path, null); a.renameTo(b) }
        assertEquals(3, n); assertEquals("the exe", d.readText())
        val (t2, d2) = staged("newer")
        assertThrows(AccessDeniedException::class.java) { WowClientDownloader.commit(listOf(t2 to d2), { }) { a, b -> throw AccessDeniedException(a.path, b.path, null) } }
        assertEquals("the old file stays", "the exe", d2.readText())
    }

    @Test fun anotherFileInItsPlaceIsNotTakenForIt() {
        val (t, d) = staged(); d.writeText("an older, longer exe")
        assertThrows(NoSuchFileException::class.java) { WowClientDownloader.commit(listOf(t to d), { }) { a, b -> a.delete(); throw NoSuchFileException(a.path, b.path, null) } }
    }
}

package com.jrees.wowcompanion

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * THE PORTRAITS' TGA DECODER (feat/dungeon-journal: the journal add-on's boss pictures are read from the player's install as TGA files;
 * [TgaFile]). Every picture here is a tiny SYNTHETIC one made in the test - never the add-on's art.
 */
class TgaTest {
    private val A = 0xFFFF0000.toInt()      // red
    private val B = 0x8000FF00.toInt()      // half-clear green
    private val C = 0xFF0000FF.toInt()      // blue
    private val D = 0x00FFFFFF              // clear white
    private val img = TgaFile.Image(2, 2, intArrayOf(A, B, C, D))

    private fun header(type: Int, bpp: Int, desc: Int, w: Int = 2, h: Int = 2, idLen: Int = 0, cmap: Int = 0) = byteArrayOf(
        idLen.toByte(), cmap.toByte(), type.toByte(), 0, 0, 0, 0, 0, 0, 0, 0, 0,
        (w and 0xFF).toByte(), (w shr 8).toByte(), (h and 0xFF).toByte(), (h shr 8).toByte(), bpp.toByte(), desc.toByte())

    @Test fun roundTripsUncompressedAndRle() {
        for (rle in listOf(false, true)) {
            val back = TgaFile.decode(TgaFile.encode(img, rle))!!
            assertEquals(2, back.w); assertEquals(2, back.h)
            assertArrayEquals("rle=$rle", img.argb, back.argb)
        }
    }

    @Test fun topDownAndBottomUp() {
        // 24-bit BGR, top-left origin (descriptor 0x20): rows as written
        val top = header(2, 24, 0x20) + byteArrayOf(0, 0, -1, 0, -1, 0, -1, 0, 0, -1, -1, -1)
        assertArrayEquals(intArrayOf(0xFFFF0000.toInt(), 0xFF00FF00.toInt(), 0xFF0000FF.toInt(), -1), TgaFile.decode(top)!!.argb)
        // the same bytes bottom-left (the default): the rows swap
        val bottom = header(2, 24, 0) + byteArrayOf(0, 0, -1, 0, -1, 0, -1, 0, 0, -1, -1, -1)
        assertArrayEquals(intArrayOf(0xFF0000FF.toInt(), -1, 0xFFFF0000.toInt(), 0xFF00FF00.toInt()), TgaFile.decode(bottom)!!.argb)
    }

    @Test fun greyAnd16Bit() {
        val grey = header(3, 8, 0x20, w = 2, h = 1) + byteArrayOf(0, -1)
        assertArrayEquals(intArrayOf(0xFF000000.toInt(), -1), TgaFile.decode(grey)!!.argb)
        // 16-bit A1R5G5B5: pure red with its bit set, then pure blue with none (clear)
        val red = (1 shl 15) or (31 shl 10); val blue = 31
        val px = header(2, 16, 0x21, w = 2, h = 1) + byteArrayOf((red and 0xFF).toByte(), (red shr 8).toByte(), (blue and 0xFF).toByte(), (blue shr 8).toByte())
        val got = TgaFile.decode(px)!!.argb
        assertEquals(0xFFFF0000.toInt(), got[0]); assertEquals(0, got[1] ushr 24)
    }

    @Test fun refusesWhatIsNotAPicture() {
        assertNull("short", TgaFile.decode(ByteArray(10)))
        assertNull("a colour map", TgaFile.decode(header(1, 8, 0, cmap = 1) + ByteArray(4)))
        assertNull("cut short", TgaFile.decode(header(2, 32, 0) + ByteArray(7)))
        assertNull("too big a side", TgaFile.decode(header(2, 32, 0, w = TgaFile.MAX_SIDE + 1, h = 1)))
        assertNull("no pixels", TgaFile.decode(header(2, 32, 0, w = 0, h = 0)))
        assertNull("a depth it does not know", TgaFile.decode(header(2, 12, 0) + ByteArray(32)))
    }
}

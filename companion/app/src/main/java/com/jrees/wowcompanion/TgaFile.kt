package com.jrees.wowcompanion

/**
 * A TGA PICTURE DECODER (feat/dungeon-journal; pure: no Android types, dsforever/src/test TgaTest). The Dungeon Journal reads boss
 * portraits straight from the copy of the third-party journal add-on the player installed in the game (the user's pick, 2026-12-10:
 * "Read them from the add-on"; [DjPortraits]): those files are TGA, which Android cannot decode. What they are (checked 2026-12-10 on
 * the study copy): type 2 (uncompressed true-colour), 32 bits, 8 alpha bits, bottom-left origin, 64 x 64 and 128 x 128; a few of its
 * other pictures are 24 bits and type 10 (run-length). This reads all of those: types 2 / 10 (true-colour) and 3 / 11 (grey), 24 / 32
 * bits (16-bit 5-5-5 too), either origin; a colour-mapped or broken file is null. Out: ARGB pixels, the top row first.
 */
object TgaFile {
    class Image(val w: Int, val h: Int, val argb: IntArray)

    /** the biggest side read (a portrait is 128): anything larger is refused, not allocated */
    const val MAX_SIDE = 1024

    fun decode(b: ByteArray): Image? = runCatching { decodeOrThrow(b) }.getOrNull()

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun u16(b: ByteArray, i: Int) = u8(b, i) or (u8(b, i + 1) shl 8)

    private fun decodeOrThrow(b: ByteArray): Image? {
        if (b.size < 18) return null
        val idLen = u8(b, 0)
        val cmapType = u8(b, 1)
        val type = u8(b, 2)
        if (cmapType != 0) return null
        if (type !in setOf(2, 3, 10, 11)) return null
        val w = u16(b, 12); val h = u16(b, 14)
        val bpp = u8(b, 16); val desc = u8(b, 17)
        if (w <= 0 || h <= 0 || w > MAX_SIDE || h > MAX_SIDE) return null
        val grey = type == 3 || type == 11
        val px = (bpp + 7) / 8
        if (grey && bpp != 8 && bpp != 16) return null
        if (!grey && bpp != 16 && bpp != 24 && bpp != 32) return null
        val alphaBits = desc and 0x0F
        val topDown = desc and 0x20 != 0
        val rightToLeft = desc and 0x10 != 0
        val n = w * h
        val raw = IntArray(n)
        var at = 18 + idLen
        fun pixel(i: Int): Int {
            return if (grey) {
                val g = u8(b, i)
                val a = if (bpp == 16) u8(b, i + 1) else 255
                (a shl 24) or (g shl 16) or (g shl 8) or g
            } else when (bpp) {
                32 -> {
                    val a = if (alphaBits == 0) 255 else u8(b, i + 3)
                    (a shl 24) or (u8(b, i + 2) shl 16) or (u8(b, i + 1) shl 8) or u8(b, i)
                }
                24 -> (0xFF shl 24) or (u8(b, i + 2) shl 16) or (u8(b, i + 1) shl 8) or u8(b, i)
                else -> {
                    val v = u16(b, i)
                    val r = (v shr 10) and 31; val g = (v shr 5) and 31; val bl = v and 31
                    val a = if (alphaBits > 0 && v and 0x8000 == 0) 0 else 255
                    (a shl 24) or ((r * 255 / 31) shl 16) or ((g * 255 / 31) shl 8) or (bl * 255 / 31)
                }
            }
        }
        if (type == 2 || type == 3) {
            if (at + n * px > b.size) return null
            for (i in 0 until n) { raw[i] = pixel(at); at += px }
        } else {
            var i = 0
            while (i < n) {
                if (at >= b.size) return null
                val head = u8(b, at); at++
                val count = (head and 0x7F) + 1
                if (i + count > n) return null
                if (head and 0x80 != 0) {
                    if (at + px > b.size) return null
                    val v = pixel(at); at += px
                    for (k in 0 until count) raw[i + k] = v
                } else {
                    if (at + count * px > b.size) return null
                    for (k in 0 until count) { raw[i + k] = pixel(at); at += px }
                }
                i += count
            }
        }
        // to the top row first, left to right
        val out = IntArray(n)
        for (y in 0 until h) {
            val sy = if (topDown) y else h - 1 - y
            for (x in 0 until w) {
                val sx = if (rightToLeft) w - 1 - x else x
                out[y * w + x] = raw[sy * w + sx]
            }
        }
        return Image(w, h, out)
    }

    /** a TGA of [img] (type 2, 32 bits, bottom-left origin: the add-on's own kind), or type 10 when [rle]; for the off-device tests */
    fun encode(img: Image, rle: Boolean = false): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val head = ByteArray(18)
        head[2] = (if (rle) 10 else 2).toByte()
        head[12] = (img.w and 0xFF).toByte(); head[13] = (img.w shr 8).toByte()
        head[14] = (img.h and 0xFF).toByte(); head[15] = (img.h shr 8).toByte()
        head[16] = 32; head[17] = 8
        out.write(head)
        fun px(v: Int) { out.write(v and 0xFF); out.write((v shr 8) and 0xFF); out.write((v shr 16) and 0xFF); out.write((v ushr 24) and 0xFF) }
        for (y in img.h - 1 downTo 0) {
            if (!rle) { for (x in 0 until img.w) px(img.argb[y * img.w + x]); continue }
            var x = 0
            while (x < img.w) {
                var run = 1
                while (x + run < img.w && run < 128 && img.argb[y * img.w + x + run] == img.argb[y * img.w + x]) run++
                out.write(0x80 or (run - 1)); px(img.argb[y * img.w + x]); x += run
            }
        }
        return out.toByteArray()
    }
}

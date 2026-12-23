package com.jrees.wowcompanion

import android.util.Log

/**
 * The native half of the character picture: libfigure.so, built by tools/figure_native/build_android.sh. It reads no files and keeps
 * nothing between calls; the description's lines are explained in tools/figure_native/CONTRACT.md. One picture takes one thread and
 * about 40 MB beside the blobs, so call it from the art worker only. Not in git: without the library the class emblem stays.
 */
internal object FigureNative {
    val available: Boolean by lazy {
        try {
            System.loadLibrary("figure"); true
        } catch (t: Throwable) {
            Log.w("WCFIGURE", "no libfigure.so in this build: ${t.message}"); false
        }
    }

    /** The picture, w * h premultiplied ARGB, or null with the reason in [lastError]. The blobs may be dropped when this returns.
     *  Bitmap.setPixels wants colours that are NOT premultiplied: use copyPixelsFromBuffer (bytes R, G, B, A). */
    @JvmStatic external fun draw(desc: String, blobs: Array<ByteArray>, w: Int, h: Int): IntArray?
    /** [draw], given up soon after another thread sets stop[0]: null, "stopped". */
    @JvmStatic external fun drawUntil(desc: String, blobs: Array<ByteArray>, w: Int, h: Int, stop: BooleanArray?): IntArray?
    /** Files the models name themselves and [desc] has no `file` line for: plus = the raw file, minus = a texture to decode.
     *  Ask again after adding a raw one. A minus one that cannot be had may be left out; [lastError] then says what it cost. */
    @JvmStatic external fun needs(desc: String, blobs: Array<ByteArray>): IntArray?
    /** A body's .m2 (28 MB) cut to what drawing reads (about 3 MB), to be used in its place; null = keep the whole file. */
    @JvmStatic external fun slim(m2: ByteArray): ByteArray?
    /** The file id of the model's .skin, 0 when it names none. */
    @JvmStatic external fun skinOf(m2: ByteArray): Int
    /** Of this thread's last call: why there is no picture, or notes on one that was drawn, a line each ("skipped ..." = a piece is
     *  missing, show the emblem; "plain ..." = only its shine is missing). */
    @JvmStatic external fun lastError(): String

    /** For [FigureHelper] only: starts a program without copying this process first; its number, or minus the error. */
    @JvmStatic external fun start(command: Array<String>): Int
    /** -1 = still at work ([kill]: ended now, ask again), its exit code, 256 + the signal that ended it, -2 = not ours to ask.
     *  After any answer but -1 the number is no longer its own. */
    @JvmStatic external fun ended(pid: Int, kill: Boolean): Int
}

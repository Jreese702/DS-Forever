package app.gamenative.ui.screen.wow

import android.opengl.EGL14
import android.opengl.EGLConfig
import android.opengl.GLES20
import java.util.concurrent.atomic.AtomicReference

/**
 * DOES THE PHONE'S OWN DRIVER SAMPLE BC TEXTURES? A HINT for the generic Adreno 7xx profile's start line (the owner, 2026-12-01: the
 * Retroid Pocket Duo runs "not great"; PerfDiag). The launcher has no Vulkan feature query (textureCompressionBC lives in
 * VkPhysicalDeviceFeatures, which no JNI call here reads), and the Wrapper's "auto" decides inside the game. The same vendor's GLES
 * driver lists its BC families as extensions (s3tc = BC1-BC3, rgtc = BC4/BC5, bptc = BC6H/BC7), so their presence is a good hint of
 * what the hardware and driver package can sample; it is said as a hint, never as the Vulkan answer.
 *
 * Read ONCE per process, on its own thread with its own 1x1 pbuffer context (the display is shared with the app's renderers, so it is
 * never terminated), at most [WAIT_MS]; only on the generic profile (the launcher calls it there only).
 */
internal object GlesBcProbe {
    const val WAIT_MS = 3_000L
    @Volatile private var cached: String? = null

    /** the hint words, or null when GLES could not be read */
    fun hint(): String? {
        cached?.let { return it }
        val ext = read() ?: return null
        return words(ext).also { cached = it }
    }

    /** pure: the BC families GLES lists in [extensions] (the GL_EXTENSIONS string), as the start line's words */
    fun words(extensions: String): String {
        val have = extensions.split(' ').filter { it.isNotBlank() }.toSet()
        fun yn(vararg names: String) = if (names.any { it in have }) "yes" else "no"
        val s3tc = yn("GL_EXT_texture_compression_s3tc", "GL_EXT_texture_compression_dxt1")
        val rgtc = yn("GL_EXT_texture_compression_rgtc")
        val bptc = yn("GL_EXT_texture_compression_bptc")
        return "hint from GLES: s3tc (BC1-3) $s3tc, rgtc (BC4/5) $rgtc, bptc (BC6H/7) $bptc (Vulkan's own feature is not read)"
    }

    private fun read(): String? {
        val out = AtomicReference<String?>(null)
        val t = Thread({ out.set(runCatching { glExtensions() }.getOrNull()) }, "dsf-gles-bc").apply { isDaemon = true }
        t.start()
        runCatching { t.join(WAIT_MS) }
        return out.get()
    }

    private fun glExtensions(): String? {
        val dpy = EGL14.eglGetDisplay(EGL14.EGL_DEFAULT_DISPLAY)
        if (dpy == EGL14.EGL_NO_DISPLAY) return null
        val ver = IntArray(2)
        if (!EGL14.eglInitialize(dpy, ver, 0, ver, 1)) return null
        val attrs = intArrayOf(EGL14.EGL_SURFACE_TYPE, EGL14.EGL_PBUFFER_BIT, EGL14.EGL_RENDERABLE_TYPE, EGL14.EGL_OPENGL_ES2_BIT, EGL14.EGL_NONE)
        val cfgs = arrayOfNulls<EGLConfig>(1)
        val n = IntArray(1)
        if (!EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) || n[0] == 0) return null
        val cfg = cfgs[0] ?: return null
        val ctx = EGL14.eglCreateContext(dpy, cfg, EGL14.EGL_NO_CONTEXT, intArrayOf(EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, EGL14.EGL_NONE), 0)
        if (ctx == null || ctx == EGL14.EGL_NO_CONTEXT) return null
        val surf = EGL14.eglCreatePbufferSurface(dpy, cfg, intArrayOf(EGL14.EGL_WIDTH, 1, EGL14.EGL_HEIGHT, 1, EGL14.EGL_NONE), 0)
        try {
            if (surf == null || surf == EGL14.EGL_NO_SURFACE || !EGL14.eglMakeCurrent(dpy, surf, surf, ctx)) return null
            return GLES20.glGetString(GLES20.GL_EXTENSIONS)
        } finally {
            EGL14.eglMakeCurrent(dpy, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_SURFACE, EGL14.EGL_NO_CONTEXT)
            if (surf != null && surf != EGL14.EGL_NO_SURFACE) EGL14.eglDestroySurface(dpy, surf)
            EGL14.eglDestroyContext(dpy, ctx)
        }
    }
}

package app.gamenative.ui.screen.wow

import java.util.concurrent.atomic.AtomicReference

/**
 * THE PHONE'S OWN VULKAN DRIVER'S BC ANSWER (fix/duo-city-memory; the owner, 2026-12-02: "on the duo I loaded in to stormwind and the
 * same thing happened. 8 seconds then crash"). Replaces the guess: test 1560 ran the Retroid Pocket Duo with BCn emulation "auto"
 * and only a GLES hint ([GlesBcProbe]: "Vulkan's own feature is not read"), while its GPU memory went 706 -> 1494 MB in about 5 s
 * just before the kill. libvulkan_renderer's dsf_bc_probe.c reads VkPhysicalDeviceFeatures.textureCompressionBC and the 16 BC
 * formats' optimal-tiling features, as the Wrapper itself does ([com.jrees.wowcompanion.GameVideoMemory.VkBc]).
 *
 * Only for the phone's own driver (the generic Adreno 7xx profile, "System"); read ONCE per process on its own thread, at most
 * [WAIT_MS]; any failure (the library, a driver that hangs) = null, and the launch keeps the Wrapper's "auto" as before.
 */
internal object VulkanBcProbe {
    const val WAIT_MS = 3_000L
    @Volatile private var done = false
    @Volatile private var cached: com.jrees.wowcompanion.GameVideoMemory.VkBc? = null

    @JvmStatic private external fun read(): LongArray?

    fun answer(): com.jrees.wowcompanion.GameVideoMemory.VkBc? {
        if (done) return cached
        val out = AtomicReference<LongArray?>(null)
        val t = Thread({
            out.set(runCatching { System.loadLibrary("vulkan_renderer"); read() }.getOrNull())
        }, "dsf-vk-bc").apply { isDaemon = true }
        t.start()
        runCatching { t.join(WAIT_MS) }
        val v = com.jrees.wowcompanion.GameVideoMemory.VkBc.of(out.get())
        cached = v; done = true
        return v
    }
}

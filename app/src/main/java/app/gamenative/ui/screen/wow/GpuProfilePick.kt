package app.gamenative.ui.screen.wow

import java.util.Locale

/**
 * WHICH GPU PROFILE THE LAUNCHER PICKS, pure (so a JVM test can pin it; GpuProfile.profileFor feeds it the device's reads).
 *
 * Issues 646 / 639 (a Retroid Pocket Duo, Adreno 722): every GPU that was not an Adreno 8xx or the Thor Lite's 6xx took the Adreno 740
 * profile, so an Adreno 722 got the Thor's own Turnip build, which did not bring up a Vulkan instance there (DXVK: "Failed to create
 * Vulkan 1.1 instance"). The owner's ruling (2026-12-01): "Generic Adreno 7xx profile: use the phone's own driver on non-Thor Adreno
 * 7xx; the player tests it."
 *
 * So, in order (the first two exactly as before):
 * - [Kind.ADRENO_8XX]: an Adreno 8xx device (the launcher's own read: renderer, SoC, hardware).
 * - [Kind.THOR_LITE]: the Thor Lite's Adreno 650 (or any 6xx).
 * - [Kind.ADRENO_7XX_SYSTEM]: an Adreno 7xx that is NOT a 740 and not an AYN device: the phone's own (vendor) Vulkan driver.
 * - [Kind.ADRENO_740]: everything else, as before: every Thor (Adreno 740), the Ayaneo Pocket DS (Adreno 740, works: issue 642), an
 *   unreadable renderer, a non-Adreno GPU.
 */
object GpuProfilePick {
    enum class Kind { ADRENO_8XX, THOR_LITE, ADRENO_7XX_SYSTEM, ADRENO_740 }

    /** the Adreno model number in a GL renderer string ("Adreno (TM) 722" -> 722); null = not an Adreno or no number */
    fun adrenoModel(renderer: String?): Int? {
        val r = renderer.orEmpty().lowercase(Locale.ENGLISH)
        if (!r.contains("adreno")) return null
        return Regex("""adreno\D*?(\d{3})(?!\d)""").find(r)?.groupValues?.get(1)?.toIntOrNull()
    }

    /** any Adreno 7xx (the 740 Thors, the Duo's 722): the GPUs DD-Turnip is offered on (GraphicsDriver.Choice.a7xxOnly) */
    fun isAdreno7xx(renderer: String?): Boolean = adrenoModel(renderer)?.let { it in 700..799 } ?: false

    /** the AYN Thor family's maker (Build.MANUFACTURER): never the generic profile, whatever the renderer reads */
    fun isAyn(manufacturer: String?): Boolean = manufacturer.orEmpty().trim().equals("AYN", ignoreCase = true)

    /** an Adreno 7xx other than the 740, on a device that is not an AYN */
    fun isGeneric7xx(renderer: String?, manufacturer: String?): Boolean {
        val m = adrenoModel(renderer) ?: return false
        return m in 700..799 && m != 740 && !isAyn(manufacturer)
    }

    fun kind(adreno8xx: Boolean, thorLite: Boolean, renderer: String?, manufacturer: String?): Kind = when {
        adreno8xx -> Kind.ADRENO_8XX
        thorLite -> Kind.THOR_LITE
        isGeneric7xx(renderer, manufacturer) -> Kind.ADRENO_7XX_SYSTEM
        else -> Kind.ADRENO_740
    }

    /** the generic profile's report words, naming the exact GPU ("Generic Adreno 7xx (Adreno 722): the phone's own Vulkan driver ...") */
    fun genericEdition(renderer: String?): String =
        "Generic Adreno 7xx (Adreno ${adrenoModel(renderer) ?: "7xx"}): the phone's own Vulkan driver (untested on this GPU)"
}

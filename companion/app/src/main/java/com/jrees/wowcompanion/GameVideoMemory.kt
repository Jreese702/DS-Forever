package com.jrees.wowcompanion

/**
 * THE GAME'S VIDEO MEMORY AND TEXTURE FORMAT IN OUR OWN CONTAINER (#56 G1 + G3, the user's approval 2026-11-19). Our emulator's
 * config, never a game CVar: the game's settings are not touched. Local play only (WoWForeverScreen's container; streaming runs on
 * the PC and never builds it).
 *
 * G1, THE CAP. The Thor's GPU shares the RAM: Turnip reports ONE device-local heap of about 3/4 of it (~5.4 GB on an 8 GB Thor,
 * ~8.4 GB on a 12 GB, ~11.4 GB on a 16 GB) and DXVK hands that to the game as DXGI DedicatedVideoMemory (SharedSystemMemory the
 * same: a single heap counts for both). The game sizes its texture budget against it. At a low-memory kill (the #56 table, 136 kills)
 * the game's GPU memory (kgsl) was: 8 GB median 1268 / p90 2463 / max 2786 MB; 12 GB median 2388 / p90 2902 / max 3503; 16 GB median
 * 2833 / p90 3513 / max 3976. The caps sit above each model's typical use and below its tail: 8 GB 2048, 12 GB 3072, 16 GB 4096 (only
 * a guard there: above every 16 GB kill seen). An unknown RAM gets no cap.
 *
 * HOW IT GETS THERE: DXVK 2.4.1 reads DXVK_CONFIG ("key = value" entries split by ';'). The container's own environment is applied
 * after DXVKHelper's, so this value wins over DXVKHelper's (which writes quotes and newlines and nothing a DXVK option can parse:
 * the GameNative dxwrapperConfig "maxDeviceMemory" route never worked). Only the DXGI report changes: DXVK never refuses memory
 * past it, and QueryVideoMemoryInfo's budget still comes from the driver (VK_EXT_memory_budget). NOT the Wrapper's
 * WRAPPER_VMEM_MAX_SIZE (graphicsDriverConfig "maxDeviceMemory"): its behaviour past the heap size is not known, and a refused
 * allocation would crash the game where the DXGI report cannot. (2026-12-02: its source read since - it only rewrites the reported
 * heap size, never refuses; the 8 GB class's test-build budget cap uses it, [BUDGET_CAP_MB].)
 *
 * G3, BCn. Adreno's hardware samples BC1-BC7 and Turnip exposes textureCompressionBC, so the Wrapper's BCn emulation is off on an
 * Adreno ("none" = WRAPPER_EMULATE_BCN 0: the textures stay compressed, as the game ships them). Any other GPU keeps "auto" (the
 * Wrapper's own decision: emulate only what the driver cannot sample).
 */
object GameVideoMemory {
    /** the cap in MB for a device that Android counts [totalMb] of RAM on ([lite]: the Thor Lite, an 8 GB model); null = no cap */
    fun capMb(totalMb: Long, lite: Boolean = false): Int? = when {
        totalMb <= 0L -> null
        lite || totalMb < DeviceTier.EIGHT_GB_MB -> CAP_8GB
        totalMb < DeviceTier.LOW_MB -> CAP_12GB
        else -> CAP_16GB
    }
    const val CAP_8GB = 2048
    const val CAP_12GB = 3072
    const val CAP_16GB = 4096

    const val DXVK_CONFIG = "DXVK_CONFIG"

    /** DXVK_CONFIG's value for [capMb]: both DXGI sizes (no spaces: the container's env string splits on them) */
    fun dxvkConfig(capMb: Int): String = "dxgi.maxDeviceMemory=$capMb;dxgi.maxSharedMemory=$capMb"

    /** the container's extra environment ("" = none): [capMb] null or the setting off = nothing (the driver's own size) */
    fun env(capMb: Int?, on: Boolean): String = if (on && capMb != null && capMb > 0) "$DXVK_CONFIG=${dxvkConfig(capMb)}" else ""

    /**
     * LIGHT 8'S TWO DXVK OPTIONS (LIGHT8_PLAN.md change 5; the user's answer Q2 2026-11-21: both, the 8 GB Thors only, logged once per
     * launch): DXVK's pipeline-lifetime tracking (pipelines not used lately are let go) and 4 shader compiler threads (fewer shaders
     * compiled at once while the game loads). DXVK 2.4.1's own option names, no spaces (the container's env string splits on them)
     */
    const val LIGHT8_DXVK = "dxvk.trackPipelineLifetime=true;dxvk.numCompilerThreads=4"

    /** the container's extra environment with Light 8's options ([light8]); off Light 8 exactly [env] (test build 1516's). Built apart
     *  from the cap: the options are there even when the cap is off (the setting, an unknown RAM) */
    fun env(capMb: Int?, on: Boolean, light8: Boolean): String {
        if (!light8) return env(capMb, on)
        val cap = if (on && capMb != null && capMb > 0) dxvkConfig(capMb) + ";" else ""
        return "$DXVK_CONFIG=$cap$LIGHT8_DXVK"
    }

    /**
     * THE DUO'S PIPELINE LIBRARY OFF (fix/duo-dxvk-gpl, 2026-12-03; the owner after the Retroid Pocket Duo's Ironforge low-memory kill:
     * "we really need to build a fix for that. its a critical stopper" and "in game settings are probably not going to be a long term
     * fix. you need to get creative and pioneer this"). Test build 1562 fixed the game's pageout (it had never run: Android's linker64
     * sat in front of Wine); on 1562 / 1563 the Duo holds ~1.1-1.3 GB free in Ironforge, but its graphics (kgsl) memory still climbs
     * 1.37 -> ~2.0 GB and the game runs ~20 fps with many 50 ms+ hitches. DXVK's graphics pipeline library (on wherever the driver has
     * VK_EXT_graphics_pipeline_library, as Qualcomm's own driver on the Duo does) compiles every shader TWICE in a city: a fast
     * linked library first, then the optimised pipeline in the background, and both are held (kgsl + the driver's own caches). Off,
     * DXVK compiles one optimised pipeline per state, and the state cache (kept ON, said explicitly) replays the pipelines seen before
     * at the next load, so a city's hitches fall with each visit instead of each one being paid twice.
     * The names and values are DXVK 2.4.1's own, checked 2026-12-03 in the 2.4.1 binaries on this PC (E:/wc-scratch-c9979a42/dxvk241
     * d3d11.dll / dxgi.dll, "v2.4.1"): the option table holds dxvk.enableGraphicsPipelineLibrary (a Tristate: its parser's table is
     * "true" / "false" / "auto") and dxvk.enableStateCache (a bool), and DXVK's built-in game profiles in the same DLL write "True"
     * (dxgi.hideIntelGpu = True), so the comparison does not care about case. No spaces (the container's env string splits on them).
     * Joined into the ONE DXVK_CONFIG ([env]): DXVK reads a single variable, a second one would be dropped or replace the first.
     */
    const val DUO_DXVK = "dxvk.enableGraphicsPipelineLibrary=False;dxvk.enableStateCache=True"

    /** the Duo's DXVK options for this launch (pure): the Retroid Pocket Duo by name ([isDuo]), a test build, the player's Video memory
     *  cap setting on ([on]); the 8 GB Thors, the 12 / 16 GB Thors and every release build: false (exactly as before) */
    fun duoDxvk(deviceName: String?, testBuild: Boolean, on: Boolean): Boolean = testBuild && on && isDuo(deviceName)

    /** the container's extra environment with Light 8's options ([light8]) and the Duo's ([duo], [DUO_DXVK]) in ONE DXVK_CONFIG, every
     *  option joined by ';' (the cap first, then Light 8's, then the Duo's). [duo] false = exactly [env] (light8) as before */
    fun env(capMb: Int?, on: Boolean, light8: Boolean, duo: Boolean): String {
        if (!duo) return env(capMb, on, light8)
        val parts = listOfNotNull(
            if (on && capMb != null && capMb > 0) dxvkConfig(capMb) else null,
            if (light8) LIGHT8_DXVK else null,
            DUO_DXVK,
        )
        return "$DXVK_CONFIG=" + parts.joinToString(";")
    }

    /** the launch's Light 8 line (mem.log + mem.txt, once per launch): "light8 on, dxcfg dxgi.maxDeviceMemory=2048;...;dxvk.numCompilerThreads=4";
     *  on the Duo in a test build it ends ";dxvk.enableGraphicsPipelineLibrary=False;dxvk.enableStateCache=True". [light8] false (only the
     *  Duo's options, Light 8 forced off) = "light8 off, dxcfg ..." */
    fun dxcfgLine(env: String, light8: Boolean = true): String =
        "light8 ${if (light8) "on" else "off"}, dxcfg " + env.removePrefix("$DXVK_CONFIG=").ifEmpty { "none" }

    /** the Wrapper's BCn emulation for the GPU: off on an Adreno (native BCn), the Wrapper's own "auto" anywhere else */
    fun bcnEmulation(adreno: Boolean): String = if (adreno) "none" else "auto"

    /**
     * THE PHONE'S OWN DRIVER, READ (fix/duo-city-memory; the owner, 2026-12-02: "on the duo I loaded in to stormwind and the same thing
     * happened. 8 seconds then crash"). Test 1560 ran the Retroid Pocket Duo (Adreno 722, "System") with "auto" ON PURPOSE: the generic
     * Adreno 7xx profile (issues 646 / 639) did not know whether Qualcomm's own Vulkan driver samples BC, and only a GLES hint was
     * logged. Its second Stormwind kill: the game flat at ~3.07 GB, its GPU memory 706 -> 1494 MB in about 5 s. The Wrapper's "auto"
     * on a Qualcomm driver >= 512.530 (GameNative mesa wrapper_physical_device.c) is textureCompressionBC ? no emulation : every BC
     * format emulated (stored as ASTC, wrapper_bcdec.c; 4x4 = 8 bits a pixel with quality=high, twice BC1's 4). Now the launcher reads
     * the same Vulkan answer (VulkanBcProbe, dsf_bc_probe.c): [feature] = VkPhysicalDeviceFeatures.textureCompressionBC, [nativeMask]
     * = the BC formats (bit n = VK_FORMAT_BC1_RGB_UNORM_BLOCK + n) whose optimal tiling samples, filters and copies (the Wrapper's
     * own native test), [vendor] / [driverVersion] as the driver reports them.
     */
    data class VkBc(val feature: Boolean, val nativeMask: Int, val vendor: Long, val driverVersion: Long) {
        /** all 16 BC formats native */
        val allNative: Boolean get() = nativeMask and ALL_BC == ALL_BC
        companion object {
            const val ALL_BC = 0xFFFF
            /** the probe's array ([feature 0/1, mask, vendorID, driverVersion]); null = unreadable */
            fun of(a: LongArray?): VkBc? = if (a == null || a.size < 4) null else VkBc(a[0] != 0L, (a[1] and 0xFFFF).toInt(), a[2], a[3])
        }
    }

    /**
     * the BCn emulation with the driver's answer (pure): a Turnip profile on an Adreno exactly as before ([bcnEmulation]); the phone's
     * own driver ([systemDriver]) "none" when Vulkan says it samples BC (textureCompressionBC, or every BC format native: what the
     * Wrapper's auto would decide itself, now said and logged), else the Wrapper's "auto" (it must emulate: BC unsampled would draw
     * garbage); unreadable ([vk] null) = "auto", as test 1560
     */
    fun bcnEmulation(adreno: Boolean, systemDriver: Boolean, vk: VkBc?): String = when {
        !systemDriver -> bcnEmulation(adreno)
        vk != null && (vk.feature || vk.allNative) -> "none"
        else -> "auto"
    }

    /**
     * THE EMULATED TEXTURES' SIZE (fix/duo-city-memory): the Wrapper stores an emulated BC texture as ASTC, 4x4 blocks (8 bits a pixel)
     * with the container's quality=high, 8x8 (2 bits a pixel) with quality=low (WRAPPER_ASTC_BLOCK, XServerScreen). Where the phone's
     * own driver can NOT sample BC ([vk] read, not [VkBc.feature], not all native) on the 8 GB class ([eightGb]) in a test build, the
     * emulated textures take "low": a quarter of the GPU memory for BC3 / BC7 textures (the same size as the BC data), half for BC1.
     * Everywhere else "high", exactly as before (pure).
     */
    fun wrapperQuality(systemDriver: Boolean, vk: VkBc?, eightGb: Boolean, testBuild: Boolean): String =
        if (systemDriver && eightGb && testBuild && vk != null && !vk.feature && !vk.allNative) "low" else "high"

    /** the perf start line's words for the Vulkan answer: "from Vulkan (the phone's own driver): textureCompressionBC no; native BC
     *  formats 6 of 16 (BC1 BC4 BC5); driver 512.744.0, vendor 0x5143" (pure) */
    fun vkBcWords(vk: VkBc): String {
        val names = listOf("BC1", "BC1", "BC1", "BC1", "BC2", "BC2", "BC3", "BC3", "BC4", "BC4", "BC5", "BC5", "BC6H", "BC6H", "BC7", "BC7")
        val n = Integer.bitCount(vk.nativeMask and VkBc.ALL_BC)
        val fams = names.indices.filter { vk.nativeMask shr it and 1 == 1 }.map { names[it] }.distinct()
        val v = vk.driverVersion
        return "from Vulkan (the phone's own driver): ${if (vk.feature) "yes" else "no"}; native BC formats $n of 16" +
            (if (fams.isEmpty()) "" else " (${fams.joinToString(" ")})") +
            "; driver ${(v shr 22) and 0x3FF}.${(v shr 12) and 0x3FF}.${v and 0xFFF}, vendor 0x${java.lang.Long.toHexString(vk.vendor)}"
    }

    /** the launch's line (logcat + mem.log): "video memory cap 3072 MB (12 GB), BCn native (emulation none)" */
    fun line(capMb: Int?, on: Boolean, totalMb: Long, bcn: String): String {
        val cap = when {
            !on -> "video memory cap off (setting)"
            capMb == null -> "video memory cap none (RAM unknown)"
            else -> "video memory cap $capMb MB (${totalMb} MB RAM)"
        }
        return "$cap, BCn ${if (bcn == "none") "native (emulation none)" else "emulation $bcn"}"
    }

    /** the short part of every WCMEM line while this launch's game runs: "vcap 3072" / "vcap off" */
    fun short(capMb: Int?, on: Boolean): String = if (on && capMb != null) "vcap $capMb" else "vcap off"

    /**
     * THE BUDGET CAP (the user, 2026-12-02, after the Retroid Pocket Duo's Stormwind kills: "can we reserve some system memory for when
     * playing wow or something?", then the pick "Cap the driver's report"). The DXGI cap above works (the Duo's gx.log: Adapter "2GB"),
     * but the game sizes its texture streaming on QueryVideoMemoryInfo's BUDGET ("Mem Budget: 0.2GB / 11.2GB" on a 7.2 GB Duo; 8.0 GB on
     * a 16 GB Thor), and DXVK 2.4.1 takes that budget straight from the driver's VK_EXT_memory_budget heapBudget
     * (dxvk_adapter.cpp getMemoryHeapInfo; no DXVK option clamps it). Without that extension DXVK reports the heap's SIZE as the budget.
     * So, on the 8 GB class only (the Duo, the 8 GB Thors) and in test builds only, two Wrapper variables (GameNative/mesa wrapper-25,
     * wrapper_physical_device.c):
     *  - WRAPPER_EXTENSION_BLACKLIST=VK_EXT_memory_budget: the Wrapper stops advertising the extension (its blacklist, there since the
     *    Wrapper's first commit), so DXVK's budget = the device-local heap's size;
     *  - WRAPPER_VMEM_MAX_SIZE=2560: the Wrapper reports heap 0 as 2560 MB in vkGetPhysicalDeviceMemoryProperties(2). It only rewrites
     *    the reported size: the Wrapper's vkAllocateMemory goes straight to the driver (the driver checks its own, real heap), and
     *    DXVK 2.4.1 uses the size only to reuse chunks and free empty ones sooner (dxvk_memory.cpp: never a refusal).
     * Budget then 2.5 GB, the DXGI cap stays 2048. The 12 / 16 GB Thors and release builds: nothing (exactly as before). The player's
     * Video memory cap setting off = no budget cap either.
     */
    const val BUDGET_CAP_MB = 2560
    /**
     * THE DUO'S SMALLER BUDGET (fix/duo-vbudget, 2026-12-03; the owner after the Duo's Ironforge kill: "we really need to build a fix
     * for that. its a critical stopper" and "in game settings are probably not going to be a long term fix. you need to get creative
     * and pioneer this"). Test 1561's mem.txt there: the game's graphics memory 1988 -> 2311 MB of the 2.5 GB budget it was told, then
     * free memory 620 -> 190 MB in 10 s and Android's low-memory kill. The game sizes what it keeps on the GPU to the budget it is
     * given, so the Retroid Pocket Duo (by name) gets 1536 MB: about 800 MB less held in a city, no game setting touched. The other
     * 8 GB class devices (the 8 GB Thors, the Lite) keep [BUDGET_CAP_MB]
     */
    const val BUDGET_CAP_DUO_MB = 1536
    const val BUDGET_EXT = "VK_EXT_memory_budget"
    const val ENV_VMEM = "WRAPPER_VMEM_MAX_SIZE"
    const val ENV_BLACKLIST = "WRAPPER_EXTENSION_BLACKLIST"

    /** the Retroid Pocket Duo by its name ("<manufacturer> <model>") */
    fun isDuo(deviceName: String?): Boolean = deviceName.orEmpty().contains("Pocket Duo", ignoreCase = true)

    /** an AYN Thor by its name ("<manufacturer> <model>", the manufacturer "AYN": GpuProfilePick.isAyn's rule) (pure) */
    fun isThor(deviceName: String?): Boolean =
        deviceName.orEmpty().trim().substringBefore(' ').equals("AYN", ignoreCase = true)

    /** the 8 GB class: under [DeviceTier.EIGHT_GB_MB] of RAM counted, the Thor Lite, or the Duo by name (never an unknown RAM alone) */
    fun eightGbClass(totalMb: Long, lite: Boolean, deviceName: String?): Boolean =
        totalMb in 1 until DeviceTier.EIGHT_GB_MB || lite || isDuo(deviceName)

    /** the 12 GB class (the Thor Pro, 11265 MB counted): a known RAM from [DeviceTier.EIGHT_GB_MB] to under [DeviceTier.LOW_MB], never
     *  the 8 GB class (pure) */
    fun twelveGbClass(totalMb: Long, lite: Boolean, deviceName: String?): Boolean =
        totalMb in DeviceTier.EIGHT_GB_MB until DeviceTier.LOW_MB && !eightGbClass(totalMb, lite, deviceName)

    /**
     * the budget cap in MB for this launch, null = none; always the cap setting on ([on]).
     * ISSUE 56, THE OWNER'S PICK 2026-12-18 ("GPU budget cap in releases": 3072 MB on 12 GB units, 2560 MB on 8 GB Thors, the 16 GB
     * left alone; it reverses the test-only ruling of 12-02). The 12 / 16 GB kills' reports: release builds handed the game the
     * driver's whole Vulkan budget, and the 12 GB units' GPU memory (kgsl, never reclaimable) climbed to 3.0-3.8 GB in a session past
     * the 3072 DXGI cap. So, in every build: the 8 GB class [BUDGET_CAP_MB], the 12 GB class [BUDGET_CAP_12GB_MB]. The Retroid
     * Pocket Duo keeps its own test-build budget ([BUDGET_CAP_DUO_MB]) and nothing in a release build (not a Thor: not in the
     * pick). The 16 GB Thors and an unknown RAM: none, as before. Review 12-18: the pick names the Thors, so a release build caps
     * only an AYN Thor ([isThor]); a test build keeps the 8 GB class rule of 12-02 (any device), and the 12 GB class cap is the
     * Thors' in every build (no test build capped a 12 GB device before). Another 8 / 12 GB phone's release build: none, as before.
     */
    fun budgetCapMb(totalMb: Long, lite: Boolean, deviceName: String?, testBuild: Boolean, on: Boolean): Int? = when {
        !on -> null
        isDuo(deviceName) -> if (testBuild) BUDGET_CAP_DUO_MB else null
        eightGbClass(totalMb, lite, deviceName) -> if (testBuild || isThor(deviceName)) BUDGET_CAP_MB else null
        twelveGbClass(totalMb, lite, deviceName) -> if (isThor(deviceName)) BUDGET_CAP_12GB_MB else null
        else -> null
    }

    /** why [budgetCapMb] gave a cap, for the launch line: "8 GB class" / "12 GB class" / "the Duo, test build"; null = none (pure) */
    fun budgetClass(totalMb: Long, lite: Boolean, deviceName: String?, testBuild: Boolean, on: Boolean): String? = when {
        budgetCapMb(totalMb, lite, deviceName, testBuild, on) == null -> null
        isDuo(deviceName) -> "the Duo, test build"
        eightGbClass(totalMb, lite, deviceName) -> "8 GB class"
        else -> "12 GB class"
    }

    /**
     * LIGHT 8'S TWO DXVK OPTIONS ON THE 12 GB CLASS (issue 56, the owner's pick 2026-12-18 "12 GB: Light 8 DXVK options"): fewer shader
     * compiles at once at a world or zone load, and pipelines not used lately let go over a long session, in every build, the cap
     * setting on. Only the DXVK options: the companion's own Light 8 (DeviceTier.light8: caches, holds, trims) stays the 8 GB Thors'.
     * The 16 GB Thors: as before. The 12 GB Thors only ([isThor]; review 12-18): another 12 GB phone, as before (pure)
     */
    fun light8Dxvk12(totalMb: Long, lite: Boolean, deviceName: String?, on: Boolean): Boolean =
        on && isThor(deviceName) && twelveGbClass(totalMb, lite, deviceName)

    /** the container's extra variables for [capMb] ("" = none); no spaces inside a value (the container's env string splits on them) */
    fun budgetEnv(capMb: Int?): String = if (capMb != null && capMb > 0) "$ENV_VMEM=$capMb $ENV_BLACKLIST=$BUDGET_EXT" else ""

    /** [a] and [b] as one container env string (either may be "") */
    fun joinEnv(a: String, b: String): String = listOf(a, b).filter { it.isNotEmpty() }.joinToString(" ")

    /** the launch's line (logcat + mem.log + mem.txt); [why] = what brought the cap ("12 GB class", "tight swap", ...), "" = not said */
    fun budgetLine(capMb: Int?, totalMb: Long, deviceName: String?, testBuild: Boolean, why: String = ""): String = when {
        capMb != null -> "video memory budget cap $capMb MB ($ENV_VMEM=$capMb, $BUDGET_EXT hidden; ${totalMb} MB RAM, $deviceName" +
            (if (why.isNotEmpty()) "; $why" else "") + ")"
        !testBuild && isDuo(deviceName) -> "video memory budget cap none (release build)"
        else -> "video memory budget cap none (${totalMb} MB RAM, $deviceName)"
    }

    /** the launch's budget cap reasons joined: the class's own ([budgetClass]), a tight swap, a recent low-memory kill (pure) */
    fun budgetWhy(own: String?, tightSwap: Boolean, recentKill: Boolean): String =
        listOfNotNull(own, if (tightSwap) "tight swap" else null, if (recentKill) "recent low-memory kill" else null).joinToString(", ")

    /**
     * ISSUE 687 (a 12 GB Thor Pro, 1.0.48: "Every time I enter thunderbluff the application crashes"). Its report: DS Forever itself
     * ~290 MB the whole time, but Android's swap already 3.4-3.7 of 4 GB used BEFORE the game started (other apps; our own swap 6 MB),
     * then free memory 4.8 GB -> 130 MB in about 20 s as the game loaded the city, and Android's low-memory kill (twice, 58 s and ~70 s
     * into the world). With no swap left there is nowhere for the city's load to go. A 12 GB release build hands the game the driver's
     * whole budget (no [budgetCapMb] there), and the game sizes what it keeps on the GPU to that budget ([BUDGET_CAP_MB]'s notes; on the
     * Duo the smaller budget held ~800 MB less in a city). So, read at Play: a device under [DeviceTier.LOW_MB] (the 8 and 12 GB classes)
     * whose swap has less than [TIGHT_SWAP_MB] free gets the 8 GB class's protections for THIS launch only, in every build, the player's
     * Video memory cap setting on: the budget cap ([tightBudgetMb]) and Light 8's two DXVK options. Only reported sizes change (never a
     * refused allocation) and nothing of the game's is written; a roomy swap = exactly as before.
     */
    const val TIGHT_SWAP_MB = 1024L
    const val BUDGET_CAP_12GB_MB = 3072

    /** the swap is tight at Play (pure): the 8 / 12 GB classes only, a known swap with under [TIGHT_SWAP_MB] free */
    fun tightSwap(totalMb: Long, swapTotalMb: Long, swapFreeMb: Long): Boolean =
        totalMb in 1 until DeviceTier.LOW_MB && swapTotalMb > 0 && swapFreeMb in 0 until TIGHT_SWAP_MB

    /** the budget cap a tight swap (or a recent low-memory kill, [recentLowMemKill]) brings (pure): the Duo's own, the 8 GB class's,
     *  else the 12 GB class's (the 16 GB Thors too, after a recent kill: the owner's 12-18 pick "including on 16 GB") */
    fun tightBudgetMb(totalMb: Long, lite: Boolean, deviceName: String?): Int = when {
        isDuo(deviceName) -> BUDGET_CAP_DUO_MB
        eightGbClass(totalMb, lite, deviceName) -> BUDGET_CAP_MB
        else -> BUDGET_CAP_12GB_MB
    }

    /** this launch's budget cap with the swap read (pure): a tight swap ([tight]) with the setting on takes the smaller of the two */
    fun budgetWithSwap(budgetMb: Int?, tight: Boolean, on: Boolean, totalMb: Long, lite: Boolean, deviceName: String?): Int? {
        if (!(tight && on)) return budgetMb
        val t = tightBudgetMb(totalMb, lite, deviceName)
        return if (budgetMb == null) t else minOf(budgetMb, t)
    }

    /** the launch's swap line (mem.log + mem.txt): "swap at Play: 3432 of 4096 MB used: tight, the 8 GB protections for this launch" */
    fun swapLine(swapTotalMb: Long, swapFreeMb: Long, tight: Boolean, on: Boolean): String {
        if (swapTotalMb <= 0 || swapFreeMb < 0) return "swap at Play: unknown"
        val used = "swap at Play: ${swapTotalMb - swapFreeMb} of $swapTotalMb MB used"
        return when {
            !tight -> "$used (room)"
            !on -> "$used: tight, Video memory cap off (nothing changed)"
            else -> "$used: tight (other apps hold it), the 8 GB protections for this launch (budget cap, Light 8)"
        }
    }

    /** the WCMEM lines' short part with the budget cap: "vcap 2048, vbud 2560" */
    fun short(capMb: Int?, on: Boolean, budgetMb: Int?): String = short(capMb, on) + if (budgetMb != null) ", vbud $budgetMb" else ""

    /** the WCMEM lines' short part with the launch's choices (issue 56, 12-18: every choice in the reports): "vcap 3072, vbud 3072,
     *  dx8, kill": [light8] = Light 8's DXVK options on ("dx8"), [tightSwap] "swap", [recentKill] "kill" (pure) */
    fun short(capMb: Int?, on: Boolean, budgetMb: Int?, light8: Boolean, tightSwap: Boolean, recentKill: Boolean): String =
        short(capMb, on, budgetMb) + (if (light8) ", dx8" else "") + (if (tightSwap && on) ", swap" else "") + (if (recentKill && on) ", kill" else "")

    /**
     * AFTER A MEMORY KILL: A LIGHTER NEXT LAUNCH (issue 56, the owner's pick 2026-12-18 "After a memory kill: lighter next launch"; one
     * report held three kills in 5 minutes, the player pressing Play again at once). Read at Play: Android's record of a LOW_MEMORY
     * exit of DS Forever in the last [RECENT_KILL_MS] that hit it in front or in a service (importance below
     * [LastRun.IMPORTANCE_CACHED], as while the game runs) makes THIS launch a tight one, the cap setting on: the budget cap ([tightBudgetMb]) and Light 8's
     * DXVK options, on every RAM class including the 16 GB Thors. Only reported sizes and DXVK options change; nothing of the game's.
     * 12-20: that budget was the 8 / 12 GB Thors' own, so nothing changed there; a kill's budget is now [killBudgetMb] (steps down).
     */
    const val RECENT_KILL_MS = 30L * 60_000L
    const val REASON_LOW_MEMORY = 3          // ApplicationExitInfo.REASON_LOW_MEMORY

    /** one of Android's exit records, as read (pure input) */
    data class Exit(val reason: Int, val timestamp: Long, val importance: Int, val pssKb: Long)

    /**
     * how long ago the latest qualifying low-memory exit was at [now] (ms), null = none in [RECENT_KILL_MS] (pure). Review 12-18: the
     * exit record never says the game ran, so a cached exit (importance [LastRun.IMPORTANCE_CACHED] and up: Android tidying the
     * background after a normal session, however much it held) is never a game kill; only one in front or in a service counts
     */
    fun recentLowMemKill(exits: List<Exit>, now: Long): Long? = exits
        .filter { it.reason == REASON_LOW_MEMORY && it.importance < LastRun.IMPORTANCE_CACHED }
        .map { now - it.timestamp }.filter { it in 0..RECENT_KILL_MS }.minOrNull()

    /** a recent kill makes the launch tight (pure): a kill found and a known RAM (or the Duo by name) */
    fun killTight(ageMs: Long?, totalMb: Long, deviceName: String?): Boolean = ageMs != null && (totalMb > 0 || isDuo(deviceName))

    /**
     * THE AFTER-KILL LAUNCH MADE REALLY LIGHTER (issue 56, the owner's pick 2026-12-20 "Kill budget for 8/12 GB": "Lower the video
     * memory budget after a recent kill so the lighter launch actually does something"). The 1.0.61 reports of 12-19 / 12-20 showed
     * the 12-18 rule above changed nothing on most Thors: [tightBudgetMb] is 3072 on a 12 GB Thor, the same as its own budget
     * ([budgetCapMb], the cap on), and 2560 on an 8 GB Thor, again its own; Light 8's DXVK options were already on for both. So a
     * relaunch after a kill was a normal launch, and some Thors died again and again (three kills in about four minutes on one, four
     * in 11 minutes on another). Now, the Thors only ([isThor]), the cap setting on, the budget steps down below the class's own:
     *  - one kill in [RECENT_KILL_MS]: the 12 GB class gets the 8 GB class's budget ([BUDGET_CAP_MB], 2560: run on every 8 GB Thor
     *    since 12-02), the 8 GB class 2048 ([KILL_BUDGET_8GB_MB], the size its DXGI cap already tells the game, [CAP_8GB]);
     *  - two or more (Android's own records, [recentLowMemKills]: a kill loop): one step more, the 12 GB class 2048, the 8 GB class
     *    1792 ([KILL_BUDGET_8GB_AGAIN_MB], half way from 2048 to the Duo's 1536).
     * Never under [KILL_BUDGET_FLOOR_MB] (the Duo's 1536: the smallest budget the game has been run with, test 1563 on, and it held a
     * city). The budget only changes the size the Wrapper REPORTS (never a refused allocation, [BUDGET_CAP_MB]'s notes): the game keeps
     * less on the GPU, it can still load everything. The world-entry kills of 12-20 happened with the GPU already under 3072, so this
     * mostly helps the kills minutes into a session and the loops, not every first-minute kill. The 16 GB Thors keep the 12-18 rule
     * (3072 after a kill), the Duo its own 1536, another phone [tightBudgetMb] as before. The cap setting off: nothing, as before
     * (the owner's 12-19 "Turn it on once" put it back on once on the 12 GB Thors; a player who turns it off again is left alone).
     */
    const val KILL_BUDGET_8GB_MB = 2048
    const val KILL_BUDGET_12GB_AGAIN_MB = 2048
    const val KILL_BUDGET_8GB_AGAIN_MB = 1792
    const val KILL_BUDGET_FLOOR_MB = BUDGET_CAP_DUO_MB

    /** how many qualifying low-memory exits ([recentLowMemKill]'s rule) Android kept in the last [RECENT_KILL_MS] at [now] (pure;
     *  Play reads Android's last 10 exit records, plenty for two) */
    fun recentLowMemKills(exits: List<Exit>, now: Long): Int = exits
        .count { it.reason == REASON_LOW_MEMORY && it.importance < LastRun.IMPORTANCE_CACHED && (now - it.timestamp) in 0..RECENT_KILL_MS }

    /** the budget a recent kill brings ([kills] of them in the window), null = none: no kill or an unknown RAM ([killTight]'s rule)
     *  (pure; the notes above) */
    fun killBudgetMb(totalMb: Long, lite: Boolean, deviceName: String?, kills: Int): Int? = when {
        kills <= 0 || !(totalMb > 0 || isDuo(deviceName)) -> null
        isDuo(deviceName) -> BUDGET_CAP_DUO_MB
        !isThor(deviceName) -> tightBudgetMb(totalMb, lite, deviceName)
        eightGbClass(totalMb, lite, deviceName) -> if (kills >= 2) KILL_BUDGET_8GB_AGAIN_MB else KILL_BUDGET_8GB_MB
        twelveGbClass(totalMb, lite, deviceName) -> if (kills >= 2) KILL_BUDGET_12GB_AGAIN_MB else BUDGET_CAP_MB
        else -> BUDGET_CAP_12GB_MB
    }?.coerceAtLeast(KILL_BUDGET_FLOOR_MB)

    /** this launch's budget with the recent kills (pure): the cap setting on and a kill = the smaller of [budgetMb] and [killBudgetMb] */
    fun budgetAfterKills(budgetMb: Int?, kills: Int, on: Boolean, totalMb: Long, lite: Boolean, deviceName: String?): Int? {
        if (!on) return budgetMb
        val k = killBudgetMb(totalMb, lite, deviceName, kills) ?: return budgetMb
        return if (budgetMb == null) k else minOf(budgetMb, k)
    }

    /** the launch's one line after a recent kill (mem.log + mem.txt), null = no recent kill. It says the budget really used
     *  ([budgetMb]) and what it would have been without the kill ([withoutKillMb], null = none): "low-memory kill 12 min ago: tight,
     *  for this launch only: video memory budget 2560 MB (3072 MB without the kill), Light 8's DXVK options" (pure) */
    fun killLine(ageMs: Long?, kills: Int, tight: Boolean, on: Boolean, budgetMb: Int?, withoutKillMb: Int?): String? {
        if (ageMs == null) return null
        val head = if (kills >= 2) "$kills low-memory kills in ${RECENT_KILL_MS / 60_000L} min, the latest ${ageMs / 60_000L} min ago"
            else "low-memory kill ${ageMs / 60_000L} min ago"
        val without = (if (withoutKillMb != null) "$withoutKillMb MB" else "none") + if (kills >= 2) " without the kills" else " without the kill"
        return when {
            !tight -> "$head: RAM unknown (nothing changed)"
            !on -> "$head: Video memory cap off (nothing changed)"
            budgetMb == null -> "$head: tight, for this launch only: Light 8's DXVK options"
            else -> "$head: tight, for this launch only: video memory budget $budgetMb MB ($without), Light 8's DXVK options"
        }
    }
}

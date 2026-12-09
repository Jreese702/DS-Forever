package com.jrees.wowcompanion

import java.io.File

/**
 * THE GAME'S Config.wtf AND .flavor.info FOR THE CLIENT THE FOLDER RUNS (moved out of the launcher's WoWForeverScreen at the launch switch,
 * 2026-10-21, so it is tested off-device). For the launch client (wowf, _forever_): portal = the install's region (.build.info Branch,
 * "us" by default) and agentUID "wowf"; the beta's "test" portal and its agentUID are never carried into a launch folder. No credential
 * is ever written here (sign-in is NativeLogin's login.txt). Both files are replaced whole (temp, then rename).
 */
object GameConfigWtf {
    /** Config.wtf's defaults for [product]: its portal (the beta's "test", else the install's region) and agentUID, then the rest */
    fun configDefaults(product: WowProduct, row: Map<String, String>?, region: String? = null): Map<String, String> =
        linkedMapOf("portal" to "\"${portalOf(product, row, region)}\"", "agentUID" to "\"${product.code}\"") + CONFIG_DEFAULTS

    /** the portal for [product]: the beta's own, else the login portal of the region (the choice, else the install's Branch; Taiwan -> kr) */
    private fun portalOf(product: WowProduct, row: Map<String, String>?, region: String?): String =
        product.portal ?: GameRegion.portal(region ?: product.portalFor(row))

    private val CONFIG_DEFAULTS = linkedMapOf(
        "gxApi" to "\"D3D11\"",
        "textLocale" to "\"enUS\"",
        "audioLocale" to "\"enUS\"",
        "gxMaximize" to "\"1\"",
        "gxWindowedResolution" to "\"1920x1080\"",
        "graphicsQuality" to "\"0\"",
        "ResampleQuality" to "\"0\"",
        "RenderScale" to "\"1\"",
        "farclip" to "\"1200\"",
        "horizonClip" to "\"1200\"",
        "RAIDfarclip" to "\"1200\"",
        "RAIDhorizonClip" to "\"1200\"",
        "shadowMode" to "\"0\"",
        "graphicsShadowQuality" to "\"0\"",
        "raidGraphicsShadowQuality" to "\"0\"",
        "worldBaseMip" to "\"0\"",
        "RAIDworldBaseMip" to "\"0\"",
        "graphicsTextureResolution" to "\"2\"",
        "raidGraphicsTextureResolution" to "\"2\"",
        "componentTextureLevel" to "\"0\"",
        "RAIDcomponentTextureLevel" to "\"0\"",
        "entityShadowFadeScale" to "\"0\"",
        "refraction" to "\"0\"",
        "groundEffectDensity" to "\"16\"",
        "GamePadEnable" to "\"1\"",
        "InputDeviceInterfaceStyle" to "\"1\"",
    )

    /**
     * LOW-MEMORY GRAPHICS (Settings.lowMemGraphics): the textures at the older, smaller defaults (the LEGACY values: the game's own
     * texture memory sits in the Thor's shared RAM, and the 8 / 12 GB Thors were being killed for memory while the game ran). Written at
     * every start while the setting is on; off, the keys still at these values go back to the current defaults once ([LOW_MEMORY_ON]).
     */
    val LOW_MEMORY_GRAPHICS = linkedMapOf(
        "worldBaseMip" to "\"2\"",
        "RAIDworldBaseMip" to "\"2\"",
        "graphicsTextureResolution" to "\"0\"",
        "raidGraphicsTextureResolution" to "\"0\"",
        "componentTextureLevel" to "\"1\"",
        "RAIDcomponentTextureLevel" to "\"1\"",
    )

    /**
     * THE PLAYER'S CHOICE WINS (issue 652, "DS Forever keeps resetting certain settings": Texture quality back to Low and Resample
     * quality back to Point at every launch; the owner's ruling 2026-12-02, "Player's choice wins"). For these keys DS Forever keeps a
     * record of the value IT last wrote ([CONFIG_OURS], beside Config.wtf); at the next start a key the game now holds at another value,
     * or no longer holds at all (the game drops a setting it holds at its own default), was picked by the player in the game's options,
     * and is never written again: neither Low-memory graphics' smaller textures ([LOW_MEMORY_GRAPHICS], as the 8 GB cuts already keep
     * the player's own values) nor a default added because the line is missing (ResampleQuality's Point, RenderScale). A default is
     * written only where the player never set the key AND DS Forever never wrote it before. Texture keys go by the game's menu: a
     * player's change to one key of a group ([TEXTURE_GROUPS]) is their Texture pick for the whole group. Turning Low-memory graphics
     * on again (Settings) is the player's own choice too: its first start writes the smaller textures once more.
     */
    private val ONCE_KEYS: List<String> = listOf("ResampleQuality", "RenderScale") + LOW_MEMORY_GRAPHICS.keys
    private val TEXTURE_GROUPS = listOf(
        listOf("graphicsTextureResolution", "worldBaseMip", "componentTextureLevel"),
        listOf("raidGraphicsTextureResolution", "RAIDworldBaseMip", "RAIDcomponentTextureLevel"))

    /** what DS Forever last wrote for [ONCE_KEYS] (WTF/, beside Config.wtf; [savedText]): the value, "-" no line, [PLAYERS] the player's */
    const val CONFIG_OURS = ".dsf-config-ours"
    /** the record's word for a key the player picked in the game: never written again */
    const val PLAYERS = "*"
    /** the record's word for a texture key Forever Smart Graphics held (graphicsAside): neither ours nor the player's, ours again after */
    const val ASIDE = "~"

    /** [lines]' values of [ONCE_KEYS] in our spelling (the file's spelling in any case; the last line wins). Pure */
    internal fun onceValues(lines: List<String>): Map<String, String> {
        val out = HashMap<String, String>()
        for (l in lines) {
            val p = l.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2) ?: continue
            if (p.size != 2) continue
            val k = ONCE_KEYS.firstOrNull { it.equals(p[0], ignoreCase = true) } ?: continue
            out[k] = p[1].trim()
        }
        return out
    }

    /** two Config.wtf values are the same setting ("1" = "\"1\"" = "1.000"); null = no line. Pure */
    internal fun sameValue(a: String?, b: String?): Boolean {
        if (a == null || b == null) return a == b
        val x = a.trim().trim('"').trim(); val y = b.trim().trim('"').trim()
        if (x == y) return true
        val dx = x.toDoubleOrNull(); val dy = y.toDoubleOrNull()
        return dx != null && dy != null && dx == dy
    }

    /**
     * The [ONCE_KEYS] the player picked in the game (issue 652). [rec] = [CONFIG_OURS] (null: none yet, a folder from before this
     * rule), [now] = [onceValues] of Config.wtf as the game left it, [lowMem] = Low-memory graphics writes this start, [lowStart] = it
     * was off at the last start (the player turned it on: its textures are written once more), [lowWasOn] = the last start wrote the
     * smaller textures, [ranBefore] = DS Forever's start has run in this folder before (#293's marker). Pure
     */
    internal fun playersOf(rec: Map<String, String?>?, now: Map<String, String>, lowMem: Boolean, lowStart: Boolean,
                           lowWasOn: Boolean, ranBefore: Boolean): Set<String> {
        val out = LinkedHashSet<String>()
        for (k in ONCE_KEYS) {
            val low = if (lowMem) LOW_MEMORY_GRAPHICS[k] else null
            val v = now[k]
            val theirs = when {
                low != null && lowStart -> false
                rec != null && rec.containsKey(k) -> when (val r = rec[k]) {
                    PLAYERS -> true
                    ASIDE -> false
                    null -> v != null                       // we left no line; one there now was set in the game
                    else -> !sameValue(v, r)                // another value, or the line gone (the game's own default) = the player's
                }
                // no record yet: Low-memory graphics wrote its value at the last start, so another value (or none) is the player's
                low != null -> lowWasOn && !sameValue(v, low)
                // every start since #293 added every missing default: a default missing now was dropped by the game (the player's pick)
                else -> v == null && ranBefore
            }
            if (theirs) out += k
        }
        for (g in TEXTURE_GROUPS) if (g.any { it in out }) out += g
        return out
    }

    /** [lines] without the default lines an older start appended under another spelling (the case-sensitive check before issue 652):
     *  a line exactly "SET <our key> <our value>" after a line of the same key in another spelling goes. Pure */
    internal fun dropOurDuplicates(lines: List<String>, ours: Map<String, String>): List<String> {
        val seen = HashMap<String, String>()                                 // lower-case key -> first spelling
        return lines.filter { line ->
            val p = line.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2)
            if (p == null || p.size != 2) return@filter true
            val first = seen.getOrPut(p[0].lowercase()) { p[0] }
            !(first != p[0] && ours[p[0]] == p[1].trim() && line.trim() == "SET ${p[0]} ${ours[p[0]]}")
        }
    }

    /**
     * LOW-MEMORY GRAPHICS ON THE 8 GB THORS (test build 1489, the user's pick 2026-11-18, #56: "Low-memory graphics on 8 GB Thors ONLY
     * also lowers view distance, particle/spell density and shadows on top of today's texture settings ... only while the player's
     * Low-memory graphics is on, and a player's own saved values for those keys must not be overwritten when they turn it off again"):
     * written at every start while both hold ([ensure]'s lowMemory8). The keys and values are the PC client's (graphics menu cvars and
     * the ones under them). #56 G2 (2026-11-19): the names and ranges checked against Blizzard's own settings definitions
     * (Blizzard_Settings_Shared GraphicsOverrides / Blizzard_SettingsDefinitions_Shared Graphics.lua): graphicsViewDistance and
     * raidGraphicsViewDistance a 0-9 slider (1 = its second step), graphicsParticleDensity / raid 0-5 (0 = off, 1 = Low),
     * graphicsSpellDensity / raid 0-2 (0 = Minimal), graphicsShadowQuality / raid 0-5 (0 = Low); the client writes these keys itself
     * (the 12 / 16 GB reports' Config.wtf hold graphicsViewDistance, particleDensity, raidGraphicsParticleDensity, raidGraphicsSpellDensity
     * that DS Forever never wrote there), so they are its own. Also on the 12 GB Pro from #56 G2 ([ensure]'s lowMemory8).
     * What each key held before the first such start is kept beside Config.wtf ([LOW_MEMORY_8GB_SAVED]); at the first start without
     * them, every key still at our value gets exactly that back (a key that was not in the file goes again), a key the player changed
     * in the game since stays theirs, and the record goes.
     */
    val LOW_MEMORY_8GB = linkedMapOf(
        "graphicsViewDistance" to "\"1\"",
        "raidGraphicsViewDistance" to "\"1\"",
        "farclip" to "\"800\"",
        "horizonClip" to "\"800\"",
        "RAIDfarclip" to "\"800\"",
        "RAIDhorizonClip" to "\"800\"",
        "graphicsParticleDensity" to "\"1\"",
        "raidGraphicsParticleDensity" to "\"1\"",
        "particleDensity" to "\"10\"",
        "graphicsSpellDensity" to "\"0\"",
        "raidGraphicsSpellDensity" to "\"0\"",
        "graphicsShadowQuality" to "\"0\"",
        "raidGraphicsShadowQuality" to "\"0\"",
        "shadowMode" to "\"0\"",
    )

    /** what [LOW_MEMORY_8GB]'s keys held before DS Forever lowered them (WTF/, beside Config.wtf): "key<TAB>value", [ABSENT] = no line */
    const val LOW_MEMORY_8GB_SAVED = ".dsf-low-memory-8gb-saved"
    private const val ABSENT = "-"

    /** the record's text for [saved] (pure: the tests) */
    internal fun savedText(saved: Map<String, String?>): String = saved.entries.joinToString("") { (k, v) -> "$k\t${v ?: ABSENT}\n" }
    /** [text] back as the record (pure: the tests); a line it cannot read is left out */
    internal fun savedOf(text: String): LinkedHashMap<String, String?> = LinkedHashMap<String, String?>().apply {
        for (l in text.lines()) {
            val i = l.indexOf('\t'); if (i <= 0) continue
            val v = l.substring(i + 1); put(l.substring(0, i), v.takeIf { it != ABSENT })
        }
    }
    private fun low8Key(key: String): String? = LOW_MEMORY_8GB.keys.firstOrNull { it.equals(key, ignoreCase = true) }

    /**
     * Rewritten at every start whatever the folder holds. #305 (1.0.32: "controls not working on bottom screen"; its pad said the game's
     * screen was 1542x1080 on the 1920x1080 top screen, so TapBridge refused every tap): the user's pick 2026-11-16, "force the game to
     * fill the top screen at EVERY start" - gxMaximize 1 and gxWindowedResolution the game screen's size ([ensure]'s screen). Both were
     * written only when missing before, so a folder's own windowed size stayed.
     * #489 (1.0.33: "Resolution Scaling setting not being saved"): RenderScale is NOT forced any more - the user, 2026-11-18: "only set it
     * once / only when the player hasn't chosen, never overwrite the player's own value". It is still a default ([CONFIG_DEFAULTS]): a
     * new Config.wtf gets it and a file without the line gets it added; a value the player picked in the game's options stays.
     */
    // ResampleQuality is no longer forced (still a default, [CONFIG_DEFAULTS]), so the game's own FSR 1.0 (ResampleQuality 3) can upscale a
    // RenderScale below 1 (PR 615, based on a pull request by RenaeTheRaven)
    private val FORCED_CONFIG_KEYS = listOf("gxApi", "GamePadEnable", "InputDeviceInterfaceStyle",
        "gxMaximize", "gxWindowedResolution")

    /**
     * THE OLD DEFAULTS, put right ONCE PER GAME FOLDER (#293, 1.0.32: settings that do not stay; the user's pick 2026-11-16: the rewrite
     * "runs ONCE per game folder (a marker), never again, so a player's own in-game pick sticks"). Until then it ran at every start and
     * turned back a player's own pick that equals an old value (Texture Resolution Low = graphicsTextureResolution 0, farclip 3000). The
     * marker [LEGACY_DONE] sits beside Config.wtf (as SvKeep's carry-over marker), so a copied folder keeps it; a new Config.wtf gets it
     * at once (it holds the current defaults: nothing to put right).
     */
    private val LEGACY_CONFIG_VALUES = mapOf(
        "farclip" to "\"3000\"",
        "horizonClip" to "\"3000\"",
        "RAIDfarclip" to "\"3000\"",
        "RAIDhorizonClip" to "\"3000\"",
        "worldBaseMip" to "\"2\"",
        "RAIDworldBaseMip" to "\"2\"",
        "graphicsTextureResolution" to "\"0\"",
        "raidGraphicsTextureResolution" to "\"0\"",
        "componentTextureLevel" to "\"1\"",
        "RAIDcomponentTextureLevel" to "\"1\"",
    )

    /** #293: the legacy values' rewrite has run in this folder (WTF/, beside Config.wtf) */
    const val LEGACY_DONE = ".dsf-legacy-values-done"

    /**
     * #293: DS Forever's low-memory textures are in this folder's Config.wtf (there while the setting is on). With the legacy rewrite run
     * once only, the setting's Off needs its own word: the keys still at the low-memory values go back to the defaults once, at the
     * first start with the setting off, and the marker goes. A player's own pick after that is never turned back.
     */
    const val LOW_MEMORY_ON = ".dsf-low-memory-textures"

    /** a game screen's size as Config.wtf's gxWindowedResolution wants it ("1920x1080", landscape), null when unusable. Pure */
    fun screenSize(w: Int, h: Int): String? = if (w <= 0 || h <= 0) null else "${maxOf(w, h)}x${minOf(w, h)}"

    /**
     * [root]'s Config.wtf and .flavor.info for [product] (its .build.info row [row]): a new file gets every default; an existing one
     * gets the forced keys, the old defaults' new values (once per folder: #293) and the missing keys. For the launch client a beta
     * portal ("test") or another client's agentUID is set right too (a _forever_ folder made from a beta copy would otherwise sign in to
     * the closed beta).
     */
    fun ensure(root: File, product: WowProduct, row: Map<String, String>?, region: String? = null, lowMemory: Boolean = false,
               askAccount: Boolean = false, screen: String? = null, lowMemory8: Boolean = false, accountPick: String? = null,
               graphicsAside: Boolean = false, resample: Resample? = null, reticleTooltip: Boolean = true): List<String> {
        // [reticleTooltip]: Settings.reticleTooltip (issue 566) - GamePadCursorCentering 1 on, no line off ([withCentering])
        // [graphicsAside]: Forever Smart Graphics is in charge (the owner, 2026-12-01: "It takes over"; SmartGraphics): the low-memory
        // graphics ([LOW_MEMORY_GRAPHICS], [LOW_MEMORY_8GB]) step aside - neither written nor given back, their record and marker
        // left as they are for the first start without it (then exactly as before). Every other key as ever. Since 2026-12-03 (the user:
        // Smart Graphics affects "only the frame limit when smart mode is on") the launcher passes SmartGraphics.lowMemAside: false, so
        // a start after the 12-01 rule comes back exactly as "the first start without it"
        val lowMem = lowMemory && !graphicsAside
        // [accountPick]: the user's ruling 2026-11-20 (A): with "Remembered" ([askAccount] false), the player's last-picked game account
        // (Settings.gameAccountPick, learned by [accountPickIn]) marked "!" in accountList ([markAccount]); null or unusable = no write.
        // Returns the NAMES of the account keys cleared (Ask) or marked (Remembered), never a value
        // [lowMemory8]: the Thor is an 8 GB or (#56 G2, 2026-11-19) 12 GB model (DeviceTier.lowMemCuts): with [lowMemory] on,
        // [LOW_MEMORY_8GB] too (the name stays: its record file is on the players' devices)
        // [region]: the player's choice (GameRegion; 2026-11-07, an EU account on a US-set device): it replaces any portal but the beta's
        // [lowMemory]: Settings.lowMemGraphics - the smaller textures over the defaults
        // [askAccount]: Settings.gameAccountAsk (#47) - the game's remembered game-account choice cleared ([forgetAccountChoice]);
        // returns the NAMES of the keys cleared (never a value: a value is an account name)
        // [screen]: #305, the size of the screen the game shows on ([screenSize]: the Thor's top screen, the game's own with Swap
        // screens), its gxWindowedResolution at every start; null or not "WxH" = 1920x1080
        val size = screen?.takeIf { SIZE.matches(it) }
        val low8 = lowMem && lowMemory8
        val baseDefaults = configDefaults(product, row, if (product.portal == null) region else null)
        val defaults = baseDefaults.let { d ->
            if (lowMem || size != null) LinkedHashMap(d).apply {
                if (lowMem) putAll(LOW_MEMORY_GRAPHICS)
                if (low8) putAll(LOW_MEMORY_8GB)
                if (size != null) put("gxWindowedResolution", "\"$size\"")
            } else d
        }
        val flavorDir = File(root, product.flavorDir)
        flavorDir.mkdirs()
        val flavorInfo = File(flavorDir, ".flavor.info")
        if (!flavorInfo.exists()) {
            WowSwitch.replace(flavorInfo, "Product Flavor!STRING:0\n${product.code}\n".toByteArray())
        }
        val configWtf = File(flavorDir, "WTF/Config.wtf")
        // Reset settings while the game ran (2026-11-19): the recorded originals back first; this start's own rules then apply as ever
        File(configWtf.parentFile, RESET_RESTORE).takeIf { it.exists() }?.let { m -> runCatching { restoreOriginals(configWtf.parentFile!!) }; m.delete() }
        val legacyDone = File(configWtf.parentFile, LEGACY_DONE)
        val lowOn = File(configWtf.parentFile, LOW_MEMORY_ON)
        val saved8File = File(configWtf.parentFile, LOW_MEMORY_8GB_SAVED)
        // B (the user's ruling 2026-11-20): the server's WORK_OPTIMS value, for the launch client only, only where Config.wtf has none
        val workOptims = product.portal == null
        val workOptimsFile = File(configWtf.parentFile, WORK_OPTIMS_SAVED)
        val pick = if (askAccount) null else cleanAccountLabel(accountPick)
        val oursFile = File(configWtf.parentFile, CONFIG_OURS)
        // feat/recommended-settings: FidelityFX asked (or its Undo), the saved record of what the file held before ([resampleStep])
        val resampleFile = File(configWtf.parentFile, RESAMPLE_SAVED)
        val resampleSaved = if (resample != null && resampleFile.exists()) runCatching { savedOf(resampleFile.readText()) }.getOrNull() else null
        if (!configWtf.exists()) {
            // a new file's own values were the defaults (a key with none: no line)
            if (low8) {
                configWtf.parentFile?.mkdirs()
                WowSwitch.replace(saved8File, savedText(LOW_MEMORY_8GB.keys.associateWith { baseDefaults[it] }).toByteArray())
            }
            if (workOptims) {
                configWtf.parentFile?.mkdirs()
                WowSwitch.replace(workOptimsFile, savedText(mapOf(WORK_OPTIMS_KEY to null)).toByteArray())
            }
            val baseLines = defaults.entries.map { "SET ${it.key} ${it.value}" } +
                listOfNotNull(WORK_OPTIMS_LINE.takeIf { workOptims }, pick?.let { "SET $ACCOUNT_LIST \"${accountListValue(null, it)}\"" })
            // feat/recommended-settings: a new file with FidelityFX asked: its own value (the default) kept for the Undo first
            val step0 = resample?.let { resampleStep(it, baseLines, onceValues(baseLines)[RESAMPLE_KEY], null, resampleSaved) }
            step0?.save?.let { sv -> if (!resampleFile.exists()) { configWtf.parentFile?.mkdirs(); WowSwitch.replace(resampleFile, savedText(sv).toByteArray()) } }
            val newLines = withCentering(step0?.lines ?: baseLines, reticleTooltip)
            WowSwitch.replace(configWtf, (newLines.joinToString("\n") + "\n").toByteArray())
            // issue 652: what we wrote, so a later different value is the player's (after Config.wtf: a stop between finds no record)
            runCatching { WowSwitch.replace(oursFile, savedText(oursRecord(onceValues(newLines), emptySet(), null, graphicsAside).also { r ->
                if (step0?.recSet == true) r[RESAMPLE_KEY] = step0.rec }).toByteArray()) }
            if (step0?.drop == true) runCatching { resampleFile.delete() }
            markers(legacyDone, lowOn, lowMem, keepLow = graphicsAside)
            return if (pick != null) listOf(ACCOUNT_LIST) else emptyList()      // a new file remembers no account but the pick
        }
        val legacyDue = !legacyDone.exists()
        val lowOff = !lowMem && !graphicsAside && lowOn.exists()       // the setting turned off since a start that wrote the smaller textures
        val otherAgents = WowProduct.values().filter { it != product }.map { "\"${it.code}\"" }
        val betaPortal = WowProduct.values().mapNotNull { it.portal }.map { "\"$it\"" }

        val original = configWtf.readLines().filterNot { it.startsWith("SET ResampleSharpness", ignoreCase = true) }
        // issue 652: a default line an older start appended under our spelling beside the game's own goes (the game's value stays)
        val read = dropOurDuplicates(original, defaults)
        val (kept, cleared) = if (askAccount) forgetAccountChoice(read)
            else if (pick != null) markAccount(read, pick).let { m -> m to (if (m != read) listOf(ACCOUNT_LIST) else emptyList()) }
            else read to emptyList()
        // issue 652 (the owner's ruling 2026-12-02, "Player's choice wins"): the keys the player picked in the game since our last write
        val oursRec = if (oursFile.exists()) runCatching { savedOf(oursFile.readText()) }.getOrNull() else null
        val players = if (graphicsAside) playersOf(oursRec, onceValues(kept), false, false, false, legacyDone.exists())
                          .filterTo(HashSet()) { it !in LOW_MEMORY_GRAPHICS || oursRec?.get(it) == PLAYERS }
            else playersOf(oursRec, onceValues(kept), lowMem, lowMem && !lowOn.exists(), lowOn.exists(), legacyDone.exists())
        // test build 1489: the 8 GB keys' own values, kept once before the first start that lowers them; given back once it is off
        val saved8 = if (saved8File.exists()) runCatching { savedOf(saved8File.readText()) }.getOrNull() ?: LinkedHashMap() else null
        val restore8 = !low8 && saved8 != null && !graphicsAside
        if (low8) {
            val now = LinkedHashMap<String, String>()
            for (line in kept) {
                val parts = line.takeIf { it.startsWith("SET ", ignoreCase = true) }?.removePrefix("SET ")?.trim()?.split(" ", limit = 2)
                if (parts?.size == 2) low8Key(parts[0])?.let { k -> if (k !in now) now[k] = parts[1] }
            }
            val rec = saved8 ?: LinkedHashMap()
            var grew = false
            for (k in LOW_MEMORY_8GB.keys) if (!rec.containsKey(k)) {
                // the value this start would have left without the 8 GB keys (the old defaults' fix included)
                rec[k] = now[k]?.let { if (legacyDue && LEGACY_CONFIG_VALUES[k] == it) baseDefaults[k] else it } ?: baseDefaults[k]
                grew = true
            }
            // before Config.wtf: a stop between the two finds the record, never our values without one
            if (grew || saved8 == null) WowSwitch.replace(saved8File, savedText(rec).toByteArray())
        }
        val existingKeys = mutableSetOf<String>()
        val updated = kept.mapNotNull { line ->
            val parts = line.takeIf { it.startsWith("SET ", ignoreCase = true) }?.removePrefix("SET ")?.trim()?.split(" ", limit = 2)
            if (parts?.size != 2) return@mapNotNull line
            val (key, value) = parts
            existingKeys.add(key.lowercase())
            val forcedKey = FORCED_CONFIG_KEYS.firstOrNull { it.equals(key, ignoreCase = true) }
            val texKey = LOW_MEMORY_GRAPHICS.keys.firstOrNull { it.equals(key, ignoreCase = true) }
            // issue 652: a texture key the player picked in the game is theirs - never lowered, never put back
            val lowKey = if (lowMem) texKey?.takeIf { it !in players } else null
            val key8 = low8Key(key)
            when {
                forcedKey != null && value != defaults.getValue(forcedKey) -> "SET $forcedKey ${defaults.getValue(forcedKey)}"
                lowKey != null -> "SET $lowKey ${LOW_MEMORY_GRAPHICS.getValue(lowKey)}"
                low8 && key8 != null -> "SET $key8 ${LOW_MEMORY_8GB.getValue(key8)}"
                // off again: still at our value = the player's own value back exactly (no line before = none now); changed in game = theirs
                restore8 && key8 != null && saved8!!.containsKey(key8) && value == LOW_MEMORY_8GB.getValue(key8) ->
                    saved8[key8]?.let { "SET $key8 $it" }
                legacyDue && LEGACY_CONFIG_VALUES[key] == value -> "SET $key ${defaults.getValue(key)}"
                lowOff && texKey != null && texKey !in players && LOW_MEMORY_GRAPHICS.getValue(texKey) == value ->
                    "SET $key ${defaults.getValue(texKey)}"
                key.equals("portal", ignoreCase = true) && product.portal == null && value in betaPortal -> "SET portal ${defaults.getValue("portal")}"
                key.equals("portal", ignoreCase = true) && product.portal == null && region != null &&
                    !value.trim('"').equals(GameRegion.portal(region), ignoreCase = true) -> "SET portal ${defaults.getValue("portal")}"
                // a "tw" portal does not exist (the user, 2026-11-11: regions fix): Taiwan signs in through kr, choice or not
                key.equals("portal", ignoreCase = true) && product.portal == null &&
                    value.trim('"').lowercase() in GameRegion.DEAD_PORTALS -> "SET portal ${defaults.getValue("portal")}"
                key.equals("agentUID", ignoreCase = true) && value in otherAgents -> "SET agentUID ${defaults.getValue("agentUID")}"
                else -> line
            }
            // issue 652: missing = in no spelling (the game writes e.g. GxMaximize), and never a key the player picked (its line gone)
        } + defaults.filterKeys { it.lowercase() !in existingKeys && it !in players }.map { (k, v) -> "SET $k $v" }.let { added ->
            // B: only when missing - a value the game saved from the server is its own (newer than ours) and stays
            if (workOptims && existingKeys.none { it.equals(WORK_OPTIMS_KEY, ignoreCase = true) }) {
                // the record first (no line before = "-"): a stop between the two finds the record, never our line without one
                if (!workOptimsFile.exists()) runCatching { WowSwitch.replace(workOptimsFile, savedText(mapOf(WORK_OPTIMS_KEY to null)).toByteArray()) }
                added + WORK_OPTIMS_LINE
            } else added
        }

        // feat/recommended-settings: FidelityFX asked (ResampleQuality 3, the player's own pick by the button), or its Undo; what the
        // file and the record held before is saved first (a stop between the two finds the record, never our line without one)
        val step = resample?.let { resampleStep(it, updated, onceValues(kept)[RESAMPLE_KEY], oursRec, resampleSaved) }
        step?.save?.let { sv -> if (!resampleFile.exists()) WowSwitch.replace(resampleFile, savedText(sv).toByteArray()) }
        val written = withCentering(step?.lines ?: updated, reticleTooltip)
        if (written != original) {
            WowSwitch.replace(configWtf, (written.joinToString("\n") + "\n").toByteArray())
        }
        // issue 652: what we left in Config.wtf now (after it: a stop between the two compares against the last record, never ahead)
        oursRecord(onceValues(written), players, oursRec, graphicsAside).also { r -> if (step?.recSet == true) r[RESAMPLE_KEY] = step.rec }.let { r ->
            if (r != oursRec) runCatching { WowSwitch.replace(oursFile, savedText(r).toByteArray()) }
        }
        if (step?.drop == true) runCatching { resampleFile.delete() }       // after Config.wtf and the record
        if (restore8) runCatching { saved8File.delete() }          // after Config.wtf: a stop between the two gives them back once more
        markers(legacyDone, lowOn, lowMem, keepLow = graphicsAside)             // after Config.wtf: a stop between the two only runs the rewrite once more
        return cleared
    }

    private val SIZE = Regex("[1-9][0-9]{2,4}x[1-9][0-9]{2,4}")

    /**
     * TOOLTIP AT THE RETICLE (issue 566, Settings.reticleTooltip): the game's GamePadCursorCentering ("When using GamePad, center the
     * cursor"). [on]: the first line in any spelling set to "1" (added when missing), any other dropped; off: every line goes (the
     * game's default). GamePadCursorCenteredEmulation (mouse clicks at the centre) is never written. Pure
     */
    const val CENTERING_KEY = "GamePadCursorCentering"
    internal fun withCentering(lines: List<String>, on: Boolean): List<String> {
        var done = false
        val out = lines.mapNotNull { l ->
            val k = l.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2)?.firstOrNull()
            if (k == null || !k.equals(CENTERING_KEY, ignoreCase = true)) l
            else if (done || !on) null
            else { done = true; "SET $CENTERING_KEY \"1\"" }
        }
        return if (on && !done) out + "SET $CENTERING_KEY \"1\"" else out
    }

    /**
     * RESAMPLE QUALITY FIDELITYFX (feat/recommended-settings; the user, 2026-12-06: "I have tried a different in game setting for resample
     * quality, fidelity fx seems good"; then the pick "Add the write path"): Use recommended settings asks for the game's own FSR 1.0,
     * ResampleQuality 3 (PR 615's "the game's own FSR 1.0 (ResampleQuality 3)"), written here at the next start ([ensure]'s resample,
     * the game closed) as the player's own pick: the line is set and the record ([CONFIG_OURS]) says it is ours, so a later change in the
     * game's options is the player's (issue 652) and stays. What the file and the record held before is kept beside Config.wtf
     * ([RESAMPLE_SAVED], the first ask only); the Undo's [RESTORE] gives exactly that back (the line's value, or no line) while the line
     * still holds FidelityFX - a value the player picked in the game since stays theirs - and the saved record goes.
     * Settings.resampleAsk holds the ask until a start takes it. No add-on writes it.
     */
    enum class Resample { FSR, RESTORE }
    const val RESAMPLE_KEY = "ResampleQuality"
    const val RESAMPLE_FSR = "\"3\""
    const val RESAMPLE_SAVED = ".dsf-resample-saved"
    /** the saved record's two entries: the line's value as the game left it, the [CONFIG_OURS] entry ([NO_RECORD] = none) */
    private const val SAVED_LINE = "line"
    private const val SAVED_REC = "record"
    private const val NO_RECORD = "?"

    /** [lines] with ResampleQuality at [value] (null = no line): the first line in any spelling set, any other one dropped. Pure */
    internal fun withResample(lines: List<String>, value: String?): List<String> {
        var done = false
        val out = lines.mapNotNull { l ->
            val k = l.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2)?.firstOrNull()
            if (k == null || !k.equals(RESAMPLE_KEY, ignoreCase = true)) l
            else if (done || value == null) null
            else { done = true; "SET $RESAMPLE_KEY $value" }
        }
        return if (!done && value != null) out + "SET $RESAMPLE_KEY $value" else out
    }

    /**
     * [ask] on the lines this start leaves ([lines]; [before] the value as the game left it, [rec] the record before this start), pure:
     * the lines to write, the record entry to keep (null = as computed; a value, or [NO_RECORD]'s null via [recKeep]), the saved record
     * to write (null = none to write), and whether the saved record goes
     */
    internal data class ResampleStep(val lines: List<String>, val rec: String?, val recSet: Boolean, val save: Map<String, String?>?, val drop: Boolean)
    internal fun resampleStep(ask: Resample, lines: List<String>, before: String?, rec: Map<String, String?>?, saved: Map<String, String?>?): ResampleStep =
        when (ask) {
            Resample.FSR -> ResampleStep(withResample(lines, RESAMPLE_FSR), RESAMPLE_FSR, true,
                // the first ask keeps what the player had; a second before an Undo keeps that same record
                saved ?: linkedMapOf(SAVED_LINE to before, SAVED_REC to (if (rec != null && rec.containsKey(RESAMPLE_KEY)) rec[RESAMPLE_KEY] ?: ABSENT_REC else NO_RECORD)),
                false)
            Resample.RESTORE -> when {
                saved == null || !saved.containsKey(SAVED_LINE) -> ResampleStep(lines, null, false, null, saved != null)
                // the player picked another value in the game since: theirs, it stays. No line = still FidelityFX: it is the game's own
                // default, and the game drops a line held at its default when it saves (ConfigPlayerWinsTest)
                before != null && !sameValue(before, RESAMPLE_FSR) -> ResampleStep(lines, null, false, null, true)
                else -> {
                    val r = saved[SAVED_REC]
                    ResampleStep(withResample(lines, saved[SAVED_LINE]), if (r == ABSENT_REC) null else r, r != null && r != NO_RECORD, null, true)
                }
            }
        }
    /** the saved record's word for a record entry "no line" (the record's own null) */
    private const val ABSENT_REC = "~none"

    /** [CONFIG_OURS] after a start: [PLAYERS] for the player's keys, else the value left in Config.wtf ([after]; null = no line);
     *  with Smart Graphics in charge ([aside]) a texture key is [ASIDE] unless it was already the player's ([prev]). Pure */
    internal fun oursRecord(after: Map<String, String>, players: Set<String>, prev: Map<String, String?>?, aside: Boolean): LinkedHashMap<String, String?> =
        LinkedHashMap<String, String?>().apply {
            for (k in ONCE_KEYS) put(k, when {
                aside && k in LOW_MEMORY_GRAPHICS -> if (prev?.get(k) == PLAYERS) PLAYERS else ASIDE
                k in players -> PLAYERS
                else -> after[k]
            })
        }

    /** Reset settings pressed while the game ran: [ensure] gives the recorded originals back first at the next start (WTF/, beside
     *  Config.wtf) */
    const val RESET_RESTORE = ".dsf-reset-restore"

    /**
     * RESET SETTINGS GIVES BACK WHAT DS FOREVER CHANGED (the user, 2026-11-19: "It ALSO restores only the game settings DS Forever itself
     * changed, back to the player's saved originals ... Nothing else in the game is touched"): the sets DS Forever records the player's
     * own values for ([RECORDS]): [LOW_MEMORY_8GB] ([LOW_MEMORY_8GB_SAVED]) and, from 2026-11-20 (B), [WORK_OPTIMS_KEY] ([WORK_OPTIMS_SAVED]).
     * Each key still at DS Forever's value gets exactly the recorded value back (a key that had no line goes again); a key the player
     * or the game changed since stays theirs; the record goes. No record = nothing written. Never while the game runs (the caller:
     * [RESET_RESTORE] instead). Returns the keys given back.
     */
    fun restoreOriginals(wtfDir: File): List<String> {
        val configWtf = File(wtfDir, "Config.wtf")
        if (!configWtf.isFile) return emptyList()
        val records = RECORDS.mapNotNull { (name, ours) ->
            val f = File(wtfDir, name).takeIf { it.isFile } ?: return@mapNotNull null
            runCatching { savedOf(f.readText()) }.getOrNull()?.let { Triple(f, ours, it) }
        }
        if (records.isEmpty()) return emptyList()
        val back = ArrayList<String>()
        val lines = configWtf.readLines()
        val updated = lines.mapNotNull { line ->
            val parts = line.takeIf { it.startsWith("SET ", ignoreCase = true) }?.removePrefix("SET ")?.trim()?.split(" ", limit = 2)
            if (parts?.size != 2) return@mapNotNull line
            for ((_, ours, saved) in records) {
                val key = ours.keys.firstOrNull { it.equals(parts[0], ignoreCase = true) } ?: continue
                if (!saved.containsKey(key) || parts[1] != ours.getValue(key)) return@mapNotNull line
                back += key
                return@mapNotNull saved[key]?.let { "SET $key $it" }
            }
            line
        }
        if (updated != lines) WowSwitch.replace(configWtf, (updated.joinToString("\n") + "\n").toByteArray())
        for ((f, _, _) in records) runCatching { f.delete() }          // after Config.wtf: a stop between the two gives them back once more
        return back
    }

    /** a record of the player's own values is beside Config.wtf in [wtfDir] (Reset settings has something to give back) */
    fun hasOriginals(wtfDir: File): Boolean = RECORDS.any { File(wtfDir, it.first).isFile }

    /** the record files and the values DS Forever writes for their keys */
    private val RECORDS: List<Pair<String, Map<String, String>>> get() = listOf(
        LOW_MEMORY_8GB_SAVED to LOW_MEMORY_8GB, WORK_OPTIMS_SAVED to mapOf(WORK_OPTIMS_KEY to WORK_OPTIMS_VALUE))

    /**
     * B, THE SERVER'S WORK_OPTIMS VALUE BEFORE THE FIRST START (the user's ruling 2026-11-20; ported from WoW Foreverywhere, YoruDev-Ryland,
     * commit 5e36083895db, GPL-3.0): since 2026-11-11 Blizzard's servers send WoW Forever the client setting
     * ClientSettings_WORK_OPTIMS_BY_API_MASK. The first time the game gets it, it rebuilds its graphics device (gx.log "Triggering
     * GxRestart due to WORK_OPTIMS being disabled", "Doing GxRestart. Reason:DeviceStateChanged") and only then saves it to Config.wtf;
     * that rebuild is the one the frame-generation layer did not survive (LsfgVkManager's native-backend note) and it briefly holds
     * two sets of GPU allocations at login. Config.wtf starting with the server's current value skips the rebuild. Written for the
     * launch client only, and only where Config.wtf has no such line: a value the game saved from the server is newer than ours and
     * stays. If Blizzard changes the value the game rebuilds once more and saves the new one (harmless). Local play only.
     */
    const val WORK_OPTIMS_KEY = "ClientSettings_WORK_OPTIMS_BY_API_MASK"
    const val WORK_OPTIMS_VALUE = "\"16001,0xe,0x0,0x1ff\""
    const val WORK_OPTIMS_LINE = "SET $WORK_OPTIMS_KEY $WORK_OPTIMS_VALUE"
    /** B's record (WTF/, beside Config.wtf; [savedText]): the line was not there before DS Forever added it ("-") */
    const val WORK_OPTIMS_SAVED = ".dsf-work-optims-saved"

    /** #293's two markers as this start leaves Config.wtf; a marker that cannot be written never stops Play */
    private fun markers(legacyDone: File, lowOn: File, lowMemory: Boolean, keepLow: Boolean = false) {
        runCatching { if (!legacyDone.exists()) legacyDone.writeText("") }
        if (keepLow) return                                 // Smart Graphics in charge: the low-memory marker stays as it is
        runCatching { if (lowMemory) { if (!lowOn.exists()) lowOn.writeText("") } else if (lowOn.exists()) lowOn.delete() }
    }

    /**
     * THE GAME'S REMEMBERED GAME ACCOUNT (GitHub #47): with several game accounts on one Battle.net login (WoW1, WoW2 ...), the client
     * keeps the last pick in Config.wtf and goes straight in with it. The keys, from the PC client's known Config.wtf (NOT yet confirmed
     * on this client: a device check on a multi-account login is owed):
     *  - accountList: the game accounts, "|"-separated, the remembered one marked with a leading "!" (e.g. "WoW1|!WoW2|"). Only a list
     *    that HOLDS a "!" is a choice; that line goes (the game writes it again from Battle.net), a list with no marker stays.
     *  - NOT accountName (review 11-13): on the Battle.net-era clients that is the remembered Battle.net login (the e-mail), not the
     *    game-account pick; clearing it would forget the player's login name and is no part of the choice. It is never touched.
     */
    val ACCOUNT_CHOICE_KEYS = listOf("accountList")

    /**
     * [lines] without the remembered game-account choice, and the NAMES of the keys cleared (in [ACCOUNT_CHOICE_KEYS]'s spelling; each
     * once). No such key, or none that remembers anything = the same lines and no names (a no-op). Pure; never returns a value.
     */
    fun forgetAccountChoice(lines: List<String>): Pair<List<String>, List<String>> {
        val cleared = LinkedHashSet<String>()
        val kept = lines.filter { line ->
            val parts = line.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2)
            val key = parts?.getOrNull(0)?.let { k -> ACCOUNT_CHOICE_KEYS.firstOrNull { it.equals(k, ignoreCase = true) } }
                ?: return@filter true
            val value = parts.getOrNull(1)?.trim()?.trim('"').orEmpty()
            val remembers = value.split('|').any { it.trim().startsWith("!") }      // accountList: only a marked list is a choice
            if (remembers) cleared.add(key)
            !remembers
        }
        return (if (cleared.isEmpty()) lines else kept) to cleared.toList()
    }

    /**
     * THE REMEMBERED GAME ACCOUNT FOR THE PC (the user's pick 2026-11-17, "Yes, remember it": the PC remembers it the same way the
     * Thor does): [lines]' accountList value when it remembers a pick (holds a "!"), without its quotes; null = none, or nothing
     * remembered. Streaming hands it to DS Forever Desktop (login_file's account_list) only with "Game account: Remembered"; it is
     * an account name, never logged. Pure.
     */
    fun rememberedAccountList(lines: List<String>): String? = lines.mapNotNull { line ->
        val parts = line.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2)
        if (parts?.size != 2 || ACCOUNT_CHOICE_KEYS.none { it.equals(parts[0], ignoreCase = true) }) null
        else parts[1].trim().trim('"').takeIf { v -> v.split('|').any { it.trim().startsWith("!") } }
    }.lastOrNull()?.takeIf { it.length <= 512 && it.none { c -> c == '"' || c == '\r' || c == '\n' } }

    /**
     * A: THE GAME ACCOUNT PICKED AUTOMATICALLY (the user's ruling 2026-11-20; ported from WoW Foreverywhere, YoruDev-Ryland, commits
     * 8f43e2ac62c3, 565629ef4809, 432f4a1f1314, GPL-3.0). Behind "Game account: Remembered" (#47) only:
     *  - LEARNED, never typed: [accountPickIn] reads the name the game itself marked "!" in accountList (it writes Config.wtf after a
     *    login, at its clean exit), read at the next Play before anything is written; kept as a LABEL only (WoW1, WoW2 or the account's
     *    own name) in the app's private preferences (Settings.gameAccountPick). Never logged: the log says "set" / "unset".
     *  - WRITTEN at every start with Remembered: [markAccount] puts the "!" on that label in accountList, the game's other names kept
     *    (the label added when the game's list lacks it), as the fork does. "Ask each time" writes no pick (the marked list goes, as
     *    before: [forgetAccountChoice]).
     *  - NOT accountName (the Battle.net login's e-mail on these clients: see [ACCOUNT_CHOICE_KEYS]); no credential, never login.txt.
     *  - WHAT THE MARK DOES (bug 2026-11-20, test 1513: the list showed with Remembered; GameAccountDiag's notes): the client reads the
     *    "!" only on a TYPED login at its own screen with a saved login name (the account dropdown's preselection). The saved login
     *    (login.txt: the client's kiosk auto-login) and Browser login (the helper clears GAME_ACCOUNT) never read it, so on DS Forever's
     *    own sign-ins the game shows its list whatever this file holds. Each Play logs a "Game account:" line (GameAccountDiag).
     *    So Play no longer writes the mark (the user's pick 2026-11-20; prepareLaunch passes no pick): the list the game did not write
     *    may be what broke logins with BLZ51914400 (the fork's #62). [markAccount] stays for the tests and a later decision.
     */
    const val ACCOUNT_LIST = "accountList"
    private const val MAX_LABEL = 64

    /** [input] as a game-account label, or null when empty or it would break the accountList line (the fork's GameAccounts.clean). Pure */
    fun cleanAccountLabel(input: String?): String? = input?.trim()?.takeIf { n ->
        n.isNotEmpty() && n.length <= MAX_LABEL && !n.startsWith("!") && n.none { it == '|' || it == '"' || it.isISOControl() }
    }

    /** the names in an accountList value ("WoW1|!WoW2|", quotes or not), without the "!" marks. Pure */
    internal fun accountNames(value: String?): List<String> =
        value?.trim()?.trim('"')?.split('|')?.map { it.trim().removePrefix("!").trim() }?.filter { it.isNotEmpty() }.orEmpty()

    /** [existing] (an accountList value, or null) with [account] marked "!", the others kept, [account] added when missing (the fork's
     *  accountListLine). Pure */
    fun accountListValue(existing: String?, account: String): String {
        val names = accountNames(existing)
        val all = if (names.any { it.equals(account, ignoreCase = true) }) names else names + account
        return all.joinToString("") { (if (it.equals(account, ignoreCase = true)) "!" else "") + it + "|" }
    }

    /** [lines] with ONE accountList line marking [account] (where the first one was, else at the end); every other line as it was. Pure */
    fun markAccount(lines: List<String>, account: String): List<String> {
        val label = cleanAccountLabel(account) ?: return lines
        fun valueOf(line: String): String? {
            val parts = line.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2) ?: return null
            return if (parts[0].equals(ACCOUNT_LIST, ignoreCase = true)) parts.getOrElse(1) { "" } else null
        }
        val at = lines.indexOfFirst { valueOf(it) != null }
        val want = "SET $ACCOUNT_LIST \"${accountListValue(if (at >= 0) lines.lastOrNull { valueOf(it) != null }?.let(::valueOf) else null, label)}\""
        if (at < 0) return lines + want
        if (lines.count { valueOf(it) != null } == 1 && lines[at] == want) return lines
        return lines.filterIndexed { i, l -> i == at || valueOf(l) == null }.map { if (valueOf(it) != null) want else it }
    }

    /** the game account the game marked "!" in [lines]' accountList (the last such line), as a clean label; null = none. Pure */
    fun accountPickIn(lines: List<String>): String? = rememberedAccountList(lines)?.split('|')
        ?.firstOrNull { it.trim().startsWith("!") }?.trim()?.removePrefix("!")?.let(::cleanAccountLabel)

    /** [accountPickIn] of [root]'s Config.wtf for [product]; null when none or unreadable */
    fun accountPickIn(root: File, product: WowProduct): String? = runCatching {
        File(File(root, product.flavorDir), "WTF/Config.wtf").takeIf { it.isFile }?.readLines()?.let(::accountPickIn)
    }.getOrNull()

    /**
     * THE THOR'S UI SCALE FOR THE PC'S STREAM (the user's ruling 2026-11-18: "while streaming, Desktop also sets WoW's UI scale to match
     * the Thor's and puts the PC's own back after the session"): the game's own UI scale keys in [lines] ([UI_SCALE_KEYS], the
     * last line of each, in that spelling), plain numbers only; null when Config.wtf has neither (the game's default: the PC is left
     * alone). Sent on the bridge's hello. Pure
     */
    fun uiScale(lines: List<String>): Map<String, String>? {
        val out = LinkedHashMap<String, String>()
        for (line in lines) {
            val parts = line.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2) ?: continue
            if (parts.size != 2) continue
            val key = UI_SCALE_KEYS.firstOrNull { it.equals(parts[0], ignoreCase = true) } ?: continue
            val v = parts[1].trim().trim('"').trim()
            if (v.length <= 16 && UI_SCALE_VALUE.matches(v)) out[key] = v
        }
        return out.takeIf { it.isNotEmpty() }
    }
    /** WoW's UI scale CVars (useUiScale turns the slider on, uiScale is its value) */
    val UI_SCALE_KEYS = listOf("useUiScale", "uiScale")
    private val UI_SCALE_VALUE = Regex("^[0-9]+(\\.[0-9]+)?$")

    /**
     * THE THOR'S UI SIZE FOR THE PC'S STREAM, BY RESOLUTION (issue 647, "UI does not adjust when moving from Local to Streaming"; the
     * owner's ruling 2026-12-02, "Thor's scale wins": the 11-18 ruling kept, its gaps closed). The game's UI is 768 units tall times
     * 1 / its effective scale at ANY resolution, so one effective scale is one physical proportion of the screen; what differs between
     * the modes is how the game picks the scale when its own "UI Scale" box is off (the default): pixel-sized, 768 / the screen's
     * lines, at most 1 ([autoUiScale]). The Thor's game runs at its Render size (720p by default) and the PC's at the monitor's or the
     * stream's size, so the same default gives the PC a much smaller UI (1440 lines: 0.53 against the Thor's 1.0). So the hello says
     * the scale the Thor's game REALLY shows at [height] (the Thor's Render size lines), always as the box on: useUiScale 1 and uiScale
     * = the Thor's own slider when its box is on, else [autoUiScale] of [height]. Desktop (0.2.41+) writes them into the PC's Config.wtf
     * before it starts the game and puts the PC's own back after the session, as before; a Thor with no lines (the default) now says
     * its default scale too. [height] unusable = [uiScale] as before (null = none). Pure
     */
    fun streamUiScale(lines: List<String>?, height: Int): Map<String, String>? {
        val own = lines?.let(::uiScale)
        val on = own?.get("useUiScale")?.toDoubleOrNull()?.let { it != 0.0 } == true
        val scale = when {
            on -> own?.get("uiScale")?.toDoubleOrNull()?.takeIf { it > 0 } ?: 1.0   // the box on, no slider line = the game's 1.0
            else -> autoUiScale(height) ?: return own
        }
        return linkedMapOf("useUiScale" to "1", "uiScale" to scaleText(scale))
    }

    /** the game's own UI scale with its "UI Scale" box off, at [height] lines: 768 / [height], at most 1 (the field reports: 1080 lines
     *  0.711 with no scale lines, 720 and 540 lines 1.0); null when [height] is not a size. Pure */
    fun autoUiScale(height: Int): Double? = if (height <= 0) null else minOf(1.0, 768.0 / height)

    /** a scale as Config.wtf's plain number ("0.7111", "1"), 4 decimals at most */
    internal fun scaleText(v: Double): String =
        String.format(java.util.Locale.ROOT, "%.4f", v).trimEnd('0').trimEnd('.').ifEmpty { "0" }

    /** [streamUiScale] of [root]'s Config.wtf for the client it runs (none or unreadable = no lines: the default) at [height] */
    fun streamUiScale(root: File?, height: Int): Map<String, String>? = streamUiScale(runCatching {
        root?.let { File(File(it, WowProduct.of(it).flavorDir), "WTF/Config.wtf").takeIf { f -> f.isFile }?.readLines() }
    }.getOrNull() ?: emptyList(), height)

    /** [uiScale] of [root]'s Config.wtf for the client it runs ([WowProduct.of]); null when unreadable or none */
    fun uiScale(root: File): Map<String, String>? = runCatching {
        File(File(root, WowProduct.of(root).flavorDir), "WTF/Config.wtf").takeIf { it.isFile }?.readLines()?.let(::uiScale)
    }.getOrNull()

    /** [rememberedAccountList] of [root]'s Config.wtf for the client it runs ([WowProduct.of]); null when unreadable */
    fun rememberedAccountList(root: File): String? = runCatching {
        File(File(root, WowProduct.of(root).flavorDir), "WTF/Config.wtf").takeIf { it.isFile }?.readLines()?.let(::rememberedAccountList)
    }.getOrNull()

    /**
     * THE REPORT'S Config.wtf LINE (issue #57, 1.0.17: "no log in fields at sign in screen in game", a 47.7 GB folder named "World of
     * Warcraft" copied whole; the client sat at 0 bytes with its window up and never read login.txt - the cause is not known). It
     * says which keys the folder brings that DS Forever never sets itself, by NAME only (a value may be an account name), plus the portal
     * and the number of SET lines, so the next report can tell a copied PC setting apart. Pure.
     */
    fun reportLine(text: String?): String {
        if (text == null) return "missing"
        val keys = text.lineSequence().mapNotNull { l ->
            l.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2)?.takeIf { it.size == 2 }
        }.toList()
        val ours = (CONFIG_DEFAULTS.keys + LOW_MEMORY_GRAPHICS.keys + listOf("portal", "agentUID", WORK_OPTIMS_KEY)).map { it.lowercase() }.toSet()
        val portal = keys.lastOrNull { it[0].equals("portal", ignoreCase = true) }?.get(1)?.trim('"') ?: "(none)"
        val others = keys.map { it[0] }.filter { it.lowercase() !in ours }.distinct()
        return "${keys.size} SET lines; portal $portal; not set by DS Forever: " +
            if (others.isEmpty()) "none" else others.take(REPORT_KEYS).joinToString(" ") + if (others.size > REPORT_KEYS) " (+${others.size - REPORT_KEYS})" else ""
    }
    private const val REPORT_KEYS = 60

    /**
     * #56 G2: THE LOW-MEMORY KEYS AS Config.wtf HOLDS THEM NOW, for the report ("graphicsTextureResolution 0, worldBaseMip 2, ...";
     * "-" = no line): proof of what the game was really given (the game writes its live values back at a clean exit; a kill writes
     * nothing). Only these graphics keys, plain numbers only (anything else reads "?"): never an account value. Pure.
     */
    fun lowMemoryValues(text: String?): String {
        if (text == null) return "missing"
        val now = HashMap<String, String>()
        for (l in text.lineSequence()) {
            val parts = l.trim().takeIf { it.startsWith("SET ", ignoreCase = true) }?.drop(4)?.trim()?.split(" ", limit = 2) ?: continue
            if (parts.size == 2) now[parts[0].lowercase()] = parts[1].trim().trim('"')
        }
        return (LOW_MEMORY_GRAPHICS.keys + LOW_MEMORY_8GB.keys).distinct().joinToString(", ") { k ->
            val v = now[k.lowercase()]
            "$k ${when { v == null -> "-"; NUMBER.matches(v) -> v; else -> "?" }}"
        }
    }
    private val NUMBER = Regex("^-?[0-9]{1,6}(\\.[0-9]{1,4})?$")
}

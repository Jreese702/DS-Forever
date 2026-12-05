package com.jrees.wowcompanion

import android.content.Context
import java.io.File
import java.util.Locale

/**
 * THE PLAYER'S REGION (the user, 2026-11-07: "When starting the app we need to have a region select prompt with the login credentials
 * ... to let people from EU log in to their region"; picked "On the login prompt", US / EU / Korea / Taiwan). A Battle.net account
 * belongs to ONE region and the game signs in to the region its Config.wtf names (SET portal). The install guessed it from the
 * device's country (WowClientDownloader.directBranch) and nothing could change it after: an EU account on a US-set Thor could never
 * sign in. The choice is kept here (absent = no choice made: the install's own region stands) and GameConfigWtf.ensure writes it
 * as the portal before every start.
 */
object GameRegion {
    /**
     * [code]: the region (.build.info Branch, the patch server's versions/cdns row, the build the game downloads); [portal]: the
     * Config.wtf login server. They differ for Taiwan only (the user, 2026-11-11: regions fix): there is no tw.actual.battle.net, so a
     * "tw" portal fails with BLZ51901016; Taiwan signs in through the Korean portal and keeps Taiwan's build (as YoruDev-Ryland's
     * WoWForeverywhere a4ff6b6, GPL-3.0, found and its reporter confirmed).
     */
    data class Region(val code: String, val label: String, val portal: String = code, val short: String = label)

    /**
     * CHINA (MAINLAND), OPT-IN (the user's pick 2026-12-05, "Build it now"): NetEase runs Blizzard's mainland China realms. Its code is
     * "cn" everywhere the game uses one (the patch server's versions/cdns row, .build.info Branch, the Config.wtf portal), as the CN
     * forks of WoW Forever for Android write it (YipShuKim 99186331, Shujianwuyong 4d43de0a / dc3bd3bebd; GPL-3.0). Nothing picks it
     * by itself: [guess] never answers it (a device set to China still starts on US, as before), only the player's choice does. It signs
     * in on NetEase's page (browser login: [choose] turns that on, BattleNetBrowserLogin follows it). [short]: the login prompt's
     * narrow button.
     */
    const val CHINA = "cn"

    /** [code] is China (mainland)'s ([CHINA]); null = no */
    fun isChina(code: String?): Boolean = code.equals(CHINA, ignoreCase = true)

    /** the game's regions, in the prompt's order (China last: the opt-in one) */
    val ALL = listOf(Region("us", "US"), Region("eu", "EU"), Region("kr", "Korea"), Region("tw", "Taiwan", portal = "kr"),
        Region(CHINA, "China (mainland)", short = "China"))

    /** the login portal for the region [code] (Taiwan -> kr; an unknown code as it is, lowercase) */
    fun portal(code: String): String = code.lowercase(Locale.ROOT).let { c -> ALL.firstOrNull { it.code == c }?.portal ?: c }

    /** portals that do not exist (a "tw" portal written before the regions fix): always replaced, even with no choice made */
    val DEAD_PORTALS = setOf("tw")

    /**
     * WHO HEARS A CHANGE (the user, 2026-11-11: regions fix): the launcher re-checks the game's build for the new region at once (regions
     * patch on different days). Called on the thread that chose, after the choice is saved.
     */
    val listeners = java.util.concurrent.CopyOnWriteArraySet<(String) -> Unit>()

    private const val PREFS = "dsf_region"
    private const val KEY = "region"
    private const val KEY_BY = "region_by"
    private const val KEY_AT = "region_at"
    private const val KEY_PEND_FROM = "pending_from"     // "" = no choice made before the switch
    private const val KEY_PEND_TO = "pending_to"

    /** the region the player chose, or null when none was chosen (the install's own region stands) */
    fun chosen(ctx: Context): String? =
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf { c -> ALL.any { it.code == c } }

    /** where the choice was made: the login prompt's Region row, or the Start menu's Region button (one press steps to the next) */
    const val BY_PROMPT = "the login prompt"
    const val BY_MENU = "the Start menu"
    /** the setup page's Stop on a region's download (the user, 2026-11-17): the region before the switch back */
    const val BY_STOP = "Stop on the region's download"
    /** the verify pass (#248): saved with the prompt's Region row as it was pre-filled (the choice, the folder's portal or the device's
     *  country), so a report tells an untouched default from a pick */
    const val BY_PROMPT_PREFILLED = "the login prompt, row as pre-filled"

    /**
     * [by]: where it was made ([BY_PROMPT] / [BY_MENU]). The login triage (2026-11-13, #248: a US install on a US-zoned Thor signing in
     * to the EU portal, "i cant get pass choosing experience type"; nothing said who set EU or when): a CHANGE is logged with its source
     * and kept with its time for the report's Region line ([reportLine]). Saving the prompt with the same region changes nothing.
     */
    fun choose(ctx: Context, code: String, by: String = "") {
        if (ALL.none { it.code == code }) return
        val was = chosen(ctx)
        val e = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, code)
        if (was != code) e.putString(KEY_BY, by).putLong(KEY_AT, System.currentTimeMillis())
        if (was != code) {
            // the region IN EFFECT before this save: the choice, else what the prompt pre-fills (the folder's portal / .build.info
            // Branch, else the device's country). A first save of the pre-filled row is no switch (reviewer, 2026-11-17)
            val inEffect = was ?: runCatching { current(ctx, GameFiles.gameRoot(ctx)) }.getOrNull()
            val next = nextPending(pendingRaw(ctx), was, code, by, inEffect)
            if (next == null) e.remove(KEY_PEND_FROM).remove(KEY_PEND_TO)
            else e.putString(KEY_PEND_FROM, next.from ?: "").putString(KEY_PEND_TO, next.to)
        }
        e.apply()
        if (was != code) {
            runCatching { NativeLogin.logEvent("region: ${was ?: "none chosen"} -> $code" + if (by.isNotEmpty()) " ($by)" else "") }
            // China (mainland) signs in on NetEase's page only (the game's own password sign-in is not offered there): browser login on,
            // so the Settings row and the start say the same; the player can still turn it off (BattleNetBrowserLogin uses it anyway)
            if (isChina(code)) runCatching {
                Settings.init(ctx)
                if (!Settings.browserLogin) { Settings.browserLogin = true; NativeLogin.logEvent("region: China (mainland) signs in on NetEase's page: browser login on") }
            }
            lastChange = Change(was, code, by)
            listeners.forEach { runCatching { it(code) } }
        }
    }

    /** a change: [from] the choice before it (null = none made), [to] the new one, [by] where it was made */
    data class Change(val from: String?, val to: String, val by: String)

    /** the last change [choose] made (this run), read by the listeners: the launcher's Stop puts [Change.from] back */
    @Volatile var lastChange: Change? = null
        private set

    /**
     * BACK TO HOW IT WAS (the user, 2026-11-17: a region switched by mistake): [from] chosen again, or with no choice made before
     * (null) the choice forgotten, so the install's own region stands again. The listeners hear it as any change.
     */
    fun restore(ctx: Context, from: String?, by: String = BY_STOP) {
        if (from != null) return choose(ctx, from, by)
        val was = chosen(ctx) ?: return
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY).remove(KEY_BY).remove(KEY_AT)
            .remove(KEY_PEND_FROM).remove(KEY_PEND_TO).apply()
        runCatching { NativeLogin.logEvent("region: $was -> none chosen ($by)") }
        val back = current(ctx)
        lastChange = Change(was, back, by)
        listeners.forEach { runCatching { it(back) } }
    }

    /**
     * A SWITCH NOT YET SETTLED (verifier, 2026-11-17): a region picked in the game screen's Menu while the launcher was not up (it is
     * gone while the game runs) reached no listener, so its download started later with no Stop. The switch is kept on disk until the
     * launcher settles it ([settle]: its build is in, or there was nothing to download); [pending] gives it back to a launcher that
     * starts later (even after an app restart). Null when the choice is not that switch's region any more.
     */
    fun pending(ctx: Context): Change? {
        val raw = pendingRaw(ctx) ?: return null
        if (raw.to != chosen(ctx)) return null
        return raw.copy(by = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_BY, null) ?: "")
    }

    /** the launcher is done with the switch: its build is installed, or it was this install's build already */
    fun settle(ctx: Context) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().remove(KEY_PEND_FROM).remove(KEY_PEND_TO).apply()
    }

    private fun pendingRaw(ctx: Context): Change? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val to = p.getString(KEY_PEND_TO, null) ?: return null
        return Change(p.getString(KEY_PEND_FROM, "")?.ifEmpty { null }, to, "")
    }

    /**
     * The switch kept after a change [was] -> [code] made by [by], with [pending] the one kept before. A Stop's way back keeps none; a
     * second pick before the first settled keeps the FIRST region as the way back (US -> EU -> Korea: Stop goes back to US), and picking
     * that first region again is no switch at all. [inEffect]: the region in effect before the change, [current] (the choice, else the
     * install's own region the prompt pre-fills; defaults to [was]): a save that keeps it is no switch, so a first-time player saving the
     * login prompt's pre-filled row (none -> us on a US install) never labels a normal patch "Switching to US" nor restarts a stopped
     * build (reviewer, 2026-11-17). [Change.from] stays the saved choice ([was]), what a Stop puts back ([restore]). Pure.
     */
    fun nextPending(pending: Change?, was: String?, code: String, by: String, inEffect: String? = was): Change? {
        if (by == BY_STOP) return null
        if (pending != null && pending.to == was) return if (pending.from == code) null else Change(pending.from, code, "")
        return if (code == (was ?: inEffect)) null else Change(was, code, "")
    }

    /**
     * THE LAUNCHER'S LISTENER (WoWForeverScreen): the switch a change to [code] made, kept on disk; null for a save that switched nothing
     * (the region in effect kept), which must neither offer Stop nor restart a stopped build
     */
    fun switchFor(ctx: Context, code: String): Change? = pending(ctx)?.takeIf { it.to == code }

    /** who made the current choice and when (epoch ms; 0 = before this was kept), or null with no choice made */
    fun choiceSource(ctx: Context): Pair<String, Long>? {
        val p = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (chosen(ctx) == null) return null
        return (p.getString(KEY_BY, null) ?: "") to p.getLong(KEY_AT, 0L)
    }

    /**
     * THE REPORT'S REGION LINE (the login triage, #248). An account belongs to ONE region and the game signs in at the portal its
     * Config.wtf names, so the line puts side by side: the portal the game will sign in at ([configPortal], the Config.wtf's; else what the
     * choice or the install's branch makes it), the choice ([chosen], [by], [at] written by [stamp]), the install's .build.info
     * [branch] and the device's [country] (its region by [guess]). When the portal is neither the install's nor the device's region it
     * says so in plain words (a region picked by mistake signs a US account in to EU: an empty account, no realms, BLZ errors).
     * Names and codes only. Pure.
     */
    fun reportLine(chosen: String?, by: String?, at: Long, branch: String?, configPortal: String?, country: String, stamp: (Long) -> String): String {
        val b = branch?.lowercase(Locale.ROOT)?.takeIf { it.isNotEmpty() }
        val signsAt = configPortal?.lowercase(Locale.ROOT) ?: (chosen ?: b)?.let { portal(it) }
        val device = guess(country)
        val choice = if (chosen == null) "none (the install's own region stands)"
            else chosen + " (" + listOfNotNull(by?.takeIf { it.isNotEmpty() } ?: "source not kept by an older version", at.takeIf { it > 0L }?.let(stamp)).joinToString(", ") + ")"
        val line = "Region: the game signs in at ${signsAt ?: "?"}; chosen $choice; the install's branch ${b ?: "?"}; " +
            "the device's country ${country.ifEmpty { "?" }} (${device})"
        val matches = { r: String? -> r != null && portal(r) == signsAt }
        return if (signsAt != null && b != null && !matches(b) && !matches(device))
            "$line; DIFFERS: the game signs in at $signsAt while the install and the device say ${if (b == device) b else "$b / $device"}"
        else line
    }

    /**
     * THE START SCREEN'S REGION LINE (the user's pick 2026-11-13, "Show region when it differs"; #248: a US install signing in to the EU
     * portal, and nothing on screen said so). [signsIn]: the region the game signs in at (the choice, else the folder's portal); [install]:
     * the install's region (.build.info Branch). Shown only when their login portals differ (Taiwan through the Korean portal is no
     * difference), as one terse line; no question asked.
     */
    data class Note(val signsIn: String, val install: String) {
        /** "Region: EU (this install is US)"; [tr] gives the regions' names in the language in use first (Korea, Taiwan) */
        fun line(tr: (String) -> String = { it }): String = "Region: ${tr(signsIn)} (this install is ${tr(install)})"
    }

    /** the line's names when the region [signsIn] signs in at another portal than the install's [branch]; null when it does not, or either is not a region. Pure */
    fun note(signsIn: String?, branch: String?): Note? {
        val s = signsIn?.lowercase(Locale.ROOT)?.let { c -> ALL.firstOrNull { it.code == c } } ?: return null
        val b = branch?.lowercase(Locale.ROOT)?.let { c -> ALL.firstOrNull { it.code == c } } ?: return null
        return if (s.portal == b.portal) null else Note(s.label, b.label)
    }

    /**
     * [note] for the game folder [root]: where the game signs in (the choice, which GameConfigWtf.ensure writes as the portal at every
     * start, else the folder's own region, [regionOf]) against its .build.info Branch. None for a client with a portal of its own (the
     * beta's "test"). Reads two small files: off the main thread.
     */
    fun note(ctx: Context, root: File): Note? = noteFor(chosen(ctx), root)

    /** [note] for the folder [root] with the choice [chosen] (null = none made) */
    fun noteFor(chosen: String?, root: File): Note? {
        val c = runCatching { WowProduct.choose(root) }.getOrNull() ?: return null
        if (c.product?.portal != null) return null
        return note(chosen ?: regionOf(root), c.row["Branch"])
    }

    /** what the prompt shows first: the choice, else the game folder's own region ([regionOf]), else the device's country's region */
    fun current(ctx: Context, root: File? = null): String {
        chosen(ctx)?.let { return it }
        root?.let { regionOf(it) }?.let { return it }
        return guess(Locale.getDefault().country)
    }

    /**
     * The region a game folder is set to with no choice made: its Config.wtf portal, except that a "kr" portal on a Taiwan build
     * (.build.info Branch "tw") is Taiwan (Taiwan signs in through kr), and a folder without a usable portal goes by its Branch.
     */
    fun regionOf(root: File): String? {
        val branch = runCatching { WowProduct.choose(root)?.row?.get("Branch")?.lowercase(Locale.ROOT) }.getOrNull()
            ?.takeIf { b -> ALL.any { it.code == b } }
        val portal = portalOf(root)
        return when {
            portal != null && branch != null && portal(branch) == portal -> branch
            portal != null -> portal
            else -> branch
        }
    }

    /** the portal a game folder's Config.wtf names (lowercase), null when there is none (or a dead one, [DEAD_PORTALS]) */
    fun portalOf(root: File): String? = runCatching {
        val f = WowProduct.values().map { File(File(root, it.flavorDir), "WTF/Config.wtf") }.firstOrNull { it.isFile } ?: return null
        f.readLines().firstNotNullOfOrNull { line ->
            Regex("""^SET\s+portal\s+"?([A-Za-z]+)"?""", RegexOption.IGNORE_CASE).find(line.trim())?.groupValues?.get(1)?.lowercase()
        }?.takeIf { p -> p !in DEAD_PORTALS && ALL.any { it.code == p } }
    }.getOrNull()

    /*
     * THE COUNTRY TABLE, the one copy (the user, 2026-11-11: regions fix; WowClientDownloader's direct install uses it too). Blizzard's
     * Europe region also serves Russia and the CIS, the Middle East and Africa; Macau signs in with Hong Kong and Taiwan (jklock's
     * wolkaraforever 85d938d did the same). Anything not listed stays US (the Americas, Oceania, South-East Asia and the rest), as before.
     */
    private val EU = setOf(
        // the EU, the EEA, the UK and the rest of Europe
        "AD", "AL", "AT", "AX", "BA", "BE", "BG", "BY", "CH", "CY", "CZ", "DE", "DK", "EE", "ES", "FI", "FO", "FR", "GB", "GG", "GI", "GL",
        "GR", "HR", "HU", "IE", "IM", "IS", "IT", "JE", "LI", "LT", "LU", "LV", "MC", "MD", "ME", "MK", "MT", "NL", "NO", "PL", "PT", "RO",
        "RS", "SE", "SI", "SJ", "SK", "SM", "UA", "VA", "XK",
        // Russia, the Caucasus and Central Asia
        "RU", "AM", "AZ", "GE", "KZ", "KG", "TJ", "TM", "UZ",
        // the Middle East
        "TR", "AE", "BH", "IL", "IQ", "IR", "JO", "KW", "LB", "OM", "PS", "QA", "SA", "SY", "YE",
        // Africa
        "DZ", "AO", "BJ", "BW", "BF", "BI", "CM", "CV", "CF", "TD", "KM", "CG", "CD", "CI", "DJ", "EG", "GQ", "ER", "SZ", "ET", "GA", "GM",
        "GH", "GN", "GW", "KE", "LS", "LR", "LY", "MG", "MW", "ML", "MR", "MU", "MA", "MZ", "NA", "NE", "NG", "RE", "RW", "ST", "SN", "SC",
        "SL", "SO", "ZA", "SS", "SD", "TZ", "TG", "TN", "UG", "EH", "YT", "ZM", "ZW",
    )
    private val TW = setOf("TW", "HK", "MO")

    /** the region of a country (ISO 3166 alpha-2; the prompt's first guess and a direct install's region). Never China (mainland): opt-in */
    fun guess(country: String): String = when (country.uppercase(Locale.ROOT)) {
        "KR" -> "kr"
        in TW -> "tw"
        in EU -> "eu"
        else -> "us"
    }
}

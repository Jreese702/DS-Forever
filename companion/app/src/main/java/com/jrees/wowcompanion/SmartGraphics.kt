package com.jrees.wowcompanion

import android.content.Context
import java.io.File

/**
 * ONLY THE FRAME LIMIT, ONLY WITH SMART MODE ON (the user, 2026-12-03, on Forever Smart Graphics, [ThirdPartyAddons.SMART_GRAPHICS]:
 * "we need to fix the setting for the frame limit and stuff because it stays disabled even if smart graphics is turned on and I don't
 * think that's correct", then "the render size should not be affected by the smart graphics at all, only the frame limit when smart mode
 * is on"). While its folder is in the game's AddOns (a .toc in it) and the game's AddOns.txt files do not switch it off
 * ([PcAddonsWant.enabled]: off only when every file naming it says disabled) it is "in charge" ([inCharge]); then, at each game start:
 *  - the FRAME LIMIT steps aside ONLY when smart mode is on for that start ([limitAside]): the launcher's limiter Off for that start, the
 *    player's own limit kept aside and back at the first start without it ([FrameGen.asideLimit]), and the game's FPS cap DS Forever adds
 *    to a Config.wtf that has none (LauncherSetup's useMaxFPS / maxFPS 40) not added. Smart mode off: the player's frame limit applies
 *    as if Smart Graphics were not there;
 *  - RENDER SIZE is never affected ([renderAside]: always false; always DS Forever's, never greyed);
 *  - LOW-MEMORY GRAPHICS apply as if Smart Graphics were not there ([lowMemAside], one rule function: the user did not name it, their
 *    principle is "only the frame limit"; to go back to the 12-01 rule make it return inCharge).
 * SMART MODE is the add-on's own setting (Smart.Enabled), switched from the app (SmartGraphicsMenu.setMode, the Hub's code 29) and said
 * by the "fsg" document's `on`. The start decides from the LAST STATE THE APP SAW ([noteSmart]: every document, every press of the
 * switch) and the pre-game Menu's Graphics choice ([setPending]: wins, sent to the add-on at the first fresh document after login,
 * [pendingOnDoc]); never seen = the add-on's own default, OFF (Smart.lua v1.1.0: `db.smart = { enabled = false }`, [ADDON_DEFAULT_ON]).
 * Decided at each game start ([atLaunch]); Settings > Performance says it ([limitAsideNext]: the Frame limit row stays, with its line).
 *
 * HISTORY (12-01, "It takes over"): installed and switched on, DS Forever's frame limit, FPS cap, Render size and low-memory graphics
 * all stepped aside and were greyed in Settings > Performance; replaced by the rule above on 2026-12-03.
 *
 * THE THOR'S MEMORY (noted for the owner, not changed): with smart mode on, Smart Graphics may raise RenderScale to 200 % and texture,
 * view distance, shadow and particle settings past the 8 GB lighter values in the game, which can undo the low-memory graphics' savings
 * on an 8 GB Thor even though DS Forever wrote them at the start.
 */
object SmartGraphics {
    /** the add-on's one folder in Interface/AddOns */
    const val FOLDER = "ForeverSmartGraphics"
    private const val KEY_OFF = "offInGame"

    /** where the last start's "switched off in the game's AddOns list" is kept; a map in the off-device tests */
    @Volatile internal var store: ThirdPartyAddons.Store? = null
    fun init(c: Context) {
        if (store != null) return
        val sp = c.applicationContext.getSharedPreferences("smartgraphics", Context.MODE_PRIVATE)
        store = object : ThirdPartyAddons.Store {
            override fun get(k: String, d: Boolean) = sp.getBoolean(k, d)
            override fun put(k: String, v: Boolean) { sp.edit().putBoolean(k, v).apply() }
        }
    }

    /** THE RULE, pure: in the game's AddOns ([present]) and not switched off there ([enabled] false; null = no AddOns.txt names it =
     *  the game's default, on) */
    fun inCharge(present: Boolean, enabled: Boolean?): Boolean = present && enabled != false

    /** its folder is in [flavorRoot]'s AddOns with a .toc in it */
    fun present(flavorRoot: File): Boolean =
        File(flavorRoot, "Interface/AddOns/$FOLDER").listFiles()?.any { it.isFile && it.name.endsWith(".toc", ignoreCase = true) } == true
    /** on / off in the game's AddOns.txt files; null = none names it */
    fun enabled(flavorRoot: File): Boolean? = runCatching { PcAddonsWant.enabled(flavorRoot, setOf(FOLDER))[FOLDER] }.getOrNull()
    /** in charge in [flavorRoot] now */
    fun read(flavorRoot: File): Boolean = inCharge(present(flavorRoot), enabled(flavorRoot))

    /** this game start's decision ([atLaunch]): in charge (installed and on in the game); null = no game started by this run */
    @Volatile var launched: Boolean? = null
    /** this game start's frame limit decision ([limitAside]); null = no game started by this run */
    @Volatile var limitLaunched: Boolean? = null
    /** this game start's low-memory graphics decision ([lowMemAside]); null = no game started by this run */
    @Volatile var lowMemLaunched: Boolean? = null

    // ---------------------------------------------------------------- THE RULES (2026-12-03), pure
    /**
     * the frame limit (the launcher's limiter and the FPS cap DS Forever adds) steps aside: in charge AND smart mode on - unless [keep]
     * (feat/recommended-settings, the user's pick 2026-12-06 "Cap at 30 even with SG": FrameGen.keepLimitWithSg, set only by Use
     * recommended settings), when the player's limit stays on
     */
    fun limitAside(inCharge: Boolean, smartOn: Boolean, keep: Boolean = false): Boolean = inCharge && smartOn && !keep
    /** the recommended set's "the limit stays on with Smart Graphics" (FrameGen.keepLimitWithSg) */
    fun keepLimit(): Boolean = runCatching { FrameGen.keepLimitWithSg }.getOrDefault(false)
    /** Render size: never (the user, 2026-12-03: "the render size should not be affected by the smart graphics at all") */
    @Suppress("UNUSED_PARAMETER")
    fun renderAside(inCharge: Boolean, smartOn: Boolean): Boolean = false
    /** low-memory graphics: never ("only the frame limit"); the 12-01 rule was `inCharge` - this one line to revert */
    @Suppress("UNUSED_PARAMETER")
    fun lowMemAside(inCharge: Boolean, smartOn: Boolean): Boolean = false

    // ---------------------------------------------------------------- SMART MODE: the last state seen, the pre-game choice
    /** Forever Smart Graphics' own default for smart mode (v1.1.0 Smart.lua: `db.smart = { enabled = false }`): a state never seen */
    const val ADDON_DEFAULT_ON = false
    private const val KEY_SEEN = "smartSeen"
    private const val KEY_SMART = "smartOn"
    private const val KEY_PENDING = "smartPending"
    private const val KEY_WANT = "smartWant"

    /** the last smart mode state the app saw (a document's `on`, a press of the switch); null = never */
    fun smartLast(): Boolean? = store?.let { s -> if (s.get(KEY_SEEN, false)) s.get(KEY_SMART, false) else null }
    /** a document said [on] (installed), or the switch was pressed: kept for the next start's decision */
    fun noteSmart(on: Boolean) {
        val s = store ?: return
        if (s.get(KEY_SEEN, false) && s.get(KEY_SMART, false) == on) return
        s.put(KEY_SEEN, true); s.put(KEY_SMART, on)
    }
    /** the pre-game Menu's smart mode for the next start, not yet sent to the add-on; null = none */
    fun pending(): Boolean? = store?.let { s -> if (s.get(KEY_PENDING, false)) s.get(KEY_WANT, false) else null }
    /**
     * the pre-game Menu's Graphics > Smart graphics: [on] for the next start (the start decides by it) and sent to the add-on at the
     * first fresh document after login ([pendingOnDoc]). The player's own choice: the test build's one-time default stands down
     */
    fun setPending(on: Boolean) {
        val s = store ?: return
        s.put(KEY_WANT, on); s.put(KEY_PENDING, true)
        s.put(SmartGraphicsDefault.KEY_DONE, true)
    }
    fun clearPending() { store?.put(KEY_PENDING, false) }

    /** smart mode for the next start, pure: the pre-game choice, else the last state seen, else the add-on's default */
    fun smartNext(pending: Boolean?, last: Boolean?): Boolean = pending ?: last ?: ADDON_DEFAULT_ON
    fun smartNext(): Boolean = smartNext(pending(), smartLast())

    /** what [pendingOnDoc] did (the tests) */
    enum class Sent { NONE, SAME, WAIT, SENT }

    /**
     * A NEW "fsg" DOCUMENT and the pre-game choice ([pending]): the same as the document's `on` -> cleared, nothing sent; otherwise the
     * switch's press (code 29, [send]) ONCE, then cleared. Never in a fight (the add-on refuses), the game not live, Find my best
     * settings running, or a document without the add-on loaded: kept for the next document
     */
    @Synchronized
    fun pendingOnDoc(d: SmartGraphicsMenu.Doc, live: Boolean, fighting: Boolean,
                     send: (Boolean) -> Boolean = { SmartGraphicsMenu.setMode(it) }): Sent {
        val want = pending() ?: return Sent.NONE
        if (!d.installed) return Sent.WAIT
        if (d.on == want) { clearPending(); return Sent.SAME }
        if (!live || fighting || d.cal != SmartGraphicsMenu.Cal.NONE) return Sent.WAIT
        if (!runCatching { send(want) }.getOrDefault(false)) return Sent.WAIT
        clearPending()
        runCatching { SmartGraphicsMenu.note("smart graphics: smart mode ${if (want) "on" else "off"} from the pre-game Menu sent") }
        return Sent.SENT
    }

    /** THE GAME START'S DECISION (WoWForeverScreen's prepareLaunch, before Config.wtf and the frame limit): kept for the launch's
     *  steps and Settings, one log line */
    fun atLaunch(flavorRoot: File): Boolean {
        val p = present(flavorRoot); val e = enabled(flavorRoot)
        val v = inCharge(p, e)
        val smart = smartNext()
        launched = v
        limitLaunched = limitAside(v, smart, keepLimit())
        lowMemLaunched = lowMemAside(v, smart)
        store?.put(KEY_OFF, p && e == false)
        runCatching {
            android.util.Log.i("WCSETUP", "Smart Graphics: " + when {
                v && smart && keepLimit() -> "installed, smart mode on (${smartWhy()}): DS Forever's frame limit stays on (the recommended settings); render size and low-memory graphics apply"
                v && smart -> "installed, smart mode on (${smartWhy()}): DS Forever's frame limit steps aside; render size and low-memory graphics apply"
                v -> "installed, smart mode off (${smartWhy()}): DS Forever's own graphics settings apply"
                p -> "installed but switched off in the game's AddOns list: DS Forever's own graphics settings apply"
                else -> "not installed: DS Forever's own graphics settings apply"
            })
        }
        return v
    }
    private fun smartWhy(): String = when { pending() != null -> "the pre-game Menu"; smartLast() != null -> "last seen"; else -> "never seen: the add-on's default" }

    /** the frame limit steps aside at [flavorRoot]'s next start (LauncherSetup's FPS cap): the same rule from the game folder */
    fun limitAsideIn(flavorRoot: File): Boolean = limitAside(read(flavorRoot), smartNext(), keepLimit())

    /**
     * SETTINGS > PERFORMANCE: Smart Graphics will be in charge at the next game start: the add-on is wanted (its Install, or a test
     * build's default) and the last start did not find it switched off in the game; or the last start found it in charge from a copy
     * Settings > Add-ons did not put in. Pure on its inputs ([nextStart])
     */
    fun inChargeNext(): Boolean {
        val a = ThirdPartyAddons.SMART_GRAPHICS
        return nextStart(runCatching { ThirdPartyAddons.coreWanted(a) }.getOrDefault(false),
            runCatching { ThirdPartyAddons.present(a, "core") }.getOrDefault(false), store?.get(KEY_OFF, false) ?: false, launched)
    }
    internal fun nextStart(wanted: Boolean, managed: Boolean, offInGame: Boolean, launched: Boolean?): Boolean =
        !offInGame && (wanted || (launched == true && !managed))

    /** SETTINGS > PERFORMANCE and the pre-game Menu: the frame limit steps aside at the next start (its row says so, never greyed) */
    fun limitAsideNext(): Boolean = limitAside(inChargeNext(), smartNext(), keepLimit())
    /** the frame limit is set aside NOW: the running game's start decided it, else the next start's rule */
    fun limitAsideNow(): Boolean = limitLaunched ?: limitAsideNext()
}

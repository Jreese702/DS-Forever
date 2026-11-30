package com.jrees.wowcompanion

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/**
 * THE SPELL RADIALS' OWN SETTINGS (the user's picks 2026-11-08: "I want to be able to pick my own icon on each radial as well" -> the
 * game's macro icon grid; "Type a name"; "Each radial should have their own individual radial behavior settings like tap or hold").
 * The spells of a radial are the add-on's (Radial.lua q2: they need secure cells); its NAME, ICON and OPENING (Hold / Tap) are the app's,
 * per character (the per-character ruling: "name-realm") and per radial SLOT (1..6, the slot of its bar command DSSRADIAL / DSSRADIAL<n>).
 * Unset: "Radial <n>", the command's own icon, the spell wheel's Open setting (HomeSettings.spellTap). A deleted radial's settings go
 * ([forget]); a new radial in that slot starts fresh.
 *
 * The bar commands wear them ([dress]): PadMapModel's command lists and a button's command come through it, so the chooser, the room's
 * button pictures and Home's bars show the radial's own name and icon.
 */
object RadialMeta {
    data class Meta(val name: String? = null, val icon: Int = 0, val tap: Boolean? = null)

    private var prefs: SharedPreferences? = null
    private var all = JSONObject()
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()

    /** the character now ("name-realm", CombatKeep.who from a current padmap); null = not known yet (nothing is saved then) */
    @Volatile var who: String? = null
        set(v) {
            if (field == v) return
            field = v
            // the k6 review (item 8): a realm-less session's "Name-" radial names fold into the real key (it wins); round 2 (items A,
            // D): only when the device's census holds the name under this realm alone, and only once what goes is kept
            if (v != null && RealmFix.foldStore(all, v, "radial_meta")) prefs?.edit()?.putString("all", all.toString())?.apply()
            synchronized(spells) { spells.clear() }                     // the other character's radials (their list comes next)
            synchronized(addonIcon) { addonIcon.clear() }
            changed()
        }

    fun init(c: Context) {
        if (prefs != null) return
        prefs = c.applicationContext.getSharedPreferences("radial_meta", Context.MODE_PRIVATE)
        all = runCatching { JSONObject(prefs?.getString("all", "{}") ?: "{}") }.getOrDefault(JSONObject())
        PadMapModel.dress = { c -> dress(c) }
    }

    fun onChange(l: () -> Unit): () -> Unit { listeners += l; return { listeners.remove(l) } }   // its removal: HostEnds
    /** a reset (ResetRun) changed the saved list: read again */
    fun reload() { all = runCatching { JSONObject(prefs?.getString("all", "{}") ?: "{}") }.getOrDefault(JSONObject()); changed() }
    private fun changed() { for (l in listeners.toList()) runCatching { l() } }

    /** the radial slot a bar command opens (DSSRADIAL = 1, DSSRADIAL<n> = n), or null for any other command */
    fun slotOf(key: String?): Int? {
        if (key == null || !key.startsWith("DSSRADIAL")) return null
        val rest = key.removePrefix("DSSRADIAL")
        return if (rest.isEmpty()) 1 else rest.toIntOrNull()?.takeIf { it in 2..6 }
    }

    private fun mine(): JSONObject? = who?.let { w -> all.optJSONObject(w) }

    fun get(slot: Int): Meta {
        val o = mine()?.optJSONObject(slot.toString()) ?: return Meta()
        return Meta(o.optString("n", "").takeIf { it.isNotEmpty() }, o.optInt("i", 0), if (o.has("t")) o.optBoolean("t") else null)
    }

    fun defaultName(slot: Int) = "Radial $slot"
    fun name(slot: Int): String = get(slot).name ?: defaultName(slot)
    /** the chosen icon, 0 = none chosen (the caller's own fallback) */
    fun icon(slot: Int): Int = get(slot).icon
    /** Tap (true: opens and stays) or Hold (false: open while held); unset = the spell wheel's Open setting */
    fun tap(slot: Int): Boolean = get(slot).tap ?: HomeSettings.spellTap

    private fun edit(slot: Int, f: (JSONObject) -> Unit) {
        val w = who ?: return
        val per = all.optJSONObject(w) ?: JSONObject().also { all.put(w, it) }
        val o = per.optJSONObject(slot.toString()) ?: JSONObject().also { per.put(slot.toString(), it) }
        f(o)
        prefs?.edit()?.putString("all", all.toString())?.apply()
        changed()
    }

    /** a typed name; blank = back to "Radial <n>" (at most [NAME_MAX] characters) */
    fun setName(slot: Int, name: String) = edit(slot) { o ->
        val t = name.trim().take(NAME_MAX)
        if (t.isEmpty()) o.remove("n") else o.put("n", t)
    }
    fun setIcon(slot: Int, fileID: Int) = edit(slot) { o -> if (fileID > 0) o.put("i", fileID) else o.remove("i") }
    fun setTap(slot: Int, tap: Boolean) = edit(slot) { o -> o.put("t", tap) }

    /** radial [slot] was deleted: its settings go (a new radial there starts fresh) */
    fun forget(slot: Int) {
        val w = who ?: return
        val per = all.optJSONObject(w) ?: return
        if (per.remove(slot.toString()) == null) return
        prefs?.edit()?.putString("all", all.toString())?.apply()
        changed()
    }

    /** the radials that exist now (the add-on's slots): any other slot's settings go */
    fun keepOnly(slots: Collection<Int>) {
        val w = who ?: return
        val per = all.optJSONObject(w) ?: return
        val gone = per.keys().asSequence().toList().filter { k -> k.toIntOrNull() !in slots }
        if (gone.isEmpty()) return
        for (k in gone) per.remove(k)
        prefs?.edit()?.putString("all", all.toString())?.apply()
        changed()
    }

    /**
     * THE CHOSEN ICON ON THE BUTTON (Radial.lua q10; the user: "My spell radials show books instead of the picked spell icon on the
     * action bars and tap to cast" - the icon CHOSEN for the radial in the Controller room): radial [slot]'s buttons - Home's spell
     * circle on every layer, the tap-to-cast bar, the Controller room - wear its chosen icon ([icon]); [Pick.id] is the radial's spell
     * wearing that icon (its state, cooldown and rank badge follow it), 0 when none of its spells wears it (the icon alone: no cooldown,
     * no state). No chosen icon: its first spell. The spells come from the add-on's `sradial` list ([onSpellRadials]); the top bar is
     * the add-on's own, so the choice is told to it ([iconsToTell], PadMapModel.radialIconCells; the list's `ic` says what it holds).
     * q9's last-cast pick is gone.
     */
    data class Pick(val id: Int, val icon: Int)
    /** slot -> its spells in order (id, icon; 0 = not known), from the latest list */
    private val spells = HashMap<Int, List<Pair<Int, Int>>>()
    /** slot -> the icon the add-on holds (the list's `ic`; 0 = none) */
    private val addonIcon = HashMap<Int, Int>()

    /** radial [slot]'s buttons now: its chosen icon (with its spell, if one wears it), else its first spell; null = nothing to show */
    fun pick(slot: Int): Pick? {
        val list = synchronized(spells) { spells[slot] } ?: emptyList()
        val chosen = icon(slot)
        if (chosen > 0) return Pick(list.firstOrNull { it.second == chosen }?.first ?: 0, chosen)
        return list.firstOrNull()?.let { Pick(it.first, it.second) }
    }
    /** the buttons of the radial bar command [key] opens (DSSRADIAL / DSSRADIAL<n>); null for any other command */
    fun face(key: String?): Pick? = slotOf(key)?.let { pick(it) }

    /** every `sradial` list (Radial.lua q2 / q10): each radial's spells and the icon the add-on holds */
    fun onSpellRadials(msg: JSONObject) {
        if (msg.optString("type") != "sradial") return
        val list = msg.optJSONObject("r")?.optJSONArray("list") ?: return
        val now = HashMap<Int, List<Pair<Int, Int>>>()
        val held = HashMap<Int, Int>()
        for (k in 0 until list.length()) {
            val o = list.optJSONObject(k) ?: continue
            val u = o.optInt("u", 0).takeIf { it in 1..6 } ?: continue
            val items = o.optJSONArray("items")
            now[u] = (0 until (items?.length() ?: 0)).mapNotNull { items!!.optJSONObject(it) }
                .mapNotNull { e -> e.optInt("id", 0).takeIf { it > 0 }?.let { it to e.optInt("i", 0) } }
            held[u] = o.optInt("ic", 0)
        }
        // an add-on before q10 has no icon to take (its list never says `ic`): nothing is told to it
        takesIcons = (msg.optString("v").removePrefix("q").toIntOrNull() ?: 0) >= 10
        synchronized(addonIcon) { addonIcon.clear(); addonIcon.putAll(held) }
        val same = synchronized(spells) { (spells == now).also { if (!it) { spells.clear(); spells.putAll(now) } } }
        if (!same) changed()
    }

    /**
     * q10: the chosen icons the add-on does not hold yet -> (slot, file id; 0 = cleared), for the radials the latest list names. Empty
     * while the character is not known (no choice is read then) or no list came. The host taps them in (PadMapModel.radialIconCells),
     * out of combat; the next list's `ic` confirms each.
     */
    @Volatile private var takesIcons = false
    fun iconsToTell(): List<Pair<Int, Int>> {
        if (who == null || !takesIcons) return emptyList()
        val held = synchronized(addonIcon) { HashMap(addonIcon) }
        return held.keys.sorted().mapNotNull { slot -> icon(slot).let { want -> if (want != (held[slot] ?: 0)) slot to want else null } }
    }

    /** a spell radial's command wears its radial's name and its buttons' icon ([pick]: the chosen one, else its first spell's), else the command's */
    fun dress(c: PadMapModel.Command): PadMapModel.Command {
        val slot = slotOf(c.key) ?: return c
        val m = get(slot)
        return c.copy(name = m.name ?: defaultName(slot), icon = pick(slot)?.icon?.takeIf { it > 0 } ?: c.icon)
    }

    const val NAME_MAX = 24
}

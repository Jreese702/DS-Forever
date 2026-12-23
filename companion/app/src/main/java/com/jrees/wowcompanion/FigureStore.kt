package com.jrees.wowcompanion

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** what a character wears, as the picture needs it: [sex] 0 man, 1 woman; [worn] slot -> item and the look the game shows for it (null = the
 *  item's own look). Whatever is worn is drawn, helm and cloak too. [left]: the left shoulder's own look, null = both show the same. */
data class FigureOutfit(val race: Int, val sex: Int, val cls: Int, val worn: Map<Int, Pair<Int, Int?>>, val left: Int? = null) {
    /** the pieces whose look nobody has told yet. "The game has no other look" is an answer too (`look` 0, Bags.lua bags-look3): such a
     *  piece shows its item's own look and is waited for no longer. Not part of what the outfit is: the same picture either way */
    var silent: Set<Int> = worn.filterValues { it.second == null }.keys; private set

    fun look(choices: List<Int>) = FigureRules.Look(race, sex, cls, worn.mapValues { (s, w) -> FigureRules.Worn(w.first, w.second, left.takeIf { s == FigureRules.SHOULDER }) }, choices = choices)

    internal fun json(): JSONObject = JSONObject().put("race", race).put("sex", sex).put("cls", cls).put("worn", JSONArray().also { a ->
        worn.toSortedMap().forEach { (s, w) -> a.put(JSONArray().put(s).put(w.first).put(w.second ?: 0)) } }).also { if (left != null) it.put("left", left) }

    companion object {
        /** the slots a figure shows */
        val SLOTS = setOf(1, 3, 4, 5, 6, 7, 8, 9, 10, 15, 16, 17, 18, 19)
        private val CLASSES = mapOf("WARRIOR" to 1, "PALADIN" to 2, "HUNTER" to 3, "ROGUE" to 4, "PRIEST" to 5, "SHAMAN" to 7, "MAGE" to 8,
            "WARLOCK" to 9, "DRUID" to 11)

        /** from the add-on's two documents; null = they do not say enough (an older add-on, the first moments of a login) */
        fun of(who: CharWho?, equipped: JSONObject?): FigureOutfit? {
            val sex = FigureRules.sexOf(who?.sex ?: return null) ?: return null
            val race = who.raceId ?: return null
            val cls = CLASSES[who.clsFile] ?: return null
            val slots = equipped?.optJSONArray("slots") ?: return null
            val looks = wornLooks(equipped)
            val worn = HashMap<Int, Pair<Int, Int?>>(); val silent = HashSet<Int>()
            for (i in 0 until slots.length()) {
                val o = slots.optJSONObject(i) ?: continue
                val s = o.optInt("slot"); val item = o.optInt("id")
                // who.helm / who.cloak are not asked: this game answers "hidden" for a helm everybody sees, and its switch does nothing (the owner's Thor, 2026-12-23)
                if (s !in SLOTS || item <= 0) continue
                worn[s] = item to looks[s]
                if (o.opt("look") !is Number) silent += s
            }
            return FigureOutfit(race, sex, cls, worn, wornLeftShoulder(equipped).takeIf { FigureRules.SHOULDER in worn }).also { it.silent = silent }
        }

        internal fun of(o: JSONObject): FigureOutfit {
            val a = o.getJSONArray("worn")
            return FigureOutfit(o.getInt("race"), o.getInt("sex"), o.getInt("cls"), (0 until a.length()).associate { i ->
                a.getJSONArray(i).let { it.getInt(0) to (it.getInt(1) to it.getInt(2).takeIf { l -> l > 0 }) } }, o.optInt("left").takeIf { it > 0 })
        }
    }
}

/**
 * WHEN AN OUTFIT IS THE ONE TO DRAW. The add-on asks for the looks out of a fight only and up to three times, 5 s apart, so an outfit with
 * a silent slot waits [ASKING_MS] out of a fight before that slot's item look is taken: a piece put on in a fight is never mixed in with
 * the wrong look. One with every look answered only waits for the player to stop changing gear.
 */
class FigureWish {
    private var who: String? = null
    private var outfit: FigureOutfit? = null
    private var since = 0L

    /** [who]'s outfit now; the one to save, or null = not yet (ask again in [waitMs]) or nothing new */
    fun step(who: String?, now: FigureOutfit?, fight: Boolean, at: Long): FigureOutfit? {
        if (who != this.who || now != outfit || fight) { this.who = who; since = at }
        outfit = now                                       // the same one may have more of its looks told by now
        return if (who == null || now == null || fight || at - since < need(now)) null else now
    }
    /** how long until [step] may say yes; null = not without another document */
    fun waitMs(at: Long, fight: Boolean): Long? = outfit?.takeIf { who != null && !fight }?.let { (need(it) - (at - since)).coerceAtLeast(0L) }

    private fun need(o: FigureOutfit) = if (o.silent.isEmpty()) SETTLE_MS else ASKING_MS

    companion object { const val SETTLE_MS = 1_250L; const val ASKING_MS = 20_000L }
}

/**
 * THE CHARACTER PICTURES THIS DEVICE KEEPS: the pictures (WebP, clear ground), the last outfit seen per character (the wish), the face
 * choices per character, and what could not be drawn. All in the app's private storage; characters only as a hash, never a name. Nothing
 * here touches the game's files. Any thread; the file is small and read once.
 */
class FigureStore(private val dir: File, private val clock: () -> Long = { System.currentTimeMillis() }) {
    /** a picture to make */
    class Job(val who: String, val key: String, val outfit: FigureOutfit, val choices: List<Int>)
    /** what the room shows: [file] null = the class emblem; [old] = it shows the outfit before (new gear waits for the game to close);
     *  [unchosen] = the face is still the default one */
    data class View(val file: File?, val key: String?, val old: Boolean, val unchosen: Boolean)

    private val f = File(dir, "state.json")
    private val s: JSONObject by lazy { runCatching { JSONObject(f.readText()) }.getOrElse { JSONObject() } }
    private val listeners = java.util.concurrent.CopyOnWriteArrayList<() -> Unit>()
    /** told (on the changing thread) when a picture, a wish or a face changed */
    fun onChange(l: () -> Unit): () -> Unit { listeners.add(l); return { listeners.remove(l) } }
    private fun tell() = listeners.forEach { runCatching { it() } }

    private fun part(n: String): JSONObject = s.optJSONObject(n) ?: JSONObject().also { s.put(n, it) }
    private fun save() {
        dir.mkdirs()
        val t = File(f.path + ".part"); t.writeText(s.toString())
        if (!t.renameTo(f)) { f.delete(); t.renameTo(f) }
    }
    private fun ints(a: JSONArray?): List<Int> = if (a == null) emptyList() else List(a.length()) { a.getInt(it) }
    /** the newest [n] entries of [name] stay (their "at") */
    private fun keep(name: String, n: Int) {
        val p = part(name)
        p.keys().asSequence().toList().sortedByDescending { p.getJSONObject(it).optLong("at") }.drop(n).forEach { p.remove(it) }
    }

    // ---- the wish

    /** [who]'s outfit to draw once the game is closed; written only when it changed */
    fun wish(who: String, o: FigureOutfit) {
        synchronized(this) {
            if (wish(who) == o) return
            part("wish").put(hash(who), JSONObject().put("at", clock()).put("o", o.json()))
            keep("wish", WISHES); save()
        }
        tell()
    }
    @Synchronized fun wish(who: String): FigureOutfit? = wishOf(hash(who))
    private fun wishOf(h: String): FigureOutfit? = part("wish").optJSONObject(h)?.let { runCatching { FigureOutfit.of(it.getJSONObject("o")) }.getOrNull() }

    // ---- the face (the picker's side)

    /** what the player may choose, in the game's order; empty = not known yet (it is read with the first picture tried for this race) */
    @Synchronized fun options(race: Int, sex: Int, cls: Int): List<FigureRules.Option> = part("options").optJSONObject("$race.$sex.$cls")?.optJSONArray("l")
        ?.let { a -> List(a.length()) { i -> a.getJSONArray(i).let { o -> FigureRules.Option(o.getInt(0), ints(o.getJSONArray(2)), o.getInt(1), ints(o.optJSONArray(3)), o.optString(4),
            o.optJSONArray(5)?.let { n -> List(n.length()) { n.getString(it) } }.orEmpty()) } } }.orEmpty()
    @Synchronized fun options(o: FigureOutfit, list: List<FigureRules.Option>) {
        val l = JSONArray().also { a -> list.forEach { a.put(JSONArray().put(it.id).put(it.default).put(JSONArray(it.choices))
            .put(JSONArray(it.colours)).put(it.name).put(JSONArray(it.names))) } }
        val k = "${o.race}.${o.sex}.${o.cls}"
        if (part("options").optJSONObject(k)?.optJSONArray("l")?.toString() == l.toString()) return
        part("options").put(k, JSONObject().put("at", clock()).put("l", l)); keep("options", WISHES); save()
    }
    /** the face as the pictures' keys know it: the completed one, told by what differs from the default. So never chosen, the defaults kept on
     *  purpose and options not known yet are one picture */
    private fun faceKey(o: FigureOutfit, face: List<Int>): List<Int> {
        val l = if (face.isEmpty()) emptyList() else options(o.race, o.sex, o.cls)
        return if (l.isEmpty()) face else FigureFace.full(l, face).filterIndexed { i, c -> c != l[i].default }
    }
    /** the choices [who]'s player made (one per [options] entry); empty = never chosen, the first allowed ones are drawn */
    @Synchronized fun choices(who: String): List<Int> = faceOf(hash(who))
    private fun faceOf(h: String) = ints(part("face").optJSONObject(h)?.optJSONArray("c"))
    fun choose(who: String, choices: List<Int>) {
        synchronized(this) {
            if (choices(who) == choices) return
            part("face").put(hash(who), JSONObject().put("at", clock()).put("c", JSONArray(choices))); keep("face", 100); save()
        }
        tell()
    }

    /** the picker's small heads of [who]: the file and the choice each shows, in order; those of another character of the same race and
     *  sex (or of the face before) until its own are made; null = none yet */
    @Synchronized fun heads(who: String): Pair<File, List<Int>>? {
        val h = hash(who); val o = wishOf(h) ?: return null; val p = part("heads")
        fun of(x: String) = p.optJSONObject(x)?.takeIf { it.optInt("race") == o.race && it.optInt("sex") == o.sex }
            ?.let { headsFile(it.optString("key")) to ints(it.optJSONArray("c")) }?.takeIf { it.second.isNotEmpty() && it.first.isFile }
        return of(h) ?: p.keys().asSequence().toList().firstNotNullOfOrNull { of(it) }
    }
    private fun headsFile(key: String) = File(dir, "$key.heads")

    /** the heads to make: only for a character whose own picture is there (the picker's door stands under it), again when the face or the
     *  game changed. A race without any is remembered too */
    @Synchronized fun headsDue(build: String): List<Job> = wishes(build).filter { file(it.key).isFile }.map { j ->
        val o = j.outfit.copy(worn = emptyMap())
        Job(j.who, hash("heads|" + key(build, o, faceKey(o, j.choices))), o, j.choices)
    }.filter { !crashes(it.key) && part("heads").optJSONObject(it.who)?.optString("key") != it.key }.take(HEADS_PER_RUN)

    /** [shown]: the choices on the sheet that [write] writes; empty = nothing to show, not asked again */
    fun headsMade(job: Job, shown: List<Int>, write: (File) -> Unit) {
        val t = File(dir, "${job.key}.heads.part")
        if (shown.isNotEmpty()) try { write(t) } catch (e: Throwable) { t.delete(); throw e }
        synchronized(this) {
            if (shown.isNotEmpty()) { headsFile(job.key).delete(); check(t.renameTo(headsFile(job.key))) { "the heads could not be saved" } }
            part("heads").put(job.who, JSONObject().put("at", clock()).put("key", job.key).put("race", job.outfit.race).put("sex", job.outfit.sex).put("c", JSONArray(shown)))
            keep("heads", WISHES); save()
            val used = part("heads").let { p -> p.keys().asSequence().map { p.getJSONObject(it).optString("key") + ".heads" }.toSet() }
            dir.listFiles { x -> x.name.contains(".heads") && x.name !in used }?.forEach { it.delete() }
        }
        tell()
    }

    // ---- the pictures

    fun file(key: String) = File(dir, "$key.webp")

    /** what the room shows for [who] in game build [build] */
    @Synchronized fun view(who: String, build: String): View {
        val h = hash(who); val face = faceOf(h)
        val none = View(null, null, false, face.isEmpty())
        val o = wishOf(h) ?: return none
        val k = key(build, o, faceKey(o, face))
        val last = part("shown").optJSONObject(h)?.takeIf { it.optInt("race") == o.race && it.optInt("sex") == o.sex }?.optString("key")
        if (file(k).isFile) {
            if (last != k) { shown(h, k, o); save(); file(k).setLastModified(clock()) }
            return none.copy(file = file(k), key = k)
        }
        // an outfit that was tried and lacks a file or cannot be drawn: the emblem, never the old gear for good
        if (last == null || part("failed").has(k) || crashes(k) || !file(last).isFile) return none
        return none.copy(file = file(last), key = last, old = true)
    }
    private fun shown(h: String, k: String, o: FigureOutfit) {
        part("shown").put(h, JSONObject().put("at", clock()).put("key", k).put("race", o.race).put("sex", o.sex)); keep("shown", WISHES)
    }

    /** the pictures to make now, the last seen character first. [since]: what lacked files before that is worth
     *  another try, [wifi] = they may come now (so is what only waited for that) */
    @Synchronized fun due(build: String, since: Long = 0L, wifi: Boolean = false): List<Job> =
        wishes(build).filter { !file(it.key).isFile && mayTry(it.key, since, wifi) }.take(PER_RUN)

    /** the picture [who] waits for while the game runs ([LiveFigure]): the outfit noted last and the face chosen last. null = it is there,
     *  cannot be drawn at all, or took the app down twice. What only failed for its files or for memory may be tried */
    @Synchronized fun liveJob(who: String, build: String): Job? {
        val h = hash(who); val o = wishOf(h) ?: return null; val face = faceOf(h)
        val j = Job(h, key(build, o, faceKey(o, face)), o, face)
        val e = part("failed").optJSONObject(j.key)
        return j.takeUnless { file(it.key).isFile || crashes(it.key) || e != null && !e.optBoolean("again") && !e.optBoolean("wifi") }
    }
    /** the bodies the kit needs: of every character noted, as (race, sex) */
    @Synchronized fun bodies(): Set<Pair<Int, Int>> = part("wish").let { p -> p.keys().asSequence().toList().mapNotNull { wishOf(it) }.map { it.race to it.sex }.toSet() }
    /** two failed tries within a day ([begin]) */
    @Synchronized fun gaveUp(key: String): Boolean = crashes(key)

    private fun wishes(build: String): List<Job> {
        val p = part("wish")
        return p.keys().asSequence().toList().sortedByDescending { p.getJSONObject(it).optLong("at") }.mapNotNull { h ->
            wishOf(h)?.let { o -> faceOf(h).let { Job(h, key(build, o, faceKey(o, it)), o, it) } } }
    }

    private fun mayTry(k: String, since: Long, wifi: Boolean): Boolean {
        if (crashes(k)) return false                                               // it took the app down each time
        val e = part("failed").optJSONObject(k) ?: return true
        if ((e.optJSONArray("miss")?.length() ?: 0) > 0 && (since <= clock() && e.optLong("at") < since || wifi && e.optBoolean("wifi"))) return true
        // the game brings the art of worn gear itself while it runs, so a missing file is worth another look, but not at every close
        val wait = RETRY_MS.getOrNull(e.optInt("n").coerceAtLeast(1) - 1) ?: return false
        return e.optBoolean("again") && (clock() - e.optLong("at")).let { it < 0 || it >= wait }
    }

    /** a picture is being made: a crash of the drawing leaves the mark behind; [end] takes it away. It lapses after a day: Android's kills and
     *  an app update leave one too, and those are not the drawing's fault */
    @Synchronized fun begin(key: String) {
        val p = part("trying")
        p.keys().asSequence().toList().filter { marks(it) == 0 }.forEach { p.remove(it) }
        val was = p.optJSONObject(key)
        p.put(key, JSONObject().put("n", marks(key) + 1).put("at", clock()))
        try { save() } catch (e: java.io.IOException) { if (was == null) p.remove(key) else p.put(key, was); throw e }      // not begun
    }
    private fun marks(k: String): Int = part("trying").optJSONObject(k)?.takeIf { clock() - it.optLong("at") in 0 until MARK_MS }?.optInt("n") ?: 0
    private fun crashes(k: String) = marks(k) >= CRASHES
    @Synchronized fun end(key: String) { part("trying").remove(key); save() }

    fun made(job: Job, write: (File) -> Unit) {
        dir.mkdirs()
        dir.listFiles { x -> x.name.endsWith(".webp.part") }?.forEach { it.delete() }      // left by a kill
        val t = File(dir, "${job.key}.webp.part")
        try { write(t) } catch (e: Throwable) { t.delete(); throw e }
        synchronized(this) {
            if (!t.renameTo(file(job.key))) { file(job.key).delete(); check(t.renameTo(file(job.key))) { "the picture could not be saved" } }
            file(job.key).setLastModified(clock())
            shown(job.who, job.key, job.outfit)
            part("failed").remove(job.key); save()
            // what another character shows stays, however many outfits this one went through
            val inUse = part("shown").let { p -> p.keys().asSequence().map { file(p.getJSONObject(it).optString("key")) }.toSet() }
            dir.listFiles { x -> x.name.endsWith(".webp") }?.sortedWith(compareByDescending<File> { it in inUse }.thenByDescending { it.lastModified() })
                ?.drop(PICTURES)?.forEach { it.delete() }
        }
        tell()
    }

    /** the saved picture of [key] cannot be read (cut by a power loss): it is made again */
    @Synchronized fun broken(key: String) { file(key).delete() }

    // ---- why there is no picture (the room, the setting, the problem report)

    /** how the last run ended, in [FigureSays]' code and the log's words; kept, or the reason goes with the short system log */
    fun ran(code: FigureSays.Code, why: String) {
        synchronized(this) { s.put("run", JSONObject().put("at", clock()).put("code", code.name).put("why", why.take(300))); save() }
        tell()
    }

    /** [since] as in [due] */
    @Synchronized fun why(who: String, build: String, since: Long): FigureSays.Why = whyOf(hash(who), build, since)
    /** the same for the outfit noted last, whoever wore it: before the game has told who plays */
    @Synchronized fun whyLast(build: String, since: Long): FigureSays.Why =
        part("wish").let { p -> p.keys().asSequence().toList().maxByOrNull { p.getJSONObject(it).optLong("at") } }?.let { whyOf(it, build, since) } ?: FigureSays.Why(FigureSays.Code.GAME)
    private fun whyOf(h: String, build: String, since: Long): FigureSays.Why {
        val o = wishOf(h) ?: return FigureSays.Why(FigureSays.Code.GAME)
        val k = key(build, o, faceKey(o, faceOf(h)))
        if (file(k).isFile) return FigureSays.Why(FigureSays.Code.FINE)
        if (crashes(k)) return FigureSays.Why(FigureSays.Code.CRASHED)
        val run = s.optJSONObject("run"); val e = part("failed").optJSONObject(k)
        if (e != null) {
            val n = e.optJSONArray("miss")?.length() ?: 0; val why = e.optString("why")
            val spent = e.optInt("n") > RETRY_MS.size
            return when {
                n > 0 && since <= clock() && e.optLong("at") < since -> FigureSays.Why(FigureSays.Code.NOTED)      // switched on since: its turn comes
                n > 0 && e.optBoolean("wifi") -> FigureSays.Why(FigureSays.Code.WIFI)
                !e.optBoolean("again") || spent -> FigureSays.Why(FigureSays.Code.CANNOT, piece = why)
                n > 0 -> FigureSays.Why(if (e.optBoolean("lost")) FigureSays.Code.SERVERS else FigureSays.Code.UNHAD, n)
                else -> FigureSays.Why(FigureSays.codeOf(why))
            }
        }
        // a run's own trouble counts until the outfit it did not get to is another one
        val code = run?.takeIf { it.optLong("at") >= (part("wish").optJSONObject(h)?.optLong("at") ?: 0L) }?.let { r -> FigureSays.Code.entries.firstOrNull { it.name == r.optString("code") } }
        return FigureSays.Why(code?.takeIf { it != FigureSays.Code.FINE } ?: FigureSays.Code.NOTED)
    }

    /** the picture of [key] is made, or did not come of a try since [from] (an older failure is why it is tried again) */
    @Synchronized fun settled(key: String, from: Long): Boolean = file(key).isFile || (part("failed").optJSONObject(key)?.optLong("at") ?: -1L) >= from || crashes(key)
    fun now(): Long = clock()

    /** may Play wait for [key]'s picture? At most twice for one, so one that takes too long never holds every start */
    @Synchronized fun grace(key: String): Boolean {
        val n = part("grace").optJSONObject(key)?.optInt("n") ?: 0
        if (n >= GRACES) return false
        part("grace").put(key, JSONObject().put("at", clock()).put("n", n + 1)); keep("grace", WISHES)
        return runCatching { save() }.isSuccess
    }

    /** the problem report's lines: when and why, never who */
    @Synchronized fun report(build: String, since: Long, at: (Long) -> String): List<String> {
        val out = ArrayList<String>(); val p = part("wish")
        val h = p.keys().asSequence().toList().maxByOrNull { p.getJSONObject(it).optLong("at") }
        if (h == null) out += "Last outfit noted: none"
        else {
            val o = wishOf(h); val k = o?.let { key(build, it, faceKey(it, faceOf(h))) }
            out += "Last outfit noted: ${at(p.getJSONObject(h).optLong("at"))}, ${o?.worn?.size ?: 0} pieces, ${o?.worn?.values?.count { it.second != null } ?: 0} looks told"
            out += "Its picture: " + whyOf(h, build, since).let { w -> if (w.code == FigureSays.Code.FINE) "made ${at(file(k!!).lastModified())}" else "none (${w.code.name.lowercase()})" }
            k?.let { part("failed").optJSONObject(it) }?.let { e ->
                val miss = e.optJSONArray("miss")
                out += "Its last failure: ${at(e.optLong("at"))}, try ${e.optInt("n")}: ${e.optString("why")}" + (if ((miss?.length() ?: 0) == 0) "" else
                    "; ${miss!!.length()} files missing: " + (0 until minOf(miss.length(), 12)).joinToString(" ") { i -> miss.getJSONArray(i).let { "${it.getInt(0)} ${it.getString(1).lowercase()}" } })
            }
        }
        out += "Last run: " + (s.optJSONObject("run")?.let { "${at(it.optLong("at"))}: ${it.optString("why")}" } ?: "none yet")
        out += "Outfits noted ${p.length()}, pictures kept ${dir.listFiles { x -> x.name.endsWith(".webp") }?.size ?: 0}"
        return out
    }

    /** remembered, so it is not tried at every close: [again] = it may work another day ([missing] files, no answer), else never for this key;
     *  [wifi] = it only waits for a network; [lost] = the servers were asked and did not deliver */
    fun failed(job: Job, why: String, missing: List<FigureNeed>, again: Boolean, wifi: Boolean = false, lost: Boolean = false) {
        synchronized(this) {
            val p = part("failed")
            p.put(job.key, JSONObject().put("at", clock()).put("n", (p.optJSONObject(job.key)?.optInt("n") ?: 0) + if (wifi) 0 else 1).put("why", why)
                .put("again", again).put("wifi", wifi).put("lost", lost)
                .put("miss", JSONArray().also { a -> missing.forEach { a.put(JSONArray().put(it.file).put(it.kind.name)) } }))
            keep("failed", 40); save()
        }
        tell()
    }

    companion object {
        /** bump when the drawing or the dressing changes what comes out, or when it can read what it refused before (a new table layout) */
        const val RENDERER = 3
        const val PICTURES = 20
        /** fewer than [PICTURES]: a shown picture is never the one that goes */
        const val WISHES = 12
        const val PER_RUN = 5
        /** a sheet of heads is some fifty small pictures */
        const val HEADS_PER_RUN = 2
        private const val CRASHES = 2
        private const val GRACES = 2
        private const val MARK_MS = 24 * 3_600_000L
        private val RETRY_MS = longArrayOf(20 * 60_000L, 24 * 3_600_000L, 72 * 3_600_000L, 7 * 24 * 3_600_000L)

        private fun hash(t: String) = MessageDigest.getInstance("SHA-256").digest(t.toByteArray()).take(12).joinToString("") { "%02x".format(it) }

        fun key(build: String, o: FigureOutfit, choices: List<Int>): String = hash("$RENDERER|$build|${o.race}|${o.sex}|${o.cls}|${choices.sorted()}|" +
            o.worn.toSortedMap().map { (s, w) -> "$s:" + (w.second?.let { "look $it" } ?: "item ${w.first}") +
                (if (s in 16..18) " ${w.first}" else "") +                  // where a weapon hangs is the item's, not the look's
                (if (s == FigureRules.SHOULDER && o.left != null) " left ${o.left}" else "") })

        @Volatile private var one: FigureStore? = null
        fun of(ctx: Context): FigureStore = one ?: synchronized(this) { one ?: FigureStore(File(ctx.applicationContext.noBackupFilesDir, "figure")).also { one = it } }
        /** the one in use, if any: a run's outcome is told to it */
        fun known(): FigureStore? = one
        fun useForTest(s: FigureStore?) { one = s }
    }
}

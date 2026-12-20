package com.jrees.wowcompanion

import android.content.Context
import android.util.Log

/**
 * ONE LINE PER NETWORK STALL (issues 582 / 560, 11-23, logging only: hangs in fights and returns to the login screen, where the
 * device kept up - key lag 11-16 ms - and the game's traffic stopped for 5 s, a dozen times in 7 minutes). While the run is in the
 * world, a run of [MIN_S] or more seconds in which the game received under [QUIET_BYTES] a second is a stall; when it ends (or the
 * game screen goes) one WCNET line (logcat and the report's own log, DiagLog) says how long, what was received and sent meanwhile (sending with nothing back = the server or
 * the path is silent), the Wi-Fi signal, link speed and band at the stall's [MIN_S]th second, whether the default network changed,
 * and the game's own latency (the add-on's read-only GetNetStats, Hub hub75, with its age). Never the network's name or address.
 *
 * Permissions: none new. The signal comes from the connection's own capabilities (ACCESS_NETWORK_STATE, declared) or the Wi-Fi
 * service's connection info (ACCESS_WIFI_STATE, declared); without location access Android blanks only the network's name and
 * address, which this never reads. Where Android gives no signal the line says "wifi signal ?".
 */
object NetStall {
    const val QUIET_BYTES = 200L
    const val MIN_S = 3
    /**
     * WHICH STALL LINES ARE WRITTEN (issue 722, the owner's pick 12-19 "Logging: 56 + 722"): a run capped at 60 lines stopped at stall 60,
     * so stalls 61-78 - the last four minutes, the freeze the player reported from - were counted and never written. Now the run's first
     * [FIRST_LINES] are written as they come, every stall of [LONG_S] s or more too, and the rest wait in a ring of the newest
     * [RECENT_LINES] ([Keeper]): the report shows the ones still waiting ([summary]) and the run's end writes them ([runEnds]), so the
     * newest stalls are always there and a long freeze never floods the report's own log.
     */
    const val FIRST_LINES = 20
    const val RECENT_LINES = 40
    const val LONG_S = 10

    /** what a stall was ([feed]'s answer when one ends); [startMs] = its first quiet second (epoch ms; 0 = not known) */
    class Stall(val seconds: Int, val rxBytes: Long, val txBytes: Long, val wifiAt: String, val netAt: String?, val startMs: Long = 0L)

    /** the pure core: one second's received / sent bytes in, a finished [Stall] out ([clock]: epoch ms, the stall's start; [snapshot]
     *  stays the last parameter, so `Tracker { ... }` is still the link read) */
    class Tracker(private val clock: () -> Long = { System.currentTimeMillis() },
                  private val snapshot: () -> Pair<String, String?> = { "wifi ?" to null }) {
        private var secs = 0
        private var rx = 0L
        private var tx = 0L
        private var wifi = ""
        private var net: String? = null
        private var startMs = 0L
        /** seconds of the current quiet run (0 = none) */
        val quietNow: Int get() = secs

        /** one second: [inWorld] = the run is in the world now (a quiet run starts only then; one under way runs to its end) */
        fun feed(rxBytes: Long, txBytes: Long, inWorld: Boolean): Stall? {
            if (rxBytes < QUIET_BYTES) {
                if (secs == 0 && !inWorld) return null
                if (secs == 0) startMs = runCatching(clock).getOrDefault(0L)
                secs++; rx += rxBytes.coerceAtLeast(0L); tx += txBytes.coerceAtLeast(0L)
                if (secs == MIN_S) { val (w, n) = runCatching(snapshot).getOrDefault("wifi ?" to null); wifi = w; net = n }
                return null
            }
            return end()
        }

        /** the quiet run ends now (traffic back, or the game screen went): the stall, or null when it was shorter than [MIN_S] */
        fun end(): Stall? {
            val s = if (secs >= MIN_S) Stall(secs, rx, tx, wifi, net, startMs) else null
            secs = 0; rx = 0L; tx = 0L; wifi = ""; net = null; startMs = 0L
            return s
        }
    }

    /**
     * the stall lines' keeper (pure; issue 722, see [FIRST_LINES]): [offer] says whether a line is written now (the run's first
     * [first], or a stall of [longS] s or more) or waits in the ring of the newest [recent] (the oldest waiting one dropped)
     */
    class Keeper(private val first: Int = FIRST_LINES, private val recent: Int = RECENT_LINES, private val longS: Int = LONG_S) {
        private var offered = 0
        private val ring = ArrayDeque<String>()
        /** waiting lines dropped from the ring this run (never written) */
        var dropped = 0; private set
        /** true = write [line] now; false = it waits ([waiting] / [drain]) */
        fun offer(line: String, seconds: Int): Boolean {
            offered++
            if (offered <= first || seconds >= longS) return true
            ring.addLast(line)
            while (ring.size > recent) { ring.removeFirst(); dropped++ }
            return false
        }
        /** the lines still waiting, oldest first */
        fun waiting(): List<String> = ring.toList()
        /** the waiting lines, taken (the run's end writes them) */
        fun drain(): List<String> = ring.toList().also { ring.clear() }
        fun reset() { offered = 0; ring.clear(); dropped = 0 }
    }

    /**
     * THE LAST FIVE MINUTES IN NUMBERS (issue 722, the owner's pick 12-19: the report said "78 stalls, the longest 29 s" and nothing of the
     * moment it was made): each second's received / sent bytes and whether it was quiet in the world, the newest [WINDOW_S]; [words]:
     * "in the last 5 min 212 s quiet in the world; the last minute rx 1.7 KB, tx 1.6 KB". Pure (the tests): [add]'s [atS] = the
     * second (epoch s), so seconds the device slept are not counted as anything
     */
    class Recent {
        private val at = LongArray(WINDOW_S); private val rx = LongArray(WINDOW_S); private val tx = LongArray(WINDOW_S)
        private val quiet = BooleanArray(WINDOW_S)
        private var n = 0; private var head = 0
        fun add(atS: Long, rxBytes: Long, txBytes: Long, inWorld: Boolean) {
            at[head] = atS; rx[head] = rxBytes.coerceAtLeast(0L); tx[head] = txBytes.coerceAtLeast(0L)
            quiet[head] = inWorld && rxBytes < QUIET_BYTES
            head = (head + 1) % WINDOW_S; if (n < WINDOW_S) n++
        }
        fun reset() { n = 0; head = 0 }
        fun words(nowS: Long): String {
            var q = 0; var r = 0L; var t = 0L; var seen = 0
            for (i in 0 until n) {
                val age = nowS - at[i]
                if (age < 0 || age >= WINDOW_S) continue
                seen++
                if (quiet[i]) q++
                if (age < 60) { r += rx[i]; t += tx[i] }
            }
            if (seen == 0) return "no traffic read in the last 5 min"
            return "in the last 5 min $q s quiet in the world; the last minute rx ${bytes(r)}, tx ${bytes(t)}"
        }
        companion object { const val WINDOW_S = 300 }
    }

    /** a stall's start in the line: "from 17:13:19" (the device's clock), "" = not known */
    fun startWords(ms: Long): String =
        if (ms <= 0L) "" else " from " + java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US).format(java.util.Date(ms))

    /** "1.2 KB" / "380 B" (pure) */
    fun bytes(b: Long): String = if (b >= 1024) "%.1f KB".format(java.util.Locale.US, b / 1024.0) else "$b B"

    /** "wifi -67 dBm, 433 Mb/s, 5 GHz" / "cellular" / "wifi signal ?" (pure); [transport] "wifi" / "cellular" / "ethernet" / "none" */
    fun linkWords(transport: String, rssi: Int?, linkMbps: Int?, freqMhz: Int?): String {
        if (transport != "wifi") return transport
        val parts = buildList {
            // -127 is WifiInfo.INVALID_RSSI (no reading), not a signal (review 11-23)
            add(if (rssi != null && rssi in -126..-1) "wifi $rssi dBm" else "wifi signal ?")
            if (linkMbps != null && linkMbps > 0) add("$linkMbps Mb/s")
            if (freqMhz != null && freqMhz > 0) add(when { freqMhz >= 5925 -> "6 GHz"; freqMhz >= 4900 -> "5 GHz"; else -> "2.4 GHz" })
        }
        return parts.joinToString(", ")
    }

    /** the game's latency from the add-on: (home ms, world ms, at epoch ms); null = none yet */
    @Volatile private var lat: Triple<Int, Int, Long>? = null
    fun latency(homeMs: Int, worldMs: Int, at: Long) { if (homeMs >= 0 || worldMs >= 0) lat = Triple(homeMs, worldMs, at) }
    /** "game latency 45 / 60 ms (12 s old)" / "game latency ?" (pure) */
    fun latencyWords(l: Triple<Int, Int, Long>?, now: Long): String {
        l ?: return "game latency ?"
        fun ms(v: Int) = if (v < 0) "?" else "$v"
        return "game latency ${ms(l.first)} / ${ms(l.second)} ms (${((now - l.third).coerceAtLeast(0L)) / 1000} s old)"
    }

    /** the stall's line (pure): "net stall: nothing received for 6 s (rx 120 B, tx 1.2 KB meanwhile); wifi -67 dBm, 433 Mb/s, 5 GHz;
     *  network same; game latency 45 / 60 ms (12 s old); stall 3 this run, the longest 9 s" */
    fun line(s: Stall, netNow: String?, latWords: String, count: Int, longest: Int): String =
        "net stall${startWords(s.startMs)}: nothing received for ${s.seconds} s (rx ${bytes(s.rxBytes)}, tx ${bytes(s.txBytes)} meanwhile); ${s.wifiAt.ifEmpty { "wifi ?" }}; " +
            "network ${if (s.netAt == null || netNow == null) "?" else if (s.netAt == netNow) "same" else "changed ($netNow)"}; $latWords; " +
            "stall $count this run, the longest $longest s"

    // ---------------------------------------------------------------- on the device: everything on this one thread (review 11-23: the
    // link read is a few binder calls, never on the main thread, where NativeLogin's traffic second runs; and [runEnds] / [runStarts]
    // come from other threads than [second], so the tracker is touched by this thread only)
    @Volatile var count = 0; private set
    @Volatile var longest = 0; private set
    @Volatile private var ctx: Context? = null
    private val tracker = Tracker { snapshotNow() }
    private val worker: android.os.Handler by lazy { android.os.Handler(android.os.HandlerThread("WCNET", android.os.Process.THREAD_PRIORITY_BACKGROUND).also { it.start() }.looper) }
    private fun onWorker(r: () -> Unit) { runCatching { worker.post { runCatching(r) } } }

    /** one second of the game's traffic ([NativeLogin.onTraffic]'s main-thread part): handed to this object's own thread */
    fun second(c: Context?, rx: Long, tx: Long, inWorld: Boolean) {
        if (c != null) ctx = c.applicationContext
        val atS = System.currentTimeMillis() / 1000
        onWorker {
            synchronized(recent) { recent.add(atS, rx, tx, inWorld) }      // issue 722: the last 5 minutes for the report ([Recent])
            tracker.feed(rx, tx, inWorld)?.let { said(it) }
        }
    }
    /** the game screen went: a stall under way is said now, and the lines still waiting are written (issue 722) */
    fun runEnds() = onWorker { tracker.end()?.let { said(it) }; flush() }
    /** a new client run ([NativeLogin.prepare]): the count, the longest and the kept lines are this run's (review 11-23: they
     *  counted the whole app's life, so a long day's 61st stall was never said) */
    fun runStarts() = onWorker { tracker.end(); flush(); synchronized(keeper) { keeper.reset() }; synchronized(recent) { recent.reset() }; count = 0; longest = 0 }

    private val keeper = Keeper()
    private val recent = Recent()

    private fun said(s: Stall) {
        count++; if (s.seconds > longest) longest = s.seconds
        val l = line(s, runCatching { snapshotNow().second }.getOrNull(), latencyWords(lat, System.currentTimeMillis()), count, longest)
        if (!synchronized(keeper) { keeper.offer(l, s.seconds) }) return      // issue 722: waits in the ring ([Keeper])
        write(l)
    }
    private fun write(l: String) {
        Log.i("WCNET", l)                                  // (not WCLOG: the start-up log's 200 lines stay the start-up's)
        runCatching { DiagLog.event("net", l) }
    }
    /** the waiting lines written (the run's end), with how many the ring had dropped before them */
    private fun flush() {
        val (ls, gone) = synchronized(keeper) { val g = keeper.dropped; keeper.drain() to g }
        if (ls.isEmpty()) return
        write("net stall lines kept back this run: the newest ${ls.size}" + if (gone > 0) ", $gone older ones not written" else "")
        for (l in ls) write(l)
    }

    /** the report's App section: "Network stalls this run (3+ s ...): 12, the longest 7 s; in the last 5 min 40 s quiet in the world;
     *  the last minute rx 1.7 KB, tx 1.6 KB", then (issue 722) the stall lines still waiting ([Keeper]), one a line */
    fun summary(): String {
        val head = "Network stalls this run (${MIN_S}+ s with nothing received in the world): $count" +
            (if (count > 0) ", the longest $longest s" else "") + "; " + synchronized(recent) { recent.words(System.currentTimeMillis() / 1000) } +
            tracker.quietNow.let { if (it > 0) "; quiet right now for $it s" else "" }          // (an Int read from the report's thread)
        val (ls, gone) = synchronized(keeper) { keeper.waiting() to keeper.dropped }
        if (ls.isEmpty()) return head
        return head + "\n  the newest ${ls.size} stall lines (not in the log yet" + (if (gone > 0) "; $gone older ones not kept" else "") + "):" +
            ls.joinToString("") { "\n  $it" }
    }

    /** (the link in words, the default network's id + transport); never the network's name or address */
    private fun snapshotNow(): Pair<String, String?> {
        val c = ctx ?: return "wifi ?" to null
        val cm = c.getSystemService(android.net.ConnectivityManager::class.java) ?: return "wifi ?" to null
        val n = cm.activeNetwork ?: return "none" to "none"
        val caps = cm.getNetworkCapabilities(n)
        val transport = when {
            caps == null -> "none"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) -> "wifi"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_CELLULAR) -> "cellular"
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET) -> "ethernet"
            else -> "other"
        }
        var rssi: Int? = null; var link: Int? = null; var freq: Int? = null
        if (transport == "wifi") {
            val info: android.net.wifi.WifiInfo? = if (android.os.Build.VERSION.SDK_INT >= 31) caps?.transportInfo as? android.net.wifi.WifiInfo
                else runCatching { @Suppress("DEPRECATION") c.getSystemService(android.net.wifi.WifiManager::class.java)?.connectionInfo }.getOrNull()
            info?.let { rssi = it.rssi; link = it.linkSpeed; freq = it.frequency }
            if (rssi == null && android.os.Build.VERSION.SDK_INT >= 29) caps?.signalStrength?.takeIf { it != Int.MIN_VALUE }?.let { rssi = it }
        }
        return linkWords(transport, rssi, link, freq) to "$n $transport"
    }
}

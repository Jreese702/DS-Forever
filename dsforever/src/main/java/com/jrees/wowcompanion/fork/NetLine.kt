package com.jrees.wowcompanion.fork

/**
 * THE GAME'S TRAFFIC LINE, LESS OFTEN IN THE WORLD (fix/app-contention; the user, 2026-12-03: "I want a REALLY hard look at stutters in
 * general"). DsForeverScreen's measurement wrote "DSNET rx +N tx +M" to logcat and dsnet.log every second the game had traffic - in the
 * world that is every second of play. The sign-in and character select patterns it was made for keep their line a second; in the world
 * ([due]) one line a [WORLD_EVERY_MS] with the traffic summed over it ([words]). The sign-in's own per-second signal
 * (NativeLogin.onTraffic) is not touched. Pure
 */
object NetLine {
    const val WORLD_EVERY_MS = 60_000L
    /** before the world: a quiet second still says so every this many seconds (as before) */
    const val QUIET_TICKS = 10

    /** a line is due: before the world on [traffic] or the [quietTicks]-th quiet second; in the world [WORLD_EVERY_MS] after the last */
    fun due(inWorld: Boolean, traffic: Boolean, quietTicks: Int, sinceLineMs: Long): Boolean =
        if (inWorld) sinceLineMs >= WORLD_EVERY_MS else traffic || quietTicks >= QUIET_TICKS

    /** "rx +N tx +M" (before the world: the last second's), "rx +N tx +M in 60 s" (the world's sum) */
    fun words(inWorld: Boolean, rx: Long, tx: Long, sinceLineMs: Long): String =
        if (inWorld) "rx +$rx tx +$tx in ${sinceLineMs / 1000} s" else "rx +$rx tx +$tx"
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.concurrent.Executors

/**
 * THE SHOWN DUNGEON FLOOR'S GAME PICTURE (1616): one floor's dungeonmap/<uiMap>/base.webp ([DungeonMapStep] made it from the player's
 * own game files), decoded off the UI thread and held while the Dungeons page shows it; another floor drops it first, [release] lets
 * it go when the page or the room closes (one 1002 x 668 picture, ~2.7 MB).
 */
class DungeonMapArt(@Volatile var root: () -> File? = { ArtHarvest.rootDir }) {
    @Volatile var ui = 0; private set
    @Volatile var bmp: Bitmap? = null; private set
    @Volatile var loading = false; private set
    /** the file was asked for and is not there / did not decode */
    @Volatile var missing = false; private set
    var onReady: (() -> Unit)? = null
    private var gen = 0
    private val main = Handler(Looper.getMainLooper())

    /** [f]'s picture, read once */
    fun want(f: DungeonMaps.Floor) {
        if (f.ui == ui && (loading || bmp != null || missing)) return
        release()
        ui = f.ui; loading = true
        val g = ++gen
        val file = root()?.let { File(it, f.file()) }
        IO.execute {
            val b = runCatching { file?.takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }.getOrNull()
            main.post {
                if (g != gen) { b?.recycle(); return@post }
                bmp = b; loading = false; missing = b == null
                onReady?.invoke()
            }
        }
    }

    fun release() {
        gen++
        val old = bmp
        bmp = null; ui = 0; loading = false; missing = false
        runCatching { old?.recycle() }
    }

    companion object {
        private val IO = Executors.newSingleThreadExecutor { r -> Thread(r, "dungeon-map-art").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    }
}

package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import java.io.File
import java.util.concurrent.Executors

/**
 * THE DUNGEON ATLAS'S FLOOR ART (the user's pick: "our baked interior floor plans, with a simple layout where none exists"): the baked
 * interiors of ONE dungeon map (the IndoorAssets snapshot's places_<map> / models_<map>, as Home's MapView reads them), each placed
 * storey a [Sheet] in world yards, its plan picture decoded small (at most [MAX_PX] a side, [MAX_SHEETS] storeys) off the UI thread.
 * Only the shown dungeon's are held; [release] lets them go when the Dungeons mode closes. Nothing baked (the bake builds dungeons last,
 * or not yet) = no sheets: the page draws its simple layout.
 */
class DungeonPlans(@Volatile var sourceOf: () -> Source?) {
    /** where a bake's files are (the IndoorAssets snapshot on the device: [of]); null = nothing baked */
    interface Source {
        fun places(map: Int): File?
        fun models(map: Int): File?
        fun file(name: String): File?
    }

    /** one storey of one placed building: its picture's corners in world yards ([corner]: 0 top-left, 1 top-right, 2 bottom-left) */
    class Sheet(val fid: String, val storey: Int, val z0: Float, val wx: DoubleArray, val wy: DoubleArray, val bmp: Bitmap?) {
        val wxmin get() = wx.minOrNull() ?: 0.0
        val wxmax get() = wx.maxOrNull() ?: 0.0
        val wymin get() = wy.minOrNull() ?: 0.0
        val wymax get() = wy.maxOrNull() ?: 0.0
    }

    @Volatile var map = 0; private set
    @Volatile var sheets: List<Sheet> = emptyList(); private set
    @Volatile var loading = false; private set
    private var gen = 0
    private val main = Handler(Looper.getMainLooper())
    var onReady: (() -> Unit)? = null
    /** the map whose plans are wanted now (null = none): the bake builds that dungeon first (IndoorSchedulerStep.atlasFocus) */
    var onFocus: ((Int?) -> Unit)? = null

    /** the plans of [m] (a dungeon's map), loaded once; another map drops the old ones first */
    fun want(m: Int) {
        // nothing baked yet: asked again at most every [RETRY_MS] (the bake builds the shown dungeon first: its plan comes in)
        if (m == map && (loading || sheets.isNotEmpty() || (tried && android.os.SystemClock.elapsedRealtime() - triedAt < RETRY_MS))) return
        release()
        map = m; loading = true; tried = false
        onFocus?.invoke(m)
        val g = ++gen
        IO.execute {
            val out = runCatching { sourceOf()?.let { load(it, m) } }.getOrNull() ?: emptyList()
            main.post {
                if (g != gen) { out.forEach { it.bmp?.recycle() }; return@post }
                sheets = out; loading = false; tried = true; triedAt = android.os.SystemClock.elapsedRealtime()
                onReady?.invoke()
            }
        }
    }
    private var tried = false
    private var triedAt = 0L

    fun release() {
        gen++
        val old = sheets
        if (map != 0) onFocus?.invoke(null)
        sheets = emptyList(); map = 0; loading = false; tried = false
        old.forEach { runCatching { it.bmp?.recycle() } }
    }

    companion object {
        const val MAX_PX = 768
        const val RETRY_MS = 30_000L
        const val MAX_SHEETS = 12
        private val IO = Executors.newSingleThreadExecutor { r -> Thread(r, "dungeon-plans").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }

        /** an IndoorAssets snapshot as a [Source] (its checks: a bad name is no file) */
        internal fun of(snap: IndoorAssets.Snapshot): Source = object : Source {
            override fun places(map: Int) = runCatching { snap.places(map) }.getOrNull()
            override fun models(map: Int) = runCatching { snap.models(map) }.getOrNull()
            override fun file(name: String) = runCatching { snap.file(name) }.getOrNull()
        }

        /** the sheets of map [m] in [snap] (pure but for the decode: [decode] = null reads no pictures, the tests' way) */
        fun load(snap: Source, m: Int, decode: ((File) -> Bitmap?)? = ::decodeSmall): List<Sheet> {
            val placesF = snap.places(m) ?: return emptyList()
            val modelsF = snap.models(m) ?: return emptyList()
            if (!placesF.isFile || !modelsF.isFile) return emptyList()
            val models = JSONObject(modelsF.readText())
            val arr = JSONObject(placesF.readText()).optJSONArray(m.toString()) ?: return emptyList()
            val out = ArrayList<Sheet>()
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i) ?: continue
                val key = p.optString("m", "").ifEmpty { p.opt("fid")?.toString() ?: "" }
                if (key.isEmpty()) continue
                val mo = models.optJSONObject(key) ?: continue
                val l2w = p.optJSONArray("l2w") ?: continue
                val ox = l2w.optDouble(0); val oy = l2w.optDouble(1); val cs = l2w.optDouble(2); val sn = l2w.optDouble(3)
                val levels = mo.optJSONArray("levels") ?: continue
                for (j in 0 until levels.length()) {
                    if (out.size >= MAX_SHEETS) break
                    val o = levels.optJSONObject(j) ?: continue
                    val img = o.optString("img", "")
                    if (img.isEmpty()) continue
                    val lxmin = o.optDouble("lxmin"); val lxmax = o.optDouble("lxmax")
                    val lymin = o.optDouble("lymin"); val lymax = o.optDouble("lymax")
                    // the picture's (0,0) = local (lxmin, lymax), (w,0) = (lxmax, lymax), (0,h) = (lxmin, lymin): MapView.drawPlan's frame
                    val lx = doubleArrayOf(lxmin, lxmax, lxmin); val ly = doubleArrayOf(lymax, lymax, lymin)
                    val wx = DoubleArray(3) { ox - lx[it] * cs + ly[it] * sn }
                    val wy = DoubleArray(3) { oy - lx[it] * sn - ly[it] * cs }
                    val bmp = decode?.let { d -> snap.file(img)?.let { f -> runCatching { d(f) }.getOrNull() } }
                    out += Sheet(key, j, o.optDouble("z0").toFloat(), wx, wy, bmp)
                }
            }
            return out
        }

        /** [f] decoded at most [MAX_PX] a side (a power-of-two sample: a dungeon's storeys at full size would be tens of MB) */
        fun decodeSmall(f: File): Bitmap? {
            if (!f.isFile) return null
            val b = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.path, b)
            if (b.outWidth <= 0 || b.outHeight <= 0) return null
            var s = 1
            while (b.outWidth / s > MAX_PX || b.outHeight / s > MAX_PX) s *= 2
            return BitmapFactory.decodeFile(f.path, BitmapFactory.Options().apply { inSampleSize = s })
        }
    }
}

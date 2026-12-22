package com.jrees.wowcompanion

import android.content.Context
import android.graphics.*
import android.text.TextUtils
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import org.json.JSONObject
import kotlin.math.*

/**
 * The bottom-screen zone map.
 *
 * This replaced a player-centred radar, for two reasons the user gave after using it:
 *  - unlabelled blips on a circle are unreadable ("I can't tell what anything on it is"), and
 *  - a zone map is more useful than a minimap on a screen you glance at rather than track.
 *
 * So: the zone's own 0..1 coordinate space is projected into a rectangle, every marker carries
 * its NAME, and the player is an arrow at their true position with true facing.
 *
 * THE TERRAIN ART IS REAL. An earlier version of this comment said the art "lives in CASC and
 * is not reachable from an addon". That was wrong: the addon cannot read the BLPs, but it can
 * ask the client for their fileDataIDs (C_Map.GetMapArtLayerTextures), and those ids go
 * straight into CascLib on the PC. tools/icons/mapart.py stitches each zone's 4x3 grid of
 * 256x256 tiles into one 1002x668 image, shipped in assets/maps/<uiMapID>.webp.
 *
 * The art covers exactly the map's 0..1 space, so it is drawn through the SAME sx()/sy()
 * projection as every marker -- pan and zoom therefore move art and markers together by
 * construction, rather than by two transforms that have to be kept in step.
 */
class MapView(context: Context) : View(context) {

    // 1529 PERFORMANCE MODE (FramePace): this view's animation frames, paced to ~30 Hz while the player moves or fights on Home. The
    // field is nullable on purpose: View's constructor runs before it is set
    private val pace: FramePace.Gate? = FramePace.gate(this) { vsyncFrame() }
    private fun vsyncFrame() = super.postInvalidateOnAnimation()
    override fun postInvalidateOnAnimation() { pace?.frame() ?: super.postInvalidateOnAnimation() }

    private var map: JSONObject? = null
    private var staleMs: Long = 0

    // ---- THE TERRAIN: the game's minimap tiles (MinimapTiles), harvested on the device. The bundled zone pictures
    // (assets/maps, stitched from the same tiles) left the APK with the art harvest (the user 2026-10-09: no game art in the
    // APK); in their place a SMALL copy of each tile is drawn at any width, the full tile over it while the view is close.
    private val pArt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /**
     * the game's indoor minimap tiles (review of 2026-11-23, compare_ring_openmap.png: a dark hairline at every tile edge): drawn turned
     * through a matrix, an anti-aliased edge is half covered on both sides and the scrim shows through where two tiles meet; without
     * anti-aliasing each pixel belongs to exactly one tile (the tiles' outer edges are their own transparent slack)
     */
    private val pTile = Paint(Paint.FILTER_BITMAP_FLAG)
    private val tileDst = RectF()
    // Full-size tiles only while the view is at most this many yards across (then at most ~4 x 3 are on screen)
    private val TILE_MAX_YD = 1600f
    // the small copies: a quarter (128 px) while at most this many tiles are on screen, else an eighth (64 px); more than
    // SMALL_TILES_MAX on screen (a continent): none, the grid
    private val QUARTER_TILES_MAX = 80
    private val SMALL_TILES_MAX = 320
    // Terrain style zoomed out: at most this many TerrainOverview pictures a continent per frame (the level keeps it near the screen's)
    private val TERRAIN_TILES_MAX = 400
    // the water (the user, 2026-11-17: "I dont love it being one shade of teal. Can we give the water depth?"): the OCEAN's water in every
    // terrain picture is repainted by its distance to land when it is decoded (WaterDepth; lakes, rivers, city canals keep the game's art -
    // "The water in stormwind looks AWFUL"); under the pictures the continent's depth field's own picture (the continent at 8 px an ADT,
    // its ocean by depth) over WaterDepth.DEEP. No filter at draw time
    private val seaDst = RectF()

    // ZOOM. In WoW the minimap is just the world map zoomed in with the same markers on it,
    // so this is one map with a zoom level rather than two different views. zoom 1 = whole
    // zone; higher = closer, centred on the player the way the minimap is.
    // Default zoom. Not 1: at whole-zone the art is a pretty picture you cannot navigate by --
    // Elwynn is ~2800 yards across, so the 40 yards that matter are a thumbnail. 3x opens on
    // roughly the area the minimap covered, centred on the player, and double-tap still drops
    // straight back to the whole zone.
    private var zoom = 3.0f
    // The old cap of 12x was set by the terrain art (0.96 px/yd), and it silently capped the
    // indoor frame: a 58 yd inn inside a 2800 yd zone needs ~34x. Indoors the thing being
    // drawn is the floorplan, baked at 7 px/yd, so it holds up far past where terrain stops.
    private val ZOOM_MAX = 40.0f
    private var followPlayer = true

    // ---- AUTO-RECENTRE. Replaces the "recentre" button entirely.
    // Dragging the map is a glance somewhere else, not a new home: the moment you WALK, the
    // view should come back to you on its own. So a drag drops following and remembers where
    // you were standing; the next position update that is more than a jitter away from that
    // anchor starts a timed glide back, and following resumes when it lands. Nothing to press,
    // and a stationary look-around is never yanked away from you.
    private var panAnchorX = 0f            // where the player stood when the drag ended
    private var panAnchorY = 0f
    private var lastDragAt = 0L
    private var recentreFrom: FloatArray? = null   // view centre at the moment the glide began
    private var recentreStart = 0L
    private var panX = 0.5f     // centre of view in map space when not following
    private var panY = 0.5f

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                autoZoom = false        // you have taken the wheel; double-tap gives it back
                zoomEase = Float.NaN
                focusRestoreZoom = Float.NaN
                zoom = (zoom * d.scaleFactor).coerceIn(zoomFloor, ZOOM_MAX)
                autoZoomCur = zoom
                postInvalidate(); return true
            }
        })

    private val tapDetector = GestureDetector(context,
        object : GestureDetector.SimpleOnGestureListener() {
            override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
                if (compact) return false
                var best = -1; var bestD = BUBBLE_HIT * BUBBLE_HIT
                if (onFocusQuest != null) for (i in 0 until bubbleN) {
                    val dx = bubbleXY[2 * i] - e.x; val dy = bubbleXY[2 * i + 1] - e.y
                    val d = dx * dx + dy * dy
                    if (d <= bestD) { bestD = d; best = i }
                }
                // a travel point (b-travel-layer): its name and where it goes
                if (best < 0) {
                    val hit = travelHits.minByOrNull { (_, xy) -> hypot(xy[0] - e.x, xy[1] - e.y) }
                        ?.takeIf { (_, xy) -> hypot(xy[0] - e.x, xy[1] - e.y) <= BUBBLE_HIT }
                    if (hit != null) { note(hit.first.text); return true }
                    return false
                }
                touchQuest(bubbleQ[best], null)
                return true
            }
            // the custom pin (CustomPin; a tap already focuses a bubble and a drag pans): a long press on an empty spot sets it, on
            // the pin clears it
            override fun onLongPress(e: MotionEvent) { pinLong(e.x, e.y) }
            override fun onDoubleTap(e: MotionEvent): Boolean {
                // double tap: hand control back to the auto-framer, or if it already has it,
                // toggle out to the whole zone for a look around.
                followPlayer = true
                recentreFrom = null
                focusRestoreZoom = Float.NaN
                if (!autoZoom) { autoZoom = true } else { autoZoom = false; zoom = 1.0f; autoZoomCur = 1.0f }
                postInvalidate(); return true
            }
            override fun onScroll(e1: MotionEvent?, e2: MotionEvent, dx: Float, dy: Float): Boolean {
                if (fieldTouchHeld) { fieldTouchHeld = false; onFieldTouch?.invoke() }
                // The field is 3:2, not square, so a pixel of drag is a DIFFERENT amount of map
                // in x than in y. Dividing both by one number made the map slide diagonally
                // when you dragged straight.
                if (lastFieldW > 0 && lastFieldH > 0) {
                    // Starting a drag from a following view has to seed the pan from where the
                    // view actually IS, or the first drag jumps: panX/panY were last written
                    // before the follow took over and are stale.
                    val m = map
                    if (followPlayer && m != null) {
                        val px = m.optDouble("x", Double.NaN)
                        val py = m.optDouble("y", Double.NaN)
                        if (!px.isNaN()) panX = px.toFloat()
                        if (!py.isNaN()) panY = py.toFloat()
                    }
                    followPlayer = false
                    recentreFrom = null                  // a new drag cancels a glide in flight
                    lastDragAt = System.currentTimeMillis()
                    map?.let {
                        panAnchorX = it.optDouble("x", 0.0).toFloat()
                        panAnchorY = it.optDouble("y", 0.0).toFloat()
                    }
                    // a pixel of drag is 2*half/field of map in each axis (the field fills the room,
                    // so the two halves differ)
                    val hx = if (lastHalfX > 0f) lastHalfX else 0.5f / zoom
                    val hy = if (lastHalfY > 0f) lastHalfY else 0.5f / zoom
                    panX = (panX + dx * 2f * hx / lastFieldW).coerceIn(rootBounds.left, rootBounds.right)
                    panY = (panY + dy * 2f * hy / lastFieldH).coerceIn(rootBounds.top, rootBounds.bottom)
                    postInvalidate()
                }
                return true
            }
        })

    // ---- SMOOTH ARROW ----------------------------------------------------------------------
    // The addon samples position at ~30 Hz and ships each batch inside a slow flush (payload
    // bytes displace padding bytes, so samples are free while flushes cost game frames). This
    // draws that timeline at the screen's own rate, PREDICTING slightly ahead of the newest
    // sample to hide the pipeline's latency.
    //
    // HISTORY, all measured on a replay of a real session (the simulator and the numbers are in
    // AGENT_LOG, 2026-09-27):
    //  * v1 played 190 ms BEHIND the newest sample: smooth, and visibly late.
    //  * v2 predicted ahead at full strength: prompt, and the user saw it "rubber band so hard".
    //    Two causes. (a) 95% of position lines reach us TWO PER READ, because the addon writes
    //    every ~107 ms but a flush only happens every ~216 ms. v2 timed samples by ARRIVAL, so
    //    both lines looked simultaneous: most of the newer one was dropped and the older one was
    //    treated as current, and the speed estimate was badly off. (b) full-strength prediction
    //    overshot every stop by ~1.7 yd (35 px indoors) and snapped back at up to 15 yd/s.
    //  * v3 (this): samples are timed by the GAME's own log timestamp, and the prediction runs
    //    at HALF strength (the user's call). Two rules take the snap out of it: while moving, the
    //    arrow never steps backwards along its direction of travel, and any pull-back is capped
    //    at 6 yd/s. Against v2 in the replay, backward travel while walking went 10.6 -> 3.1
    //    yd/min, stop overshoot (p90) 1.74 -> 0.85 yd, settle 719 -> 352 ms, and lag 158 -> 130 ms.
    //
    // Everything is in YARDS, converted with the zone rect, because the hold and the caps need
    // x and y on the same scale. The zone's 0..1 units are 1.5x wider than tall.
    private class Sample(val g: Long, val x: Double, val y: Double, val f: Float)  // g = game ms

    private val trail = ArrayList<Sample>()
    private var lastAnimAt = 0L
    private var trailMap = Int.MIN_VALUE      // mapID the samples belong to
    private var ydW = 1000.0                  // yards per zone unit the samples were converted with
    private var ydH = 1000.0

    // The game clock is mapped onto ours by an OFFSET: the 2nd-smallest of the recent values of
    // (arrival - game stamp), meaning the last 32 lines and none older than 5 s. The smallest
    // arrival delay is the least-delayed read. 2nd-smallest ignores one freak. The window forgets
    // a clock step instead of holding a stale minimum forever: a running minimum measured
    // 26 yd/min of rubber band after a step. The 5 s expiry covers a step that happens while no
    // lines flow (standing, AFK, loading), which a count-only window would carry into the next run.
    private val offVal = LongArray(32)
    private val offAt = LongArray(32)
    private var offN = 0
    private var offHead = 0
    private var clkOff = Long.MIN_VALUE       // MIN_VALUE = unknown
    private var lastLineGame = Long.MIN_VALUE // previous line's stamp
    private var backLines = 0                 // consecutive lines stamped before their predecessor

    private val STRENGTH = 0.5        // the user's "about half the prediction"; 0.55 already overshoots 0.94 yd
    private val PIPE_MS = 100.0       // lead at arrival (before STRENGTH)
    private val MAX_LEAD = 300.0      // lead cap (before STRENGTH)
    private val FADE_FROM = 230.0     // batches land ~216 ms apart while moving...
    private val FADE_TO = 430.0       // ...so by here the silence is a stop, not a late batch
    private val POS_TAU = 60.0        // ms; ease toward the prediction
    private val VEL_WIN = 90L         // ms; velocity window (positions are quantised to ~0.35 yd)
    private val OFF_KEEP_MS = 5_000L  // clock-offset samples older than this are ignored
    private val MOVE_V = 0.0015       // yd/ms (1.5 yd/s); slower counts as stopped
    private val HOLD_AGE = 430.0      // the no-backward-step hold applies while data is this fresh
    private val RET_V = 0.006         // yd/ms (6 yd/s); pull-back speed cap
    private val RET_MS = 300.0        // ...raised so any pull-back finishes in ~this (fast mounts)
    private val STOP_TAU = 40.0       // ms; ease onto the stop point
    private val STALE_MS = 1500.0     // beyond this, the payload position is drawn instead
    private val TRAIL_KEEP = 3_000L
    private val JUMP_YD = 10.0        // a step this long that is also...
    private val JUMP_V = 0.1          // ...faster than 100 yd/s, or...
    private val JUMP_GAP = 1000L      // ...across a gap this long, is a teleport: cut the trail
    private val SNAP_YD = 6.0         // drawn arrow further than max(this, SNAP_MS x speed) from
    private val SNAP_MS = 500.0       //   the prediction: jump to it instead of easing or holding
    private val GAP_MS = 250L         // no frame for this long (map hidden, UI stall): snap

    // FRAME PROBE, off unless switched on from adb: `setprop log.tag.WCLAG DEBUG` (and
    // `setprop log.tag.WCLAG INFO` to stop). One line per drawn frame -- the arrow position the
    // screen actually showed and when -- which tools/.../real_measure.py scores against the
    // positions the game logged. It is how the latency work was measured on real play rather
    // than argued about. The property is read once a second, not per frame.
    private val PROBE_TAG = "WCLAG"
    private var probeCheckedAt = 0L
    private var probeCached = false
    private fun probeOn(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - probeCheckedAt > 1000L) {
            probeCheckedAt = now
            probeCached = android.util.Log.isLoggable(PROBE_TAG, android.util.Log.DEBUG)
        }
        return probeCached
    }

    /**
     * Absorb one "dtms,x,y,facing;..." batch, oldest sample first.
     * @param gameMsIn the log line's own timestamp (LogTail "_gt"), -1 if it had none. The
     *   newest sample was taken then; each older one is its newer neighbour's time minus the
     *   NEWER sample's dt.
     */
    private fun addTrail(spec: String?, gameMsIn: Long, mapId: Int) {
        if (spec.isNullOrEmpty()) return
        val now = android.os.SystemClock.elapsedRealtime()
        val r = rect
        val w = if (r != null && r.valid) r.width else 1000.0
        val h = if (r != null && r.valid) r.height else 1000.0
        if (mapId != trailMap || w != ydW || h != ydH) {
            // another map: its coordinates mean nothing next to the old ones
            trail.clear(); dispX = Double.NaN
            trailMap = mapId; ydW = w; ydH = h
        }
        val parts = spec.split(';')
        val dts = LongArray(parts.size)
        val xs = DoubleArray(parts.size)
        val ys = DoubleArray(parts.size)
        val fs = FloatArray(parts.size)
        var n = 0
        for (p in parts) {
            val f = p.split(',')
            if (f.size < 4) continue
            dts[n] = f[0].toLongOrNull() ?: continue
            xs[n] = (f[1].toDoubleOrNull() ?: continue) / 10000.0 * w
            ys[n] = (f[2].toDoubleOrNull() ?: continue) / 10000.0 * h
            fs[n] = (f[3].toFloatOrNull() ?: continue) / 1000f
            n++
        }
        if (n == 0) return

        val real = gameMsIn >= 0
        // No stamp (an older LogTail, or a prefix that did not parse): place the batch at its
        // arrival on the game scale, and keep it out of the offset estimate.
        if (!real && clkOff == Long.MIN_VALUE) clkOff = 0L
        val gameMs = if (real) gameMsIn else now - clkOff
        val g = LongArray(n)
        g[n - 1] = gameMs
        for (i in n - 2 downTo 0) g[i] = g[i + 1] - dts[i + 1]

        if (lastLineGame != Long.MIN_VALUE && gameMs < lastLineGame - 5) {
            // A line stamped EARLIER than the one before it. On its own it is a stray (a re-read
            // line): drop it, because resetting on it snapped the arrow 16 yd back in testing.
            // Two in a row means the game's clock stepped back (an NTP step, or the year or
            // leap-day wrap of the day-of-year stamp): start the timeline over.
            if (++backLines < 2) return
            trail.clear(); offN = 0; offHead = 0; clkOff = Long.MIN_VALUE; dispX = Double.NaN
        }
        backLines = 0
        lastLineGame = gameMs
        if (real) {
            offVal[offHead] = now - gameMs; offAt[offHead] = now
            offHead = (offHead + 1) % offVal.size
            if (offN < offVal.size) offN++
            var m1 = Long.MAX_VALUE
            var m2 = Long.MAX_VALUE
            var cnt = 0
            for (i in 0 until offN) {
                if (now - offAt[i] > OFF_KEEP_MS) continue
                val v = offVal[i]; cnt++
                if (v < m1) { m2 = m1; m1 = v } else if (v < m2) m2 = v
            }
            clkOff = if (cnt >= 2) m2 else m1       // the line just added is always counted
        }

        var newest = trail.lastOrNull()?.g ?: Long.MIN_VALUE
        for (i in 0 until n) {
            if (g[i] > newest) { trail.add(Sample(g[i], xs[i], ys[i], fs[i])); newest = g[i] }
        }
        val lastG = trail.last().g
        while (trail.size > 2 && trail[0].g < lastG - TRAIL_KEEP) trail.removeAt(0)

        // TELEPORTS (hearth, portal, blink, zone line): cut the trail at the jump, or the
        // velocity spans it and the arrow flies -- and the pull-back cap would then crawl it
        // back at 6 yd/s across hundreds of yards.
        var cut = -1
        for (i in 1 until trail.size) {
            val a = trail[i - 1]; val b = trail[i]
            val d = hypot(b.x - a.x, b.y - a.y)
            val gap = b.g - a.g
            if (d > JUMP_YD && (d / max(gap.toDouble(), 1.0) > JUMP_V || gap > JUMP_GAP)) cut = i
        }
        if (cut > 0) {
            repeat(cut) { trail.removeAt(0) }
            if (trail.size == 1) {             // keep a standing pair so there is a velocity
                val s = trail[0]
                trail.add(0, Sample(s.g - VEL_WIN, s.x, s.y, s.f))
            }
            dispX = Double.NaN
        }
    }

    private var dispX = Double.NaN
    private var dispY = 0.0
    private var dispF = 0f

    /** @return [x, y, facing] (zone units) for this frame, or null when there is no timeline. */
    private fun smoothPos(): FloatArray? {
        if (trail.size < 2 || clkOff == Long.MIN_VALUE) return null
        val now = android.os.SystemClock.elapsedRealtime()
        if (lastAnimAt != 0L && now - lastAnimAt > GAP_MS) dispX = Double.NaN
        val dt = if (lastAnimAt == 0L) 16.0 else (now - lastAnimAt).coerceIn(0L, 200L).toDouble()
        lastAnimAt = now
        val nw = trail.last()
        // Long arithmetic FIRST: game stamps are ~2e10 ms, and a Float cannot hold them to the
        // nearest second.
        val age = (now - clkOff - nw.g).toDouble()
        if (age > STALE_MS) { dispX = Double.NaN; return null }   // stream stopped: use the payload

        var j = trail.size - 2
        while (j > 0 && nw.g - trail[j].g < VEL_WIN) j--
        val ref = trail[j]
        val span = (nw.g - ref.g).coerceAtLeast(1L).toDouble()
        val vx = (nw.x - ref.x) / span
        val vy = (nw.y - ref.y) / span
        val TAU = (Math.PI * 2).toFloat()
        var df = nw.f - ref.f
        if (df > TAU / 2) df -= TAU
        if (df < -TAU / 2) df += TAU
        val vf = df / span

        val fade = 1.0 - ((age - FADE_FROM) / (FADE_TO - FADE_FROM)).coerceIn(0.0, 1.0)
        val lead = STRENGTH * (age + PIPE_MS).coerceIn(0.0, MAX_LEAD) * fade
        val tx = nw.x + vx * lead
        val ty = nw.y + vy * lead
        // cap predicted rotation: a camera flick is the least predictable input there is
        val tf = nw.f + (vf * lead).toFloat().coerceIn(-0.5f, 0.5f)

        val sp = hypot(vx, vy)
        if (!dispX.isNaN() && hypot(tx - dispX, ty - dispY) > max(SNAP_YD, SNAP_MS * sp)) {
            dispX = Double.NaN                 // far off (teleport the cut missed): jump, not crawl
        }
        if (dispX.isNaN()) {
            dispX = tx; dispY = ty; dispF = tf
        } else {
            val cap = max(RET_V, hypot(tx - dispX, ty - dispY) / RET_MS)
            var sx: Double
            var sy: Double
            if (sp <= MOVE_V) {
                // STOPPED (the addon's all-standing stop line has arrived): ease onto the stop
                // point, never faster than the cap -- a glide back, not a snap
                val k = 1.0 - exp(-dt / STOP_TAU)
                sx = (tx - dispX) * k; sy = (ty - dispY) * k
                val m = hypot(sx, sy)
                if (m > cap * dt) { sx *= cap * dt / m; sy *= cap * dt / m }
            } else {
                // MOVING: the usual ease, minus any backward part along the direction of travel
                // while the data is fresh (sideways corrections after a turn pass through)
                val k = 1.0 - exp(-dt / POS_TAU)
                sx = (tx - dispX) * k; sy = (ty - dispY) * k
                val ux = vx / sp; val uy = vy / sp
                val a = sx * ux + sy * uy
                val floor = if (age < HOLD_AGE) 0.0 else -cap * dt
                if (a < floor) { sx += (floor - a) * ux; sy += (floor - a) * uy }
            }
            dispX += sx; dispY += sy
            var ef = tf - dispF
            if (ef > TAU / 2) ef -= TAU
            if (ef < -TAU / 2) ef += TAU
            dispF += ef * (1.0 - exp(-dt / POS_TAU)).toFloat()
        }
        return floatArrayOf((dispX / ydW).toFloat(), (dispY / ydH).toFloat(), dispF)
    }

    /** 1529 (FramePace): the player is moving (the trail is live) */
    fun movingNow(): Boolean = trailLive()
    private fun trailLive() = trail.size >= 2 && clkOff != Long.MIN_VALUE &&
        android.os.SystemClock.elapsedRealtime() - clkOff - trail.last().g < STALE_MS.toLong()

    // ---- INTERIORS ------------------------------------------------------------------------
    // WoW ships no map image for any interior -- not for a tavern and not for a dungeon; the
    // minimap renders the model live. tools/icons/interiors.py renders the WMO geometry into
    // a per-storey floorplan: a real architectural section cut at chest height, so what you
    // get is walls with doorway gaps, the furniture and the staircases, rather than every
    // beam and rafter in the building projected on top of each other.
    //
    // THE PLAN IS BAKED IN THE MODEL'S OWN LOCAL SPACE, not in world coordinates, and the
    // placement travels in the JSON as l2w = [ox, oy, cos, sin]. Two reasons, both learned
    // the hard way: the world transform was wrong once already (a rotation error that
    // depended on the building's own angle, so it was 14 deg out on this inn and 180 deg out
    // on a building at rot 0), and with world-space pixels every attempt at fixing it meant
    // re-rendering every floor of every building. Now it is four numbers in a JSON file.
    // The cost is that the bitmap arrives rotated, so it goes through a Matrix rather than a
    // RectF -- the whole chain is affine, so three corners define it exactly.
    // zlo/zhi are the heights the storey is actually WALKED at, which is not the same as
    // z0. The inn's ground storey has its hall slab at -0.19 and its rooms at 0.45 -- one
    // storey with a step in it -- so classifying a reconstructed height against z0 put
    // anyone standing in the hall in the cellar, by 0.02 yd.
    private class Level(val z0: Float, val z1: Float, val zlo: Float, val zhi: Float,
                        val img: String, val outline: String?,
                        val lxmin: Double, val lxmax: Double,
                        val lymin: Double, val lymax: Double,
                        val w: Int = 0, val h: Int = 0,        // the full-size plan image's pixels
                        val zones: List<Zone> = emptyList())

    // TRANSITION ZONES (the user, 2026-09-29 15:00: "drawing transition zones with highlighted colors
    // instead of trying to draw stairs, like red for the exit and different colors for up or down";
    // colours confirmed 2026-10-11: exit red, down blue, up green). Baked per storey from
    // the building's game-file walk and doorway portals. Rings are in plan-image pixels, holes even-odd.
    private class Zone(val kind: Int, val ring: FloatArray, val holes: List<FloatArray>)

    private class Place(val fid: String,
                        val ox: Double, val oy: Double, val cs: Double, val sn: Double,
                        val wxmin: Double, val wxmax: Double,
                        val wymin: Double, val wymax: Double,
                        val levels: List<Level>, val gridMeta: JSONObject?,
                        val stairs: List<FloatArray> = emptyList()) {
        fun contains(wx: Double, wy: Double) = wx in wxmin..wxmax && wy in wymin..wymax
        fun worldX(lx: Double, ly: Double) = ox - lx * cs + ly * sn
        fun worldY(lx: Double, ly: Double) = oy - lx * sn - ly * cs
        fun localX(wx: Double, wy: Double) = -(cs * (wx - ox) + sn * (wy - oy))
        fun localY(wx: Double, wy: Double) = sn * (wx - ox) - cs * (wy - oy)
    }

    private val pScrim = Paint()
    private var places: List<Place>? = null
    private val planCache = LinkedHashMap<String, Bitmap>()
    private val planMatrix = Matrix()
    private val planSrc = FloatArray(6)
    private val planDst = FloatArray(6)

    // PLACES ARE PER CONTINENT AND THAT IS NOT AN OPTIMISATION. Every map has its own 64x64
    // ADT grid, so WORLD COORDINATES COLLIDE BETWEEN MAPS -- looking a building up by world
    // position without filtering by continent matches one in Kalimdor while you stand in
    // Azeroth. Models, by contrast, are global: human_farm is placed 17 times in Elwynn alone
    // and bakes once.
    //
    // The parse happens OFF THE DRAW THREAD. Baked whole, this is ~1 MB of JSON for 400-odd
    // models and 1,400 placements, and parsing that inside onDraw is a visible stall on the
    // first step through any doorway.
    @Volatile private var placesFor = -2
    private var placesLoading = -2
    private var placesRevision: IndoorAssets.Revision? = null
    private var placesSnapshot = IndoorAssets.snapshot(null)
    private var placesProbeAt = 0L
    private var placesToken = 0

    private fun ensurePlaces(cont: Int) {
        if (cont < 0) return
        val now = android.os.SystemClock.elapsedRealtime()
        if (now >= placesProbeAt) {
            placesProbeAt = now + 1_000
            val snapshot = currentIndoorSnapshot()
            val revision = snapshot.revision()
            if (revision != placesRevision) {
                placesSnapshot = snapshot
                placesRevision = revision
                placesFor = -2
                placesLoading = -2
                places = null
                placesToken++
                planCache.clear()
                planBytes = 0L
                planWanted.clear()
                planGen++
                gridCache.clear()
                trackFor = ""
                zEst = Float.NaN
                zAt = 0L
                zEvidenceAt = 0L
                unpin("new indoor maps")
            }
        }
        if (placesFor == cont || placesLoading == cont) return
        placesLoading = cont
        val token = ++placesToken
        val revision = placesRevision
        val snapshot = placesSnapshot
        Thread {
            val out = parsePlaces(cont, snapshot)
            post {
                if (token != placesToken) return@post
                placesLoading = -2
                if (revision != currentIndoorSnapshot().revision()) {
                    placesProbeAt = 0L
                    invalidate()
                    return@post
                }
                places = out
                placesFor = cont
                invalidate()
            }
        }.apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
    }

    /**
     * An interiors file. The bundled interiors left the APK with the art harvest (the user 2026-10-09: no game art in the APK; phase 2
     * builds them on the device into the private art folder). Never read the old pushed server-derived plans. Until a private plan
     * exists, the building shows the outdoor map beneath the player.
     */
    private fun currentIndoorSnapshot(): IndoorAssets.Snapshot {
        val build = runCatching { GameFiles.activeBuild(GameFiles.gameRoot(context))?.second }.getOrNull()
            ?: return IndoorAssets.snapshot(null)
        return IndoorAssets.snapshot(ArtHarvest.rootDir, build)
    }

    private fun interiorFile(name: String): java.io.File = placesSnapshot.file(name)

    private fun parsePlaces(cont: Int, snapshot: IndoorAssets.Snapshot): List<Place> {
        val out = ArrayList<Place>()
        try {
            val models = JSONObject(snapshot.models(cont).readText())
            val all = JSONObject(snapshot.places(cont).readText())
            val arr = all.optJSONArray(cont.toString()) ?: return out
            for (i in 0 until arr.length()) {
                val p = arr.getJSONObject(i)
                // The model key is NOT always the fileDataID. A city ships as one WMO holding
                // every interior in it, split here into per-building models keyed "<fid>_<n>"
                // that all share the one placement.
                val key = p.optString("m", null) ?: p.get("fid").toString()
                val m = models.optJSONObject(key) ?: continue
                val l2w = p.getJSONArray("l2w")
                val lv = ArrayList<Level>()
                val la = m.optJSONArray("levels") ?: continue
                for (j in 0 until la.length()) {
                    val o = la.getJSONObject(j)
                    lv.add(Level(o.optDouble("z0").toFloat(), o.optDouble("z1").toFloat(),
                        o.optDouble("zlo", o.optDouble("z0")).toFloat(),
                        o.optDouble("zhi", o.optDouble("z0")).toFloat(),
                        o.getString("img"), if (o.isNull("outline")) null else o.optString("outline", null),
                        o.getDouble("lxmin"), o.getDouble("lxmax"),
                        o.getDouble("lymin"), o.getDouble("lymax"),
                        o.optInt("w", 0), o.optInt("h", 0), parseZones(o.optJSONArray("zones"))))
                }
                if (lv.isEmpty()) continue
                out.add(Place(key, l2w.getDouble(0), l2w.getDouble(1),
                    l2w.getDouble(2), l2w.getDouble(3),
                    p.getDouble("wxmin"), p.getDouble("wxmax"),
                    p.getDouble("wymin"), p.getDouble("wymax"),
                    lv, m.optJSONObject("grid"), InteriorStairs.pairs(m)))
            }
        } catch (t: Throwable) { /* no interiors bundled for this continent */ }
        return out
    }

    private fun ring(a: org.json.JSONArray?): FloatArray? {
        if (a == null || a.length() < 3) return null
        val out = FloatArray(a.length() * 2)
        for (i in 0 until a.length()) {
            val pt = a.optJSONArray(i) ?: return null
            out[2 * i] = pt.optDouble(0).toFloat(); out[2 * i + 1] = pt.optDouble(1).toFloat()
        }
        return out
    }

    private fun parseZones(a: org.json.JSONArray?): List<Zone> {
        if (a == null) return emptyList()
        val out = ArrayList<Zone>(a.length())
        for (i in 0 until a.length()) {
            val z = a.optJSONObject(i) ?: continue
            val kind = when (z.optString("kind")) { "exit" -> 0; "up" -> 1; "down" -> 2; else -> -1 }
            val r = ring(z.optJSONArray("poly")) ?: continue
            if (kind < 0) continue
            val holes = ArrayList<FloatArray>()
            z.optJSONArray("holes")?.let { hs -> for (j in 0 until hs.length()) ring(hs.optJSONArray(j))?.let { holes.add(it) } }
            out.add(Zone(kind, r, holes))
        }
        return out
    }

    // HEIGHT FIELDS ARE INFLATED ON DEMAND, ONE BUILDING AT A TIME. Inflating them at load
    // was a 231 MB allocation and an immediate OutOfMemoryError: Azeroth alone has 763
    // placements and the fields total 244 MB uncompressed (the biggest single one is 13 MB).
    // The player is inside exactly one building, so keep a couple and drop the rest.
    private val gridCache = LinkedHashMap<String, IndoorGrid>()

    private val gridLoading = HashSet<String>()
    /** the building's height field: read off the UI thread (up to 32 MB: test56's ANRs), null until it has arrived */
    private fun gridFor(p: Place): IndoorGrid? {
        gridCache[p.fid]?.let { return it }
        if (!gridLoading.add(p.fid)) return null
        val meta = p.gridMeta
        planDecoder.execute {
            val g = runCatching { readGrid(meta) }.getOrNull()
            mainHandler.post {
                gridLoading.remove(p.fid)
                if (g != null) { gridCache[p.fid] = g; while (gridCache.size > 3) gridCache.remove(gridCache.keys.first()); gridArrivals++; invalidate() }
            }
        }
        return null
    }

    private fun readGrid(o: JSONObject?): IndoorGrid? {
        if (o == null) return null
        return try {
            // The height field lives in its own file, not inline in the index: with 80-odd
            // buildings the base64 would be megabytes of string the app parses at startup to
            // use one of them.
            val file = interiorFile(o.getString("file"))
            if (file.length() > 32L*1024*1024) return null
            val raw = file.readBytes()
            IndoorGrid.decode(raw, o.getDouble("cell"), o.getInt("nx"), o.getInt("ny"),
                o.getDouble("lx0"), o.getDouble("ly0"),
                o.getDouble("zmin").toFloat(), o.getDouble("zscale").toFloat(), o.optInt("slots", 4))
        } catch (t: Throwable) { null }
    }

    // ---- WHICH STOREY ---------------------------------------------------------------------
    // The client will not say. UnitPosition returns 4 values and the third is 0 while the
    // player stands 56 yd above sea level, and a sweep of every Get*/Is*/Has* name in this
    // build's binary found no other height: every promising distance call turns out to be a
    // distance to a 2D MAP POINT, which has no Z by construction. Measured, not assumed --
    // C_QuestLog.GetDistanceSqToQuest returns floor(the exact planar distance) on 228 of 230
    // logged samples.
    //
    // So RECONSTRUCT the height rather than ask for it. The baked height field says, for the
    // cell you are standing in, which heights have walkable floor. You can only be on one of
    // them. Carry one float and snap it each tick to the nearest layer that is reachable from
    // where it was; walking up the stairs the layer under you rises continuously, so zEst
    // rides it and the storey changes on its own, halfway up, as a dissolve.
    //
    // A FOOTPRINT TEST CANNOT DO THIS, which is why the first version had a manual button:
    // the inn's ground and upper storeys overlap on 81-85% of their walkable area, because an
    // inn's upper storey sits on top of its ground storey. Only the height separates them.
    //
    // BEING UNSURE IS A REAL STATE. Log in upstairs and the cell under you holds two layers
    // and no history says which. The honest answer is then to show every storey as a ghost
    // and none of them solid, and to resolve on the first cell that has only one layer --
    // measured a median 2.5 yd away up there, so it costs a couple of steps. Guessing instead
    // is the one behaviour that is worse than the button this replaces, because with 85%
    // overlap a wrong guess never gets contradicted.
    private var zEst = Float.NaN
    private var zLx = 0.0
    private var zLy = 0.0
    private var zAt = 0L
    private var zEvidenceAt = 0L         // when a cell last PROVED the storey
    private var dropHold = 0
    private var provisionalUsed = false
    private var pinnedLevel = -1
    private var pinnedIn = ""            // the room (Place.fid) it was picked in
    private var trackFor = ""
    private val layerBuf = FloatArray(IndoorGrid.MAX_SLOTS)
    private val EVIDENCE_MS = 12_000L    // after this long with no proof, say so
    private val PROVE_MARGIN = 3.0f      // yd to the next candidate before a cell proves it

    private fun placeHere(m: JSONObject): Place? {
        val cont = rect?.continent ?: return null
        ensurePlaces(cont)
        if (!indoorsNow(m)) return null
        if (placesFor != cont) return null            // still parsing on the other thread
        val wx = m.optDouble("wx", Double.NaN)
        val wy = m.optDouble("wy", Double.NaN)
        if (wx.isNaN() || wy.isNaN()) return null
        val list = places ?: return null
        // asked several times a frame (the draw, the framing, the spine, the tracker): once per position and grid arrival
        if (hereList === list && hereWx == wx && hereWy == wy && hereGrids == gridArrivals) return herePlace
        // SMALLEST match, not the first. Footprints nest: a tavern sits inside the district
        // WMO that contains it, and a Caverns of Time arm is a 900 yd box that would swallow
        // anything sharing its map. The most specific building is the one you are in.
        // FIX 3 (2026-11-23, Ironforge): the world box is only the first cut. The room must hold the point in its own LOCAL (rotated)
        // storey rects, and have walkable floor near it once its height field is read (IndoorPick): a turned city's shop box no longer
        // claims the hall beside it. Only the smallest room not yet read asks for its field (one at a time: never a churn of 13 MB reads)
        var asked = false
        val cands = ArrayList<IndoorPick.Candidate>()
        val byId = HashMap<String, Place>()
        for (p in list.filter { it.contains(wx, wy) }.sortedBy { (it.wxmax - it.wxmin) * (it.wymax - it.wymin) }) {
            val lx = p.localX(wx, wy); val ly = p.localY(wx, wy)
            val local = IndoorPick.insideLocal(p.levels.map { doubleArrayOf(it.lxmin, it.lxmax, it.lymin, it.lymax) }, lx, ly)
            val walk: Boolean? = if (!local) false else gridCache[p.fid]?.let { g ->
                IndoorPick.walkNear(g.cell, lx, ly) { x, y -> g.layersAt(x, y, layerBuf) }
            } ?: if (p.gridMeta == null) true else if (!asked) { asked = true; gridFor(p); null } else false
            cands.add(IndoorPick.Candidate(p.fid, (p.wxmax - p.wxmin) * (p.wymax - p.wymin), local, walk))
            byId[p.fid] = p
            if (local && walk != false) break             // the smallest room that may hold the point: the rest are bigger
        }
        val out = IndoorPick.choose(cands)?.let { byId[it.id] }
        hereList = list; hereWx = wx; hereWy = wy; hereGrids = gridArrivals; herePlace = out
        return out
    }
    private var hereList: List<Place>? = null
    private var hereWx = Double.NaN
    private var hereWy = Double.NaN
    private var hereGrids = -1
    private var herePlace: Place? = null
    /** counts the height fields that arrived (placeHere asks again once one has) */
    private var gridArrivals = 0

    private fun track(p: Place, wx: Double, wy: Double) {
        val g = gridFor(p) ?: return
        if (pinnedIn != p.fid) unpin("another room")         // (one picked in this room before its height file was read stays)
        if (trackFor != p.fid) {             // entered a different building: start over
            trackFor = p.fid
            zEst = Float.NaN
            dropHold = 0
            provisionalUsed = false
        }
        val lx = p.localX(wx, wy)
        val ly = p.localY(wx, wy)
        val now = android.os.SystemClock.elapsedRealtime()
        val dt = if (zAt == 0L) 0f else (now - zAt) / 1000f
        val moved = if (zAt == 0L) 0f else hypot(lx - zLx, ly - zLy).toFloat()
        zAt = now; zLx = lx; zLy = ly

        val n = g.layersAt(lx, ly, layerBuf)
        if (n == 0) return                   // off the walkable set: hold, do not invent
        val proves = n == 1

        if (zEst.isNaN()) {
            if (proves) { zEst = layerBuf[0]; zEvidenceAt = now; return }
            // Ambiguous cell and no history. Showing nothing at all is the honest answer but
            // a poor one on the FIRST tick after walking in the door, so take the lowest
            // candidate ONCE -- you nearly always enter a building at the bottom -- and mark
            // it unproven, which draws it at 55% with a hollow dot. If that guess is wrong
            // the gate throws it out within a step or two, and after that no more guessing:
            // the app waits for a cell that can only mean one thing. Upstairs in this inn
            // that is a median 2.5 yd away.
            if (!provisionalUsed) { provisionalUsed = true; zEst = layerBuf[0]; zEvidenceAt = 0L }
            return
        }
        // A LOG GAP IS NOT A TELEPORT, BUT IT IS NOT EVIDENCE EITHER. The stream is block
        // buffered and can go quiet; a quiet stretch across a staircase would otherwise be
        // resolved as "nearest to where I was", which is the old floor, with no way back.
        if (dt > 1.5f && !proves) { zEst = Float.NaN; return }

        val up = 0.6f + 1.8f * moved
        val down = min(2.5f + 3.0f * moved, 12f)
        var best = Float.NaN
        var bestD = Float.MAX_VALUE
        var second = Float.MAX_VALUE
        for (i in 0 until n) {
            val d = layerBuf[i] - zEst
            if (d > up || d < -down) continue
            val ad = abs(d)
            if (ad < bestD) { second = bestD; bestD = ad; best = layerBuf[i] }
            else if (ad < second) second = ad
        }
        if (best.isNaN()) { zEst = Float.NaN; return }

        // CHARGE FOR A BIG DROP. A stairwell lip or a balcony rail puts a cell 7 yd below the
        // one beside it, and taking that in one tick teleports the map to the floor below
        // while the player is standing still on the landing. Make a drop prove itself.
        if (zEst - best > 2.5f && moved < 1.5f) {
            if (++dropHold < 3) return
        }
        dropHold = 0
        zEst = best
        if (proves || second - bestD > PROVE_MARGIN) zEvidenceAt = now
    }

    /** true when the tracker has been running on guesswork for a while. */
    private fun floorUnsure() =
        zEst.isNaN() || zEvidenceAt == 0L ||
        android.os.SystemClock.elapsedRealtime() - zEvidenceAt > EVIDENCE_MS

    /**
     * Which storeys to draw, as [lowerIndex, upperIndex, u]. u is 0 on a level floor and
     * sweeps 0..1 across the middle of a staircase, which drives both the crossfade and the
     * camera so the map travels up the building instead of popping. -1 means "unknown".
     */
    private fun floorBlend(p: Place): FloatArray {
        val pick = pinnedHere(p)
        if (pick >= 0) return floatArrayOf(pick.toFloat(), pick.toFloat(), 0f)
        val L = p.levels
        return IndoorFloorBlend.atHeight(zEst, L.size, { L[it].zlo }, { L[it].zhi })
    }

    /**
     * The storey picked by hand in [p], -1 = none here. Issue 741 (2026-12-21, "Index: 1, Size: 1"): the player is in the next room before
     * its height file is read, and [track] lets the old pick go only after that; so nothing reads [pinnedLevel] without asking here
     */
    private fun pinnedHere(p: Place): Int = IndoorFloorBlend.pinned(pinnedLevel, pinnedIn, p.fid, p.levels.size)

    /** the pick let go, [why] in the log (nothing without a pick) */
    private fun unpin(why: String) {
        if (pinnedLevel >= 0) android.util.Log.i("WCMAP", "map: floor ${pinnedLevel + 1} picked by hand let go ($why)")
        pinnedLevel = -1
    }

    // A CACHE BUDGETED IN BYTES, NOT IN ENTRIES. A city district's plan is 1400x1047 ARGB,
    // which is 5.9 MB each; a twelve-storey one drawn with all its ghosts would ask for
    // fourteen of them at once. Counting entries says "8" and means 47 MB, and this device's
    // lowmemorykiller has already taken the game once.
    private var planBytes = 0L
    init { context.atHostEnd(MemWatch.source("plans") { planBytes }) }
    private val PLAN_BUDGET = 24L * 1024 * 1024
    // memory work #56 (D2, the user's yes 2026-11-19): the plans were never trimmed (0 - 24 MB in the reports). Android's pressure and
    // the reliefs keep at most the two newest while the map is on screen (the storey and its ghost) and none while it is not; a plan
    // drawn again is decoded again (off the UI thread, as before). Never recycled here: a draw may still hold one this frame
    init { context.atHostEnd(MemWatch.onTrim("plans") { level -> trimPlans(level) }) }
    private fun trimPlans(level: Int): Long {
        val keep = LowMemCuts.plansKept(level, isShown) ?: return 0L
        var b = 0L
        while (planCache.size > keep) {
            val k = planCache.keys.first()
            planCache.remove(k)?.let { b += it.byteCount.toLong() }
        }
        planBytes = (planBytes - b).coerceAtLeast(0L)
        return b
    }

    // DECODED OFF THE UI THREAD (D's full-catalogue report, 2026-10-13): a district's plan is 1400x1047, and decoding it inside
    // onDraw stalled the first frame in every newly entered building. A plan not decoded yet is asked for here and drawn when it
    // lands (until then the outdoor map, or the storey already showing, stands in). One decoder thread, so two 5.9 MB plans never
    // decode at once; a plan that cannot be decoded is not asked for again until the snapshot changes.
    private val planWanted = HashSet<String>()
    private var planGen = 0
    private val planDecoder by lazy {
        java.util.concurrent.Executors.newSingleThreadExecutor { r -> Thread(r, "map-plans").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    }

    private fun planBitmap(name: String?, half: Boolean = false, from: java.io.File? = null): Bitmap? {
        if (name == null) return null
        planCache[name]?.let {
            planCache.remove(name); planCache[name] = it       // touch: keep LRU honest
            return it
        }
        if (!planWanted.add(name)) return null
        val file = from ?: runCatching { interiorFile(name) }.getOrNull() ?: return null     // a bad asset reference: never asked again
        val gen = planGen
        planDecoder.execute {
            val bm = try {
                val o = BitmapFactory.Options()
                // A ghost is a 1 px contour drawn small and faint; half resolution is free.
                if (half) o.inSampleSize = 2
                BitmapFactory.decodeFile(file.path, o)
            } catch (t: Throwable) { null }
            post { planArrived(gen, name, bm) }
        }
        return null
    }

    private fun planArrived(gen: Int, name: String, bm: Bitmap?) {
        if (gen != planGen) { bm?.recycle(); return }       // the snapshot changed while it decoded
        if (bm == null) return                               // stays wanted: never retried every frame
        planWanted.remove(name)
        planCache[name] = bm
        planBytes += bm.byteCount.toLong()
        while (planBytes > PLAN_BUDGET && planCache.size > 2) {
            val k = planCache.keys.first()
            planCache.remove(k)?.let { planBytes -= it.byteCount.toLong(); it.recycle() }
        }
        invalidate()
    }

    // ---- THE GAME'S OWN FLOOR ART (b-interiors-game-art; the user's pick, 2026-10-17: COMBINE - "game minimap tiles as the picture
    // wherever they exist ...; Track B's geometry stays underneath for floors, stacked-floor picking, walkability and routing, and
    // draws the picture only where the game has none"). The art harvest's wmominimap.json (the client's WMOMinimapTexture rows for
    // the buildings the interiors snapshot shows, each group's box) and wmomm/<fid>.webp (the tiles): a storey whose groups have
    // tiles is drawn with them, Track B's outline on top; a storey without stays Track B's plan. Which storey a group's tiles belong
    // to: Track B's storey bands (WmoMinimap.assign). Read off the UI thread, again when the harvest rewrites the file.
    private var gameArt: Map<String, List<WmoMinimap.Group>> = emptyMap()
    private var gameArtStamp = -1L
    private var gameArtLoading = false
    private var gameArtProbeAt = 0L
    private val levelArt = HashMap<String, List<List<IntArray>>>()   // a place -> per storey its tiles (group's index, bx, by, fid, w, h)

    private fun gameArtNow(): Map<String, List<WmoMinimap.Group>> {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now >= gameArtProbeAt && !gameArtLoading) {
            gameArtProbeAt = now + 2_000
            val f = ArtHarvest.file("wmominimap.json")
            val st = if (f.isFile) f.lastModified() + f.length() else 0L
            if (st != gameArtStamp) {
                gameArtLoading = true
                Thread {
                    val parsed = HashMap<String, List<WmoMinimap.Group>>()
                    if (st != 0L) runCatching {
                        val roots = JSONObject(f.readText()).optJSONObject("roots")
                        roots?.keys()?.forEach { k -> WmoMinimap.groupsOf(roots.optJSONObject(k)).takeIf { it.isNotEmpty() }?.let { parsed[k] = it } }
                    }
                    post {
                        gameArtLoading = false; gameArtStamp = st; gameArt = parsed; levelArt.clear()
                        android.util.Log.i("WCMAP", "interiors: the game's floor art for ${parsed.size} buildings")
                        invalidate()
                    }
                }.apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
            }
        }
        return gameArt
    }

    /** storey [i] of [p]'s game tiles, or null when the game has none for it (Track B's plan then) */
    private fun levelArtOf(p: Place, i: Int): List<IntArray>? {
        val per = levelArt.getOrPut(p.fid) {
            val groups = gameArtNow()[p.fid.substringBefore('_')] ?: return null
            // a city's root holds every building in it, split into places: only the groups inside this place's storeys
            val lx0 = p.levels.minOf { it.lxmin }; val lx1 = p.levels.maxOf { it.lxmax }
            val ly0 = p.levels.minOf { it.lymin }; val ly1 = p.levels.maxOf { it.lymax }
            val mine = groups.filter { g -> g.bb[0] < lx1 && g.bb[3] > lx0 && g.bb[1] < ly1 && g.bb[4] > ly0 }
            val at = WmoMinimap.assign(FloatArray(mine.size) { mine[it].bb[2] }, p.levels.map { floatArrayOf(it.z0, it.z1) })
            List(p.levels.size) { li -> mine.indices.filter { at[it] == li }.flatMap { gi -> mine[gi].tiles.map { t -> intArrayOf(gi, *t) } } }
                .also { if (mine.isNotEmpty()) android.util.Log.i("WCMAP", "interiors: ${p.fid}: the game's art for ${mine.size} groups on " +
                    "${it.count { l -> l.isNotEmpty() }} of ${p.levels.size} storeys") }
        }
        return per.getOrNull(i)?.takeIf { it.isNotEmpty() }
    }

    /**
     * one storey with the game's tiles, Track B's outline over them; false = a tile is still decoding (the caller draws the plan
     * meanwhile). [tiles] from [levelArtOf]; the tiles' boxes come from that place's game groups.
     */
    private fun drawGameStorey(c: Canvas, p: Place, f: Level, tiles: List<IntArray>, alpha: Int,
                               sx: (Double) -> Float, sy: (Double) -> Float): Boolean {
        val r = rect ?: return false
        val groups = gameArt[p.fid.substringBefore('_')] ?: return false
        val lx0 = p.levels.minOf { it.lxmin }; val lx1 = p.levels.maxOf { it.lxmax }
        val ly0 = p.levels.minOf { it.lymin }; val ly1 = p.levels.maxOf { it.lymax }
        val mine = groups.filter { g -> g.bb[0] < lx1 && g.bb[3] > lx0 && g.bb[1] < ly1 && g.bb[4] > ly0 }
        val bms = tiles.map { t -> planBitmap("wmomm:${t[3]}", from = ArtHarvest.file(WmoMinimap.tileFile(t[3]))) }
        if (bms.any { it == null }) return false
        for ((k, t) in tiles.withIndex()) {
            val g = mine.getOrNull(t[0]) ?: continue
            val bm = bms[k] ?: continue
            val q = WmoMinimap.tileRect(g.bb, t[1], t[2], t[4], t[5])
            planSrc[0] = 0f; planSrc[1] = 0f
            planSrc[2] = bm.width.toFloat(); planSrc[3] = 0f
            planSrc[4] = 0f; planSrc[5] = bm.height.toFloat()
            // the image's top row is the high-y side (WmoMinimap): top-left (x0, y1), top-right (x1, y1), bottom-left (x0, y0)
            val lx = doubleArrayOf(q[0], q[2], q[0]); val ly = doubleArrayOf(q[3], q[3], q[1])
            for (i in 0..2) {
                planDst[i * 2] = sx(r.nx(p.worldY(lx[i], ly[i])))
                planDst[i * 2 + 1] = sy(r.ny(p.worldX(lx[i], ly[i])))
            }
            planMatrix.setPolyToPoly(planSrc, 0, planDst, 0, 3)
            pTile.alpha = alpha
            c.drawBitmap(bm, planMatrix, pTile)
        }
        pTile.alpha = 255
        planBitmap(f.outline)?.let { drawPlan(c, p, f, it, alpha, sx, sy) }
        return true
    }

    // ---- THE CAPITALS BY POSITION (2026-11-23, Ironforge; the user's D2 pick "Game's art now, slice later"): IndoorCityArt picks the
    // groups the player is in, by the root's own placement; drawn under any built room, on the outdoor map in the city's own shape
    // (1526: the city's painted map, 1524's base B, is gone, and no dark rectangle: "part of the world around it").

    /** this frame's game tiles drawn for a capital by position, the "no indoor map" note drawn (the tests) */
    var cityArtDrawn = 0
        private set
    /** this frame drew the floor's one picture ([IndoorCityArt.Mosaic]: the open map zoomed out past its tiles' cap; the tests) */
    var cityMosaicDrawn = false
        private set
    var indoorNoteDrawn = false
        private set
    /** the tests: the built room the player is in now (its key), or null */
    fun indoorPlaceKey(): String? = map?.let { placeHere(it) }?.fid

    private class CitySel(val city: IndoorCityArt.City, val t: DoubleArray, val groups: List<WmoMinimap.Group>, val pick: IndoorCityArt.Pick)
    private val cityTracker = IndoorCityArt.Tracker()
    /** the floor last known in a capital's built room (its root's own space), carried into the hall for [CITY_Z_MS] */
    private var cityZ = Float.NaN
    private var cityZAt = 0L
    private var cityZRoot = 0
    private val CITY_Z_MS = 4_000L

    /** a capital's built room and the height its tracker knows (that room's root and its own space), or null */
    private fun cityRoomZ(p: Place): Pair<Int, Float>? {
        val root = p.fid.substringBefore('_').toIntOrNull() ?: return null
        if (IndoorCityArt.byRoot(root) == null || zEst.isNaN()) return null
        return root to zEst
    }

    /** the root's placement: a built room of it on this continent (the same transform), else the city's own */
    private fun cityTransform(city: IndoorCityArt.City): DoubleArray {
        if (placesFor == city.continent) places?.firstOrNull { it.fid.startsWith("${city.root}_") }?.let { return doubleArrayOf(it.ox, it.oy, it.cs, it.sn) }
        return city.l2w
    }

    private fun cityArtHere(m: JSONObject, indoors: Boolean, place: Place?): CitySel? {
        val r = rect ?: return null
        val wx = m.optDouble("wx", Double.NaN); val wy = m.optDouble("wy", Double.NaN)
        val city = IndoorCityArt.cityAt(r.continent, wx, wy) ?: run { cityTracker.reset(); return null }
        if (!IndoorCityArt.shows(city, indoors, m.optInt("mapID", 0), m.optInt("onTaxi", 0) == 1)) return null
        val groups = gameArtNow()[city.root.toString()]?.filter { it.tiles.isNotEmpty() }?.takeIf { it.isNotEmpty() } ?: return null
        val t = cityTransform(city)
        val now = android.os.SystemClock.elapsedRealtime()
        val z = when {
            place != null && cityRoomZ(place)?.first == city.root && !floorUnsure() -> zEst
            cityZRoot == city.root && now - cityZAt < CITY_Z_MS -> cityZ
            else -> Float.NaN
        }
        val pick = cityTracker.pick(city.root, groups.map { it.bb }, city.localX(wx, wy, t), city.localY(wx, wy, t), z) ?: return null
        return CitySel(city, t, groups, pick)
    }

    /**
     * the city's own shape (1526, the user: "I want it to look like its still part of the world around it ... Can't we just make it
     * seemless like with stormwind?"): the floor's groups' own boxes, turned with the city, one path (no seam where two meet), in the
     * indoor dark ([IndoorCityArt.BACKING]) under the art - the gaps inside the city no art covers; outside it the outdoor map. Not
     * anti-aliased, as the tiles ([pTile]): the dark and the art end on the same pixels, no dark rim past the art
     */
    private val cityShape = Path()
    private val cityCorners = FloatArray(8)
    private val pCityShape = Paint().apply { color = IndoorCityArt.BACKING; style = Paint.Style.FILL; isAntiAlias = false }

    /** A: the city's own shape in the dark, then the game's tiles of the picked groups that are in view, unsure at 55 % */
    private fun drawCityArt(c: Canvas, sel: CitySel, left: Float, top: Float, fw: Float, fh: Float,
                            sx: (Double) -> Float, sy: (Double) -> Float) {
        val r = rect ?: return
        val t = sel.t
        fun wX(lx: Double, ly: Double) = t[0] - lx * t[2] + ly * t[3]
        fun wY(lx: Double, ly: Double) = t[1] - lx * t[3] - ly * t[2]
        fun scrX(lx: Double, ly: Double) = sx(r.nx(wY(lx, ly)))
        fun scrY(lx: Double, ly: Double) = sy(r.ny(wX(lx, ly)))
        cityShape.rewind()
        cityShape.fillType = Path.FillType.WINDING
        for (gi in sel.pick.groups) {
            val b = sel.groups.getOrNull(gi)?.bb ?: continue
            // the box's corners (x1, y1), (x2, y1), (x2, y2), (x1, y2) on screen, kept in one array (no garbage per frame)
            var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
            for (k in 0..3) {
                val lx = (if (k == 1 || k == 2) b[3] else b[0]).toDouble(); val ly = (if (k >= 2) b[4] else b[1]).toDouble()
                val a = scrX(lx, ly); val e = scrY(lx, ly)
                cityCorners[k * 2] = a; cityCorners[k * 2 + 1] = e
                x0 = min(x0, a); x1 = max(x1, a); y0 = min(y0, e); y1 = max(y1, e)
            }
            if (x1 < left || x0 > left + fw || y1 < top || y0 > top + fh) continue
            cityShape.moveTo(cityCorners[0], cityCorners[1])
            for (k in 1..3) cityShape.lineTo(cityCorners[k * 2], cityCorners[k * 2 + 1])
            cityShape.close()
        }
        c.drawPath(cityShape, pCityShape)
        val vis = ArrayList<Pair<WmoMinimap.Group, IntArray>>()
        for (gi in sel.pick.groups) {
            val g = sel.groups.getOrNull(gi) ?: continue
            for (tile in g.tiles) {
                val q = WmoMinimap.tileRect(g.bb, tile[0], tile[1], tile[3], tile[4])
                var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE; var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
                for (lx in doubleArrayOf(q[0], q[2])) for (ly in doubleArrayOf(q[1], q[3])) {
                    val a = scrX(lx, ly); val b = scrY(lx, ly)
                    x0 = min(x0, a); x1 = max(x1, a); y0 = min(y0, b); y1 = max(y1, b)
                }
                if (x1 < left || x0 > left + fw || y1 < top || y0 > top + fh) continue
                vis.add(g to tile)
            }
        }
        // the view's pixels a yard (one projection for every tile): full size unless a half-size tile loses nothing
        val pxPerYd = Math.hypot((scrX(1.0, 0.0) - scrX(0.0, 0.0)).toDouble(), (scrY(1.0, 0.0) - scrY(0.0, 0.0)).toDouble())
        val alpha = if (sel.pick.sure) 255 else 140
        /** a picture over the local rect x0..x1, y0..y1 (its top row the high-y side, as WmoMinimap's tiles) */
        fun drawLocal(bm: Bitmap, x0: Double, y0: Double, x1: Double, y1: Double) {
            planSrc[0] = 0f; planSrc[1] = 0f
            planSrc[2] = bm.width.toFloat(); planSrc[3] = 0f
            planSrc[4] = 0f; planSrc[5] = bm.height.toFloat()
            // top-left (x0, y1), top-right (x1, y1), bottom-left (x0, y0)
            planDst[0] = scrX(x0, y1); planDst[1] = scrY(x0, y1)
            planDst[2] = scrX(x1, y1); planDst[3] = scrY(x1, y1)
            planDst[4] = scrX(x0, y0); planDst[5] = scrY(x0, y0)
            planMatrix.setPolyToPoly(planSrc, 0, planDst, 0, 3)
            pTile.alpha = alpha
            c.drawBitmap(bm, planMatrix, pTile)
        }
        fun drawTile(bm: Bitmap, g: WmoMinimap.Group, tile: IntArray) {
            val q = WmoMinimap.tileRect(g.bb, tile[0], tile[1], tile[3], tile[4])
            drawLocal(bm, q[0], q[1], q[2], q[3])
            cityArtDrawn++
        }
        if (vis.size > IndoorCityArt.TILES_MAX) {
            // zoomed out over the city (1526 follow-up: it was the dark alone here, a dark block): the floor's one picture, at the view's
            // level of detail, built off the UI thread; until it lands, one of another level, else the tiles already decoded, stand in
            val lod = IndoorCityArt.Mosaic.lod(pxPerYd)
            val key = IndoorCityArt.Mosaic.key(sel.city.root, sel.groups, sel.pick.groups, lod)
            val lay = mosaicLays[key] ?: IndoorCityArt.Mosaic.layout(sel.groups, sel.pick.groups, lod)?.also { l ->
                mosaicLays[key] = l
                while (mosaicLays.size > MOSAIC_LAYS) mosaicLays.remove(mosaicLays.keys.first())
            }
            val prefix = key.substringBefore('@') + "@"
            val shown = lay?.let { l -> cityMosaic(key, l)?.let { it to l } }
                ?: mosaicLays.entries.firstNotNullOfOrNull { (k, l) -> if (k.startsWith(prefix)) planCache[k]?.let { it to l } else null }
            if (shown != null) {
                val (bm, l) = shown
                drawLocal(bm, l.x0, l.y0, l.x1, l.y1)
                cityMosaicDrawn = true
            } else for ((g, tile) in vis) (planCache["wmomm2:" + tile[2]] ?: planCache["wmomm:" + tile[2]])?.let { drawTile(it, g, tile) }
            pTile.alpha = 255
            return
        }
        val half = IndoorCityArt.halfSize(vis.size, pxPerYd)
        for ((g, tile) in vis) {
            val bm = planBitmap((if (half) "wmomm2:" else "wmomm:") + tile[2], half = half, from = ArtHarvest.file(WmoMinimap.tileFile(tile[2]))) ?: continue
            drawTile(bm, g, tile)
        }
        pTile.alpha = 255
    }

    /** the mosaics' layouts by their cache name (a few: the levels of the floor in view) */
    private val mosaicLays = LinkedHashMap<String, IndoorCityArt.Mosaic.Layout>()
    private val MOSAIC_LAYS = 6

    /**
     * the floor's one picture ([IndoorCityArt.Mosaic]) from the plan cache (its 24 MB budget, its trims), or null while it is built: asked
     * for once, built on the plans' thread from its tiles decoded small (one at a time), landed as a plan does ([planArrived])
     */
    private fun cityMosaic(key: String, lay: IndoorCityArt.Mosaic.Layout): Bitmap? {
        planCache[key]?.let {
            planCache.remove(key); planCache[key] = it       // touch: keep LRU honest
            return it
        }
        if (!planWanted.add(key)) return null
        val files = lay.cells.map { ArtHarvest.file(WmoMinimap.tileFile(it.fid)) }
        val gen = planGen
        planDecoder.execute {
            val bm = try {
                val out = Bitmap.createBitmap(lay.w, lay.h, Bitmap.Config.ARGB_8888)
                val cv = Canvas(out)
                // no anti-aliasing: each pixel belongs to exactly one tile, no seam where two meet (pTile's rule)
                val p = Paint(Paint.FILTER_BITMAP_FLAG)
                val o = BitmapFactory.Options().apply { inSampleSize = lay.sample }
                val dst = RectF()
                var drew = 0
                var lastFid = Int.MIN_VALUE; var last: Bitmap? = null
                for ((i, cell) in lay.cells.withIndex()) {
                    if (cell.fid != lastFid) {
                        last?.recycle()
                        last = runCatching { BitmapFactory.decodeFile(files[i].path, o) }.getOrNull(); lastFid = cell.fid
                    }
                    val t = last ?: continue
                    dst.set(cell.l, cell.t, cell.r, cell.b)
                    cv.drawBitmap(t, null, dst, p)
                    drew++
                }
                last?.recycle()
                if (drew == 0) { out.recycle(); null } else out
            } catch (t: Throwable) { null }
            post { planArrived(gen, key, bm) }
        }
        return null
    }

    /** the note may show: the rooms of this continent are read (or there is no published snapshot at all) and the player has a place */
    private fun indoorNoteDue(m: JSONObject): Boolean {
        val r = rect ?: return false
        if (!m.optDouble("wx", Double.NaN).isFinite() || !m.optDouble("wy", Double.NaN).isFinite()) return false
        return placesFor == r.continent || !placesSnapshot.directory.isDirectory
    }

    /** World AABB of a level, from the four corners of its local rect. */
    private fun levelWorldBox(p: Place, f: Level): DoubleArray {
        val lx = doubleArrayOf(f.lxmin, f.lxmax, f.lxmax, f.lxmin)
        val ly = doubleArrayOf(f.lymin, f.lymin, f.lymax, f.lymax)
        var x0 = Double.MAX_VALUE; var x1 = -Double.MAX_VALUE
        var y0 = Double.MAX_VALUE; var y1 = -Double.MAX_VALUE
        for (i in 0..3) {
            val wx = p.worldX(lx[i], ly[i]); val wy = p.worldY(lx[i], ly[i])
            if (wx < x0) x0 = wx
            if (wx > x1) x1 = wx
            if (wy < y0) y0 = wy
            if (wy > y1) y1 = wy
        }
        return doubleArrayOf(x0, x1, y0, y1)
    }

    /** Draw one baked local-space plan through the shared world projection. */
    private fun drawPlan(c: Canvas, p: Place, f: Level, bmp: Bitmap, alpha: Int,
                         sx: (Double) -> Float, sy: (Double) -> Float) {
        val r = rect ?: return
        planSrc[0] = 0f; planSrc[1] = 0f
        planSrc[2] = bmp.width.toFloat(); planSrc[3] = 0f
        planSrc[4] = 0f; planSrc[5] = bmp.height.toFloat()
        val lx = doubleArrayOf(f.lxmin, f.lxmax, f.lxmin)
        val ly = doubleArrayOf(f.lymax, f.lymax, f.lymin)
        for (i in 0..2) {
            planDst[i * 2] = sx(r.nx(p.worldY(lx[i], ly[i])))
            planDst[i * 2 + 1] = sy(r.ny(p.worldX(lx[i], ly[i])))
        }
        planMatrix.setPolyToPoly(planSrc, 0, planDst, 0, 3)
        pArt.alpha = alpha
        c.drawBitmap(bmp, planMatrix, pArt)
        pArt.alpha = 255
    }

    private val zoneMatrix = Matrix()
    private var zonePts = FloatArray(256)
    private val zonePath = Path()
    private val pZoneFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pZoneRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = Theme.ZONE_RIM_PX; strokeJoin = Paint.Join.ROUND
    }

    private fun addRing(src: FloatArray) {
        if (zonePts.size < src.size) zonePts = FloatArray(src.size * 2)
        zoneMatrix.mapPoints(zonePts, 0, src, 0, src.size / 2)
        zonePath.moveTo(zonePts[0], zonePts[1])
        var i = 2
        while (i < src.size) { zonePath.lineTo(zonePts[i], zonePts[i + 1]); i += 2 }
        zonePath.close()
    }

    /**
     * A storey's transition zones over its plan, UI Art's look: filled at the zone colour's own alpha
     * with a ZONE_RIM_PX rim, no glyph. The points are mapped to the SCREEN first and stroked there,
     * so the rim is the same width at every zoom. The matrix is built from the storey's full-size w/h,
     * not from a decoded bitmap (the ghost outlines decode at half size). [alpha] follows the storey's
     * own crossfade.
     */
    private fun drawZones(c: Canvas, p: Place, f: Level, alpha: Float,
                          sx: (Double) -> Float, sy: (Double) -> Float) {
        if (f.zones.isEmpty() || f.w <= 0 || f.h <= 0 || alpha <= 0.01f) return
        val r = rect ?: return
        planSrc[0] = 0f; planSrc[1] = 0f
        planSrc[2] = f.w.toFloat(); planSrc[3] = 0f
        planSrc[4] = 0f; planSrc[5] = f.h.toFloat()
        val lx = doubleArrayOf(f.lxmin, f.lxmax, f.lxmin)
        val ly = doubleArrayOf(f.lymax, f.lymax, f.lymin)
        for (i in 0..2) {
            planDst[i * 2] = sx(r.nx(p.worldY(lx[i], ly[i])))
            planDst[i * 2 + 1] = sy(r.ny(p.worldX(lx[i], ly[i])))
        }
        zoneMatrix.setPolyToPoly(planSrc, 0, planDst, 0, 3)
        for (z in f.zones) {
            zonePath.reset()
            zonePath.fillType = Path.FillType.EVEN_ODD
            addRing(z.ring)
            for (h in z.holes) addRing(h)
            val fill = when (z.kind) { 0 -> Theme.zoneExit; 1 -> Theme.zoneUp; else -> Theme.zoneDown }
            val rim = when (z.kind) { 0 -> Theme.zoneExitRim; 1 -> Theme.zoneUpRim; else -> Theme.zoneDownRim }
            pZoneFill.color = fill
            pZoneFill.alpha = (Color.alpha(fill) * alpha).toInt()
            pZoneRim.color = rim
            pZoneRim.alpha = (255 * alpha).toInt()
            c.drawPath(zonePath, pZoneFill)
            c.drawPath(zonePath, pZoneRim)
        }
    }

    // ---- AUTO-FRAMING -------------------------------------------------------------------
    // The view decides what it should CONTAIN and solves for centre+zoom, instead of holding a
    // zoom number the player has to manage. Four situations, in priority order:
    //   indoors   a cave or a building: the space that matters is tens of yards across, so
    //             frame that and nothing else. The addon sends IsIndoors() on every tick.
    //   arrived   the nearest tracked objective is within ARRIVE_YD: frame you AND it, so the
    //             last hundred yards of "where actually is it" are legible.
    //   cruising  objectives known but far: frame you and them together, capped, so the map
    //             answers "which way" without shrinking to a postage stamp.
    //   idle      no objectives: a fixed comfortable radius around you.
    // All distances are YARDS and converted through the zone rect, so a small zone and a huge
    // one frame the same amount of ground rather than the same fraction of the map.
    // ALWAYS ON since 2026-10-02 (the user: "I want to remove the dynamic map toggle, as I REALLY love the way that it currently
    // works"): Settings' Dynamic zoom switch and its fixed Indoor / Outdoor widths are gone. Pinch or +/- still turn it off
    // for the moment; a double-tap or selecting a quest turns it back on.
    private var autoZoom = true

    // indoors or not (the map document's flag; the small map's two widths follow it), and the glide of a zoom change
    private var indoorSeen = false
    private var zoomEase = Float.NaN               // target of a gliding zoom change; NaN = none
    private var lastZoomEaseAt = 0L
    private val ZOOM_EASE_TAU = 0.18f              // seconds

    init {
        context.atHostEnd(Settings.onChange(weakly(this) { v -> v.applySettings() }))      // weakly: a map made again never keeps this one ([weakly])
    }

    /** Settings changed (from the Settings room): take them on now. */
    fun applySettings() {
        post { refreshQtStep(force = true) }       // into / out of QuestTrail: its step is the focus, or no longer (b-qtrail-focus)
        postInvalidate()                           // the small map's widths are read every frame
    }

    private fun noteIndoor(m: JSONObject?) {
        val ind = m?.let { indoorsNow(it) } ?: return
        if (ind != indoorSeen) indoorSeen = ind
    }

    /**
     * THE MAP'S INDOORS (1525; the device read on test 1524: Ironforge's ring says "indoors": false, so the city's art never drew there;
     * the user's pick "Ironforge + Undercity"): the add-on's own flag, or Ironforge / the Undercity by position - inside the city's
     * footprint AND on the city's own map (the gates are Dun Morogh's, the Ruins of Lordaeron above the Undercity Tirisfal's), never on a
     * taxi ([IndoorCityArt.indoorsHere]). Every indoor decision asks it: the built rooms, the game's art, the dark under them, the note, the
     * framing and the small map's indoor width. (The walked-ground record keeps the game's own flag.)
     */
    private fun indoorsNow(m: JSONObject): Boolean {
        if (m.optBoolean("indoors", false)) return true
        val r = rect ?: return false
        return IndoorCityArt.indoorsHere(false, m.optInt("mapID", 0), r.continent, m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN),
            m.optInt("onTaxi", 0) == 1)
    }

    /** zoom factor that shows [yards] across the map width in the current zone, or NaN */
    private fun zoomForYards(yards: Int): Float {
        val r = rect ?: return Float.NaN
        if (!r.valid) return Float.NaN
        return (r.width.toFloat() / yards).coerceIn(1f, ZOOM_MAX)
    }

    /** once per frame: glide a zoom change (a focus's restore) */
    private fun stepFixedZoom() {
        val now = android.os.SystemClock.elapsedRealtime()
        if (zoomEase.isNaN()) return
        val dt = if (lastZoomEaseAt == 0L) 0.016f else ((now - lastZoomEaseAt) / 1000f).coerceIn(0f, 0.1f)
        lastZoomEaseAt = now
        // ease in log space: a zoom change reads as even steps of scale, not of the number
        val k = 1f - exp(-dt / ZOOM_EASE_TAU)
        zoom = exp(ln(zoom) + (ln(zoomEase) - ln(zoom)) * k).coerceIn(1f, ZOOM_MAX)
        if (abs(ln(zoom / zoomEase)) < 0.01f) { zoom = zoomEase; zoomEase = Float.NaN }
        else postInvalidateOnAnimation()
    }
    private var autoCx = 0.5f
    private var autoCy = 0.5f
    private var autoZoomCur = 3f
    private val CAM_TAU = 0.45f        // seconds; the camera's easing time constant
    private var lastCamAt = 0L
    // THE CAMERA FOLLOWS THE PLAYER RIGIDLY AND EASES ONLY THE FRAMING. It used to ease the
    // whole centre, so while walking the view trailed the arrow by speed x CAM_TAU and kept
    // sliding for a second after a stop -- the map visibly arriving late, on top of whatever
    // the data pipeline cost. Now each frame says how much its centre moves WITH the player
    // (the anchor: 1 = centred on you, 0.5 = midpoint of you and an objective, 0 = a building
    // that does not move), that share is applied directly, and only the rest -- the framing
    // decision itself -- is eased. Walking is instant; changing what is framed still glides.
    private var camResX = 0f
    private var camResY = 0f
    private var camAncX = Float.NaN    // NaN = re-seed from what is on screen
    private var camAncY = 0f
    private var camLastPx = 0f
    private var camLastPy = 0f
    private var lastViewCx = 0.5f
    private var lastViewCy = 0.5f
    private val INDOOR_YD = 70f
    private val ARRIVE_YD = 150f
    private val ARRIVE_PAD_YD = 45f
    private val CRUISE_YD = 260f
    private val MAX_FRAME_YD = 1100f   // never zoom out past this to reach a far objective

    /** @return [centreX, centreY, zoom, anchorX, anchorY] in map space (anchor = how much
     *  the centre moves with the player), or null if we cannot measure yards. */
    private fun computeFrame(m: JSONObject, px: Double, py: Double): FloatArray? {
        val r = rect ?: return null
        if (!r.valid || px.isNaN() || py.isNaN()) return null
        val yw = r.width.toFloat()
        val yh = r.height.toFloat()
        val cx = px.toFloat()
        val cy = py.toFloat()

        fun frameRadius(yards: Float): FloatArray {
            val half = (yards / yh).coerceAtLeast(0.5f / ZOOM_MAX)
            return floatArrayOf(cx, cy, (0.5f / half), 1f, 1f)
        }

        if (indoorsNow(m)) {
            // frame the actual building when we have its floorplan, not a guessed radius.
            // On the stairs the two storeys' rects are BLENDED by the same u that crossfades
            // them, so the camera travels up the building rather than jumping at the top.
            val pl = placeHere(m)
            if (pl != null) {
                val bl = floorBlend(pl)
                val lo = bl[0].toInt()
                val hiIdx = bl[1].toInt()
                val box = if (lo >= 0) {
                    val a0 = levelWorldBox(pl, pl.levels[lo])
                    val a1 = levelWorldBox(pl, pl.levels[hiIdx])
                    DoubleArray(4) { a0[it] + (a1[it] - a0[it]) * bl[2] }
                } else {
                    // unsure which storey: frame the whole building, which is also the honest
                    // picture -- every storey is on screen as a ghost
                    doubleArrayOf(pl.wxmin, pl.wxmax, pl.wymin, pl.wymax)
                }
                val nx0 = r.nx(box[3]).toFloat(); val nx1 = r.nx(box[2]).toFloat()
                val ny0 = r.ny(box[1]).toFloat(); val ny1 = r.ny(box[0]).toFloat()
                val padX = 12f / yw; val padY = 12f / yh
                val half = max(max(abs(nx1 - nx0) / 2f + padX, abs(ny1 - ny0) / 2f + padY),
                               0.5f / ZOOM_MAX)
                return floatArrayOf((nx0 + nx1) / 2f, (ny0 + ny1) / 2f, 0.5f / half, 0f, 0f)
            }
            return frameRadius(INDOOR_YD)
        }

        // tracked objectives on this map. A quest ready to turn in is framed at its TURN-IN
        // point (questXY), since that is where the player is going next. Available quests
        // ("avail") are deliberately left out: offers, not destinations, and a zone can hold
        // dozens that would drag the frame out to the whole map.
        var minX = cx; var maxX = cx; var minY = cy; var maxY = cy
        var nearest = Float.MAX_VALUE
        var nearestX = 0f; var nearestY = 0f
        var any = false
        m.optJSONArray("quests")?.let { a ->
            for (i in 0 until a.length()) {
                val q = a.optJSONObject(i) ?: continue
                if (!shownQuest(q.optInt("questID", 0))) continue     // untracked: not on the map at all
                val src = questXY(q, qxy)
                if (src == 0) continue
                val qx = qxy[0].toFloat()
                val qy = qxy[1].toFloat()
                any = true
                // The addon's `dist` is the game's distance to the QUEST, and nothing says it is
                // measured to the turn-in point, so for that point measure it here, in yards,
                // through the same rect the frame is solved in.
                val d = if (src == 2) hypot((qx - cx) * yw, (qy - cy) * yh)
                        else if (q.has("dist")) q.optDouble("dist").toFloat() else Float.MAX_VALUE
                if (d < nearest) { nearest = d; nearestX = qx; nearestY = qy }
                minX = min(minX, qx); maxX = max(maxX, qx)
                minY = min(minY, qy); maxY = max(maxY, qy)
            }
        }
        // a QuestieDB guess stands in for the game's missing point (deriveQdb): each guessed quest's lead spot is framed like one
        // (the emulator look, 2026-10-06: at the automatic zoom the guesses sat outside the view)
        for (s in qdbSpots) {
            if (!s.lead) continue
            val qx = s.x.toFloat(); val qy = s.y.toFloat()
            any = true
            val d = hypot((qx - cx) * yw, (qy - cy) * yh)
            if (d < nearest) { nearest = d; nearestX = qx; nearestY = qy }
            minX = min(minX, qx); maxX = max(maxX, qx)
            minY = min(minY, qy); maxY = max(maxY, qy)
        }
        // THE SELECTED QUEST (the user's 2026-09-30 rule, see revealSelected): the frame is the player and that quest, however
        // far (up to the whole zone), instead of the nearest objective
        // THE CORPSE (a ghost): the player and the corpse, up to the whole zone, as for a selected quest; a corpse on another
        // map leaves the framing alone (the rim arrow points the way)
        if (corpseOnMap()) {
            val gx = corpseX.toFloat(); val gy = corpseY.toFloat()
            val f = solveFrame(cx, cy, min(cx, gx), max(cx, gx), min(cy, gy), max(cy, gy), yw, yh, capYd = Float.MAX_VALUE)
            // 1.4 times wider about the same centre (so the anchor that makes the view follow the player is unchanged): at a
            // far corpse's zoom solveFrame's 45 yd pad is ~30 px, and the stone must stand clear of the arrow's band at the edge
            // (seen on the emulator: half a stone at the edge with the arrow beside it)
            f[2] = max(1f, f[2] / 1.4f)
            return f
        }
        val sp = selectedPoint()
        if (sp != null) {
            minX = min(cx, sp.x.toFloat()); maxX = max(cx, sp.x.toFloat())
            minY = min(cy, sp.y.toFloat()); maxY = max(cy, sp.y.toFloat())
            return solveFrame(cx, cy, minX, maxX, minY, maxY, yw, yh, capYd = Float.MAX_VALUE)
        }
        if (!any) return frameRadius(CRUISE_YD)

        // ARRIVED: frame just the player and that one objective, tightly.
        if (nearest <= ARRIVE_YD) {
            minX = min(cx, nearestX); maxX = max(cx, nearestX)
            minY = min(cy, nearestY); maxY = max(cy, nearestY)
        }
        return solveFrame(cx, cy, minX, maxX, minY, maxY, yw, yh, capYd = MAX_FRAME_YD)
    }

    /**
     * The frame around a box (map space) holding the player at ([cx], [cy]), padded, capped at [capYd] across (and at the
     * whole zone). The quest list covers the field's left strip, so the box must fit in the part right of it: the width is
     * widened by the list's share, and the projection's own shift (cxView) centres it there.
     */
    private fun solveFrame(cx: Float, cy: Float, minX: Float, maxX: Float, minY: Float, maxY: Float,
                           yw: Float, yh: Float, capYd: Float): FloatArray {

        val padX = ARRIVE_PAD_YD / yw
        val padY = ARRIVE_PAD_YD / yh
        val visible = if (lastFieldW > 0f) ((lastFieldW - lastTrackPx) / lastFieldW).coerceIn(0.4f, 1f) else 1f
        var halfX = ((maxX - minX) / 2f + padX) / visible
        var halfY = (maxY - minY) / 2f + padY
        // cap how far out we will go chasing a distant objective (a SELECTED quest: up to the whole zone)
        halfX = min(halfX, min(capYd / yw, 0.5f))
        halfY = min(halfY, min(capYd / yh, 0.5f))
        val half = max(max(halfX, halfY), 0.5f / ZOOM_MAX)
        // the centre is the bbox midpoint, so it moves with the player by half for each side
        // of the box the player IS
        var ax = (if (minX == cx) 0.5f else 0f) + (if (maxX == cx) 0.5f else 0f)
        var ay = (if (minY == cy) 0.5f else 0f) + (if (maxY == cy) 0.5f else 0f)
        var mx = (minX + maxX) / 2f
        var my = (minY + maxY) / 2f
        // THE PLAYER STAYS ON SCREEN (FrameKeep, p-map-center): a CAPPED box (objectives wider apart than capYd) kept the box's
        // middle as the centre, and the capped view could leave the player at its edge or off it. The centre slides toward the
        // player until the player is inside FrameKeep.SHARE of the visible half (x: right of the list, which the projection
        // centres on; y: from the field's shape, as fullMapping / onDraw solve it), and then follows the player one for one.
        // Not at whole-zone view (half 0.5: everything shows).
        if (half < 0.5f) {
            val ratio = if (lastFieldW > 0f && lastFieldH > 0f) lastFieldH / lastFieldW else 2f / 3f
            val kx = FrameKeep.keep(mx, cx, half * visible)
            val ky = FrameKeep.keep(my, cy, half * yw / yh * ratio)
            if (kx.second) { mx = kx.first; ax = 1f }
            if (ky.second) { my = ky.first; ay = 1f }
        }
        return floatArrayOf(mx, my, 0.5f / half, ax, ay)
    }

    // ---- BUTTON FADE. The controls are needed for a second and then they are just three
    // bright rectangles sitting on the map. They hold full opacity briefly after any touch and
    // then sink to a ghost, so the terrain underneath is never permanently covered.
    private var lastTouchAt = 0L
    private val FADE_HOLD_MS = 1800L
    private val FADE_MS = 450f
    private val FADE_MIN = 0.16f

    private fun buttonAlpha(): Float {
        val since = System.currentTimeMillis() - lastTouchAt
        if (since < FADE_HOLD_MS) return 1f
        val t = ((since - FADE_HOLD_MS) / FADE_MS).coerceIn(0f, 1f)
        return 1f - (1f - FADE_MIN) * t
    }

    private val RECENTRE_MS = 650f
    private val MOVE_EPS = 0.002f      // ~7 yards in Elwynn; below this it is sampling jitter
    private val DRAG_GRACE_MS = 350L   // do not glide between two scroll events of one drag

    private var lastSide = 0f
    private var lastFieldW = 0f
    private var lastFieldH = 0f
    private var lastFieldTop = 0f
    private var lastTrackPx = 0f        // the quest list's strip over the field's left side, last frame
    private var lastHalfX = 0f          // the Map room's projection, for the drag maths
    private var lastHalfY = 0f

    private var btnIn = RectF()
    private var btnOut = RectF()
    private var btnHome = RectF()
    private var btnFilter = RectF()
    // The floor spine: a column of slabs on the right edge, HIGHEST AT THE TOP, so it reads
    // as a little side elevation of the building rather than as a list. It says how many
    // storeys there are, which one you are on, and how sure the app is, in no words at all.
    // It replaces a button labelled "2/3", which had no state, no affordance for how many
    // storeys existed, and made the map's correctness the player's job.
    private val spine = ArrayList<RectF>()

    // ---- the bundled service-POI layer (see PoiStore). Loaded off the UI thread: the Eastern
    // Kingdoms file is 143 KB of JSON and parsing it in onDraw drops frames on this device.
    private var continentId = -1
    private var continentList: List<PoiStore.Poi>? = null
    private var rect: PoiStore.Rect? = null
    private var seed: List<PoiStore.Pin> = emptyList()
    // the filter panel's Show switches are KEPT across app lives (b-map-filters-persist): the role bits here, Rares ([showRares])
    // beside them, app-wide like Sparkles ("mapprobe") and the Map room's ("maproom")
    private val filterPrefs by lazy {
        context.getSharedPreferences("mapfilters", Context.MODE_PRIVATE).also { p ->
            // test73 (the user: "let's remove the aggro circles from the bottom screen (and from the options if it's there)"): the
            // "Aggro rings" filter's saved switch goes quietly
            runCatching { if (p.contains("q_aggro")) p.edit().remove("q_aggro").apply() }
        }
    }
    private var mask = runCatching { filterPrefs.getInt("mask", PoiStore.DEFAULT_MASK) }.getOrDefault(PoiStore.DEFAULT_MASK)
    private var filterOpen = false
        set(v) { if (v && !field) filterTab = 0; field = v }
    /** the Filter panel's tab (the user's "Tabs as drawn", 2026-10-17): 0 Quests, 1 Services, 2 Gathering & rares; Quests on opening */
    private var filterTab = 0
    private val FILTER_TABS = listOf("Quests", "Services", "Gathering & rares")
    private val filterHits = HashMap<Int, RectF>()
    private val filterBox = RectF()          // the open panel, as last drawn
    private var seedNote = ""
    private var zoneMatch: PoiStore.ZoneMatch? = null

    // ---- COMPACT MODE: the same map as Home's minimap (user ruling 2026-09-28: "My companion
    // map, full right side", no compass ring). Home BORROWS this one instance -- it moves the view
    // into its own frame and sets compact -- because a second MapView would hold a second copy
    // of the zone art, the floorplans, the arrow's trail and the floor tracker.
    // In compact mode the map FILLS the view (cropped, not letterboxed), always follows the
    // player at its own width in yards (Settings.minimapYd), and draws no header, buttons, floor
    // spine or labels. It reads the Map room's zoom, pan and camera but never writes them, so the
    // Map room comes back exactly as it was left. A tap goes to the host.
    // Nothing is allocated per size: Home resizes the view every frame during its transitions.
    var compact = false
        set(v) {
            if (field == v) return
            field = v
            filterOpen = false
            pmenu.close(); closePanel(); stepChoice.close()
            compactDown = false
            lastCamAt = 0L                  // the Map room's camera eases from a fresh clock
            postInvalidate()
        }
    /**
     * Pixels kept clear at the RIGHT end of the header, for a host that draws a control over it
     * (Home's close button while it shows the map full screen). The coordinates and the age line
     * move left by this much. 0 in the Map room.
     */
    var headerRightInset = 0f

    /**
     * The full map's 72 px header band (zone, subzone, coordinates, "Ns old"). Home sets this false
     * while it hosts the full map (user 2026-09-29 15:08: "when they go full screen we need to get
     * rid of the ugly top bars and use the B glyph on the home button"), so the field starts at the
     * top; the Map room leaves it true. Without the band, a stale stream still says so, small, in the
     * field's top-left corner. No effect in [compact] mode, which never draws the band.
     */
    var showHeader = true
        set(v) { if (field != v) { field = v; invalidate() } }
    private var staleNote: String? = null      // headerless: the stream's age, drawn over the field
        set(v) { if (field != v) { field = v; postInvalidate() } }

    /**
     * Pixels the COMPACT map's own +/- pair ([compactZoomButtons], top right) is moved down. The full
     * map's buttons are at the bottom right since 2026-09-30 and use [buttonBottomInset] instead.
     */
    var buttonTopInset = 0f
        set(v) { if (field != v) { field = v; postInvalidate() } }

    /** called for a tap while [compact]; the host opens the full map */
    var onCompactTap: (() -> Unit)? = null

    /**
     * Zoom buttons on the COMPACT map (Home's minimap; user 2026-09-29 16:35: "I want to have the zoom
     * in and out buttons on the minimap - these buttons should directly overwrite the minimap zoom in
     * the settings"). They step Settings.minimapYd through Settings.ZOOM_STEPS_YD -- the very value the
     * Settings row shows -- so the two can never disagree. The host turns them on; a tap on a button
     * zooms and never opens the full map.
     */
    var compactZoomButtons = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private var cBtnIn = RectF()            // touch boxes, at least MIN_TOUCH_PX each way (48 dp)
    private var cBtnOut = RectF()
    private val cBtnDrawIn = RectF()        // the drawn buttons, centred in their boxes
    private val cBtnDrawOut = RectF()
    private var compactBtnDown = 0          // -1 / +1: the button a finger went down on, 0 none
    private val MIN_TOUCH_PX = 112f         // 48 dp on the Thor's 369 dpi screen is ~111 px
    // The full map's buttons sit at the BOTTOM RIGHT (user 2026-09-30, via tracking: "the + and - buttons should
    // be in the same positoins, at the bottom, move the filter button to the bottom right as well"; reverses the
    // 2026-09-29 "filter at the top left"): exactly where Home puts the small map's pair (HomeView ZOOM_BOX 112 /
    // ZOOM_DRAWN 104, 4 px from the edges) -- minus in the corner, plus above it, the filter left of minus. btnIn /
    // btnOut / btnFilter are the 112 px TOUCH boxes; these are the 104 px buttons drawn centred in them.
    private val ROOM_EDGE = 4f
    private val btnInDraw = RectF()
    private val btnOutDraw = RectF()
    private val btnFilterDraw = RectF()
    private fun centred(dst: RectF, box: RectF, size: Float) =
        dst.set(box.centerX() - size / 2f, box.centerY() - size / 2f, box.centerX() + size / 2f, box.centerY() + size / 2f)

    /** Pixels the full map's bottom-right buttons are lifted, for a host whose own control covers that corner. */
    var buttonBottomInset = 0f
        set(v) { if (field != v) { field = v; invalidate() } }
    // TWO WIDTHS since 2026-10-02 (the user: "we need to split the minimap default zoom toggle into an indoor and outdoor"):
    // Settings.minimapYd outdoors, Settings.minimapIndoorYd indoors (the map document's `indoors`), each its own Settings row;
    // the +/- step the one in use. (The old rule, min(minimapYd, indoorYd) indoors with a cap released by the buttons, is gone.)

    /** The width the small map shows now, in yards (Home greys its +/- at the ends with this). */
    fun minimapYdNow(): Int = compactYd()

    /** The width the small map shows now, in yards. */
    private fun compactYd(): Int =
        if (indoorSeen) Settings.minimapIndoorYd else Settings.minimapYd

    /**
     * One step of the minimap zoom: [dir] -1 = closer (fewer yards), +1 = wider. It steps from the width
     * on screen and WRITES Settings.minimapYd -- the value the Settings row shows (the user's ask).
     */
    fun stepMinimapZoom(dir: Int) {
        val next = Settings.stepYd(compactYd(), dir)
        if (indoorSeen) Settings.minimapIndoorYd = next else Settings.minimapYd = next
        invalidate()
    }

    // ---- HOME'S OPEN AND CLOSE, SMOOTH (the user, 2026-10-01: "when the map opens it seamlessly transitions to the top spot of
    // the quests list. On the flip side when the map closes I want that transition to go back the other way. Similarly I want
    // to make sure that the transition in map size and place is smooth"). Home grows / shrinks the map's slot with one animator
    // and calls [morph] from it every frame. While it runs, the FULL map's parts draw whichever way it goes:
    //  * the map itself glides: the scale in log space and the player's spot on a straight line (Home's px), from what was on
    //    screen when it began to the other mode's framing at the slot's FINAL size (the small map's yards, or the full map's own
    //    framing), so the art never jumps while the box grows; at the end the full map's camera is handed exactly that frame;
    //  * the full map's own parts (list, buttons, labels, controls line, numbered bubbles) fade in on the way up and out on the
    //    way down, the small map's dots and "?" handing over to the bubbles;
    //  * THE FOCUSED QUEST'S CARD flies between [card] (Home's module, Home's px) and the list's top spot, where it lives (the
    //    top spot always holds the focused quest: the user's answer, 2026-10-01). Home hides its own card while it flies; Home's
    //    view and the map's slot do not clip their children, so it can fly outside the map's box ([drawFlight]).
    // Touches wait until it ends.
    private var morphOn = false
    private var morphK = 0f
    private var morphOpening = true
    private val morphFrom = RectF()
    private val morphTo = RectF()
    private var morphCard: RectF? = null
    private var morphOk = false                    // the start's framing was known (else only the fades and the flight)
    private var morphP0x = 0f
    private var morphP0y = 0f
    private var morphS0 = 0f
    private var morphHints = false                 // closing: the controls line was showing when it began
    private var morphLastAt = 0L
    private val MORPH_STALE_MS = 700L              // no call for this long: ended (a host that stopped calling)
    private val morphMap = FloatArray(6)
    // what the last frame drew: the player's spot in HOME's px, the scale (px per map-x unit), the player in map space
    private var drawnPx = Float.NaN
    private var drawnPy = Float.NaN
    private var drawnS = 0f
    private var drawnMx = Double.NaN
    private var drawnMy = Double.NaN
    private var drawnHints = false
    private val flyLand = RectF()                  // the list's top spot as the list puts it (view px); empty: none
    private val flyTmp = RectF()

    /**
     * One frame of Home's open / close: [k] 0..1 along its animator (1 ends it), [from] / [to] the map slot's rects in Home's
     * px, [opening] small -> full, [card] Home's focused-quest card in Home's px (null: no focused quest, nothing flies).
     * Home calls it with 0 as its animator starts (right after it sets [compact]), from the update listener, and with 1 from
     * onAnimationEnd (a cancel too). A new direction or new rects start a new glide from what is on screen.
     */
    fun morph(k: Float, from: RectF, to: RectF, opening: Boolean, card: RectF?) {
        if (k >= 1f) { if (morphOn) morphEnd(); return }
        if (!morphOn || opening != morphOpening || from != morphFrom || to != morphTo) {
            morphHints = drawnHints
            morphOn = true
            morphOpening = opening
            morphFrom.set(from); morphTo.set(to)
            morphOk = !drawnPx.isNaN() && !drawnPy.isNaN() && drawnS > 0f
            morphP0x = drawnPx; morphP0y = drawnPy; morphS0 = drawnS
            filterOpen = false
            pmenu.close(); closePanel(); stepChoice.close()
            touchOwner = OWN_NONE
            if (opening) {
                // the list starts settled, the focused quest in its top spot
                listFirst = 0; listShow(shownFocus())
                rowPos.clear(); listScroll = Float.NaN; listGroundH = Float.NaN
                openTabs.clear(); rebuildItems()          // every opening starts with the Untracked tabs closed (the user, 2026-10-16)
            }
        }
        morphCard = card?.let { RectF(it) }
        morphK = k.coerceIn(0f, 1f)
        morphLastAt = android.os.SystemClock.elapsedRealtime()
        invalidate()
    }

    // UI Art's flight (the Home picker's proposal): the list's other cards fade in over the open's LAST 120 of 320 ms and out over
    // the close's FIRST 100 of 260 ms; on FastOutSlowIn (0.4, 0, 0.2, 1) those are k >= 0.894 opening and k <= 0.581 closing
    private val ROWS_IN_K = 0.894f
    private val ROWS_OUT_K = 0.581f
    private fun morphRowsAlpha(): Float = if (!morphOn) 1f
        else if (morphOpening) ((morphK - ROWS_IN_K) / (1f - ROWS_IN_K)).coerceIn(0f, 1f)
        else (1f - morphK / ROWS_OUT_K).coerceIn(0f, 1f)

    /** how much of the full map shows: 1 outside a glide; along it, k opening and 1 - k closing */
    private fun morphFull(): Float = if (!morphOn) 1f else if (morphOpening) morphK else 1f - morphK

    private fun morphEnd() {
        morphOn = false
        morphCard = null
        if (morphOpening) {
            // the full map's camera carries on from exactly the frame the glide ended on: no settling afterwards
            val m = map
            if (m != null && !drawnMx.isNaN() && !drawnMy.isNaN() && fullMapping(m, drawnMx, drawnMy, morphTo, morphMap)) {
                lastViewCx = morphMap[3]; lastViewCy = morphMap[4]
                autoCx = morphMap[3]; autoCy = morphMap[4]
                if (autoZoom) autoZoomCur = morphMap[5]
                camAncX = Float.NaN
                lastCamAt = 0L
            }
        }
        invalidate()
    }

    /** the view's top-left in its host's px (Home: the map slot's place; the view fills the slot) */
    private fun hostX(): Float = ((parent as? View)?.left ?: 0).toFloat() + this.left
    private fun hostY(): Float = ((parent as? View)?.top ?: 0).toFloat() + this.top

    /**
     * The SMALL map's framing in box [r] (host px): the player at its centre, the width showing [compactYd] yards.
     * [out]: player x, y (host px), scale (px per map-x unit).
     */
    private fun compactMapping(r: RectF, out: FloatArray): Boolean {
        val rc = rect ?: return false
        if (!rc.valid || r.width() <= 0f) return false
        val hx = (compactYd().toFloat() / 2f / rc.width.toFloat()).coerceIn(0.5f / ZOOM_MAX / 4f, 0.5f)
        out[0] = r.centerX(); out[1] = r.centerY() + compactDown(); out[2] = r.width() / (2f * hx)    // lower under the card
        return true
    }

    /**
     * The FULL map's framing in box [r] (host px), as onDraw would settle on it there: its own dynamic framing (computeFrame at
     * that size), else its zoom and centre (the player, or the pan); the list's strip shift; no header while Home hosts it.
     * [out]: player x, y (host px), scale, centre x, y (map space), zoom.
     */
    private fun fullMapping(m: JSONObject, px: Double, py: Double, r: RectF, out: FloatArray): Boolean {
        val rc = rect ?: return false
        if (!rc.valid || px.isNaN() || py.isNaN() || r.width() <= 0f || r.height() <= 0f) return false
        val hh = if (showHeader) 72f else 0f
        val fw = r.width(); val fh = r.height() - hh
        if (fh <= 0f) return false
        var zT: Float; var cxT: Float; var cyT: Float
        var fr: FloatArray? = null
        if (autoZoom && followPlayer && recentreFrom == null) {
            val keepW = lastFieldW; val keepH = lastFieldH; val keepT = lastTrackPx
            lastFieldW = fw; lastFieldH = fh
            lastTrackPx = if (showTracker && items.isNotEmpty()) min(TRACKER_W, fw * 0.34f) + BTN_GAP else 0f
            fr = computeFrame(m, px, py)
            lastFieldW = keepW; lastFieldH = keepH; lastTrackPx = keepT
        }
        if (fr != null) { zT = fr[2].coerceIn(1f, ZOOM_MAX); cxT = fr[0]; cyT = fr[1] }
        else {
            zT = if (!zoomEase.isNaN()) zoomEase else zoom
            cxT = if (followPlayer) px.toFloat() else panX
            cyT = if (followPlayer) py.toFloat() else panY
        }
        val zoneView = zT <= 1.001f
        if (zoneView) { cxT = 0.5f; cyT = 0.5f }
        val hx = 0.5f / zT
        val hy = hx * rc.width.toFloat() / rc.height.toFloat() * (fh / fw)
        val tp = if (showTracker && items.isNotEmpty() && !zoneView) min(TRACKER_W, fw * 0.34f) + BTN_GAP else 0f
        val cxV = cxT - (tp / 2f) / fw * (2f * hx)
        out[0] = r.left + (px.toFloat() - (cxV - hx)) / (2f * hx) * fw
        out[1] = r.top + hh + (py.toFloat() - (cyT - hy)) / (2f * hy) * fh
        out[2] = fw / (2f * hx)
        out[3] = cxT; out[4] = cyT; out[5] = zT
        return true
    }

    /** an objective's gold dot in its dark rim, at [alpha] (the small map's mark; Home's open hands it over to the bubble) */
    /** a dungeon / raid entrance: a dark disc, a gold rim, a violet swirl (the portal); its name below once zoomed in */
    private fun drawDungeon(c: Canvas, x: Float, y: Float, name: String) {
        pFill.color = Color.argb(220, 16, 10, 24); c.drawCircle(x, y, 17f, pFill)
        pFill.color = Color.argb(255, 150, 90, 230); c.drawCircle(x, y, 10f, pFill)
        pFill.color = Color.argb(255, 230, 200, 255); c.drawCircle(x, y, 4f, pFill)
        pRing.color = cGold; c.drawCircle(x, y, 17f, pRing)
        if (zoom >= 2.5f && name.isNotEmpty()) {
            val lp = UiKit.bodyPaint(20f, Color.rgb(220, 200, 255)).apply { textAlign = Paint.Align.CENTER; setShadowLayer(3f, 0f, 0f, Color.BLACK) }
            c.drawText(Tr.t(name), x, y + 40f, lp)
        }
    }

    private fun objDot(c: Canvas, x: Float, y: Float, alpha: Float) {
        val a = alpha.coerceIn(0f, 1f)
        pFill.color = Color.argb((170 * a).toInt(), 0, 0, 0)
        c.drawCircle(x, y, OBJ_DOT_R + OBJ_RIM_PX, pFill)
        pFill.color = cGold
        pFill.alpha = (255 * a).toInt()
        c.drawCircle(x, y, OBJ_DOT_R, pFill)
        pFill.alpha = 255
    }

    private var compactDown = false
    private var compactCheckedAt = 0L
    private var compactForcedNow = false
    private fun compactForced(): Boolean {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - compactCheckedAt > 1000L) {
            compactCheckedAt = now
            compactForcedNow = android.util.Log.isLoggable("WCCOMPACT", android.util.Log.DEBUG)
        }
        return compactForcedNow
    }
    private var compactDownX = 0f
    private var compactDownY = 0f
    private val compactSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop.toFloat()

    private val OWN_NONE = 0
    private val OWN_LIST = 1
    private val OWN_CONTROL = 2
    private var touchOwner = OWN_NONE
    private var listDownY = 0f
    private var listDragY = 0f
    private var listMoved = false
    private val LIST_DRAG_ROW = 70f

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (morphOn) return true                 // Home's open / close is running: touches wait until it lands
        if (compact) {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    compactBtnDown = when {
                        compactZoomButtons && cBtnIn.contains(e.x, e.y) -> -1
                        compactZoomButtons && cBtnOut.contains(e.x, e.y) -> 1
                        else -> 0
                    }
                    compactDown = compactBtnDown == 0; compactDownX = e.x; compactDownY = e.y
                    // a press on a button is the touch that brings the faded buttons back (user 17:00:
                    // "make sure it fades like normal"); a tap elsewhere opens the full map instead
                    if (compactBtnDown != 0) { lastTouchAt = System.currentTimeMillis(); postInvalidate() }
                }
                MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_CANCEL -> { compactDown = false; compactBtnDown = 0 }
                MotionEvent.ACTION_UP -> {
                    if (compactBtnDown != 0) {
                        // on the finger's release, like every other tap in the app, and only if it
                        // is still on the button it went down on
                        val r = if (compactBtnDown < 0) cBtnIn else cBtnOut
                        if (isShown && r.contains(e.x, e.y)) stepMinimapZoom(compactBtnDown)
                        compactBtnDown = 0
                    } else {
                        val tap = compactDown && isShown &&
                            hypot(e.x - compactDownX, e.y - compactDownY) < compactSlop
                        compactDown = false
                        if (tap) onCompactTap?.invoke()
                    }
                }
            }
            return true
        }
        // any touch wakes the controls back to full opacity
        lastTouchAt = System.currentTimeMillis()
        postInvalidate()
        // A TOUCH THAT LANDS ON A CONTROL IS THE CONTROL'S, from the landing to the lift (the user: "When selecting quests in
        // the map I keep accidentally moiving it, because my touches go through it"). Its moves and its lift never reach the
        // pan and zoom detectors. On the quest list a drag scrolls the list and a clean tap selects (on the lift).
        if (touchOwner != OWN_NONE && e.actionMasked != MotionEvent.ACTION_DOWN) {
            when (e.actionMasked) {
                MotionEvent.ACTION_MOVE -> if (touchOwner == OWN_LIST) {
                    val dy = e.y - listDownY
                    if (abs(dy) > compactSlop) listMoved = true
                    // a row's worth of drag scrolls one quest; finger up = the list moves up (later quests)
                    val steps = ((listDragY - e.y) / LIST_DRAG_ROW).toInt()
                    if (steps != 0) {
                        listFirst = (listFirst + steps).coerceIn(0, listMaxFirst.coerceAtLeast(0))
                        listDragY -= steps * LIST_DRAG_ROW
                        invalidate()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    if (touchOwner == OWN_LIST && !listMoved)
                        trackerHits.firstOrNull { it.first.contains(e.x, e.y) }?.let { (_, item) ->
                            // pm3: a long press on the light blue row is its Y (the Next / Previous step choice), as in the Map room
                            if (item is MapList.Item.Polestar && e.eventTime - e.downTime >= LONG_PRESS_MS && stepChoice.can()) {
                                cursor.touched(MapList.POLESTAR, listKeys()); openSteps(); invalidate()
                            } else if (item is MapList.Item.Pin && e.eventTime - e.downTime >= LONG_PRESS_MS) pinClear()   // its X
                            else if (item is MapList.Item.Recipe && e.eventTime - e.downTime >= LONG_PRESS_MS) recipeUntrack(item.id)   // its X
                            else if (item is MapList.Item.Guide && e.eventTime - e.downTime >= LONG_PRESS_MS) guideUntrack()         // its X
                            else touchItem(item)
                        }
                    touchOwner = OWN_NONE
                }
                MotionEvent.ACTION_CANCEL -> touchOwner = OWN_NONE
            }
            return true
        }
        if (e.action == MotionEvent.ACTION_DOWN) {
            touchOwner = OWN_NONE
            if (stepChoice.open) {
                // pm3: the step choice: a row presses it (and it closes), anywhere else closes it
                stepChoice.touch(e.x, e.y)
                touchOwner = OWN_CONTROL
                syncB(); postInvalidate(); return true
            }
            if (panelId != 0 && !pmenu.open) {
                // the quest panel: its buttons act, the rest of it does nothing, outside it closes
                val hit = panelHits.firstOrNull { it.first.contains(e.x, e.y) }
                if (hit != null) panelAct(hit.second)
                else if (!panelBox.contains(e.x, e.y)) closePanel()
                touchOwner = OWN_CONTROL
                syncB(); postInvalidate(); return true
            }
            if (pmenu.open) {
                // the player menu: a row chooses it, anywhere else closes it (and does nothing else)
                val hit = pmenuHits.firstOrNull { it.first.contains(e.x, e.y) }
                if (hit != null) pmenuDid(pmenu.touch(hit.second))
                else if (!pmenuBox.contains(e.x, e.y)) { pmenu.close(); syncB() }
                touchOwner = OWN_CONTROL
                postInvalidate(); return true
            }
            if (filterOpen) {
                // A pop-out panel, not a row of chips: the user's standing rule for these
                // companions is icons and pop-outs over words, and no per-row buttons.
                for ((bit, box) in filterHits) if (box.contains(e.x, e.y)) {
                    if (bit <= FILTER_TAB0) { filterTab = FILTER_TAB0 - bit; postInvalidate(); return true }
                    if (bit <= FILTER_LAYER0 && bit > FILTER_TAB0) {
                        layers.toggle(QuestLayers.Layer.values()[FILTER_LAYER0 - bit]); postInvalidate(); return true
                    }
                    when (bit) {
                        FILTER_RARES -> showRares = !showRares
                        FILTER_SPARKLES -> setProbeOption(PROBE_SPARKLES)
                        else -> { mask = mask xor bit; recomputeSeed() }
                    }
                    runCatching { filterPrefs.edit().putInt("mask", mask).putBoolean("rares", showRares).apply() }
                    postInvalidate(); return true
                }
                // beside the rows but inside the panel: nothing. Outside the panel: it closes
                if (!filterBox.contains(e.x, e.y)) { filterOpen = false; syncB() }
                touchOwner = OWN_CONTROL
                postInvalidate(); return true
            }
            // the quest list (its whole panel, gaps included): the list's gesture
            if (!trackerRect.isEmpty && trackerRect.contains(e.x, e.y)) {
                touchOwner = OWN_LIST; listDownY = e.y; listDragY = e.y; listMoved = false
                return true
            }
            when {
                // + / - take the wheel exactly as a pinch does (autoZoom off; double-tap gives it back).
                // They used to leave the auto-framer on, which put its own zoom back within a second, so
                // the buttons seemed to do nothing while the label said "auto" (seen on UI Art's emulator)
                !hostZoomHidden && btnIn.contains(e.x, e.y) -> { touchOwner = OWN_CONTROL; autoZoom = false; zoomEase = Float.NaN; focusRestoreZoom = Float.NaN; zoom = (zoom * 1.6f).coerceAtMost(ZOOM_MAX); autoZoomCur = zoom; postInvalidate(); return true }
                !hostZoomHidden && btnOut.contains(e.x, e.y) -> { touchOwner = OWN_CONTROL; autoZoom = false; zoomEase = Float.NaN; focusRestoreZoom = Float.NaN; zoom = (zoom / 1.6f).coerceAtLeast(zoomFloor); autoZoomCur = zoom; postInvalidate(); return true }
                btnFilter.contains(e.x, e.y) -> { touchOwner = OWN_CONTROL; filterOpen = true; syncB(); postInvalidate(); return true }
                spine.indexOfFirst { it.contains(e.x, e.y) } >= 0 -> {
                    // Tap a slab to PIN that storey; tap the pinned one again to hand control
                    // back to the tracker. For a view control the selection is the action, so
                    // a second confirming step would be ceremony.
                    val i = spine.indexOfFirst { it.contains(e.x, e.y) }
                    val here = map?.let { placeHere(it) }
                    val lvl = (here?.levels?.size ?: 0) - 1 - i     // the spine is drawn top-down
                    // (issue 741: a pick left from the last room is none here, so it never turns this tap into "off"; no such floor: a slab
                    // of the room just left, still on screen)
                    if (here != null && lvl >= 0) {
                        if (pinnedHere(here) == lvl) unpin("its slab again")
                        else {
                            pinnedLevel = lvl; pinnedIn = here.fid
                            android.util.Log.i("WCMAP", "map: floor ${lvl + 1} of ${here.levels.size} picked by hand (${here.fid})")
                        }
                    }
                    lastTouchAt = System.currentTimeMillis()
                    touchOwner = OWN_CONTROL
                    postInvalidate(); return true
                }
            }
            // the map's own field (Home's module: the map controls page, the user 2026-11-17: "tapping in the map area should also change
            // it to the map controls"); the touch goes on as before (a pan, a pinch, a bubble's focus). A touch on an untracked quest's
            // disc waits: its tap shows the quest in the list (the Quests page), a pan from it is the field's after all (onScroll)
            fieldTouchHeld = untrackedUnder(e.x, e.y)
            if (!fieldTouchHeld) onFieldTouch?.invoke()
        }
        scaleDetector.onTouchEvent(e)
        tapDetector.onTouchEvent(e)
        return true
    }

    /**
     * Re-derive the seed pins for the current zone, and with them everything the service layer
     * draws (deriveServiceLayer). Cheap enough to call on any map update: it is one bounding-box
     * test and two multiplies per bundled row, over at most 1,560 rows, plus two passes over svc.
     */
    private fun recomputeSeed() {
        loadSeen()
        harvestedEntries(svcE)
        zoneEntries.clear()
        zoneRows()?.let { rows -> for (p in rows) if (p.entry > 0) zoneEntries.add(p.entry) }
        seed = seedPins()
        deriveServiceLayer()
    }

    private fun seedPins(): List<PoiStore.Pin> {
        val m = map
        val r = rect
        val all = zoneRows()
        if (m == null || all == null || r == null) return emptyList()
        // The addon's own round-trip test failed, so this zone's rect does not agree with the
        // client's map position: every bundled pin would be displaced by the same wrong transform.
        // Draw nothing. A pin that is confidently in the wrong place is worse than an empty map,
        // and the note below says which check failed.
        m.optJSONObject("chk")?.let { if (it.optInt("ok", 1) == 0) return emptyList() }
        // Prefer the world position the addon reported. Failing that, invert the player's
        // normalised position through the rect -- exact, and it means a cheap position-only
        // update keeps the yard distances live without sending anything extra.
        var wx = if (m.has("wx")) m.optDouble("wx") else Double.NaN
        var wy = if (m.has("wy")) m.optDouble("wy") else Double.NaN
        if (wx.isNaN() || wy.isNaN()) {
            val nx = m.optDouble("x", Double.NaN); val ny = m.optDouble("y", Double.NaN)
            if (!nx.isNaN() && !ny.isNaN()) {
                wx = r.top - ny * r.height
                wy = r.left - nx * r.width
            }
        }
        return PoiStore.pinsFor(all, r, mask,
            if (wx.isNaN()) null else wx, if (wy.isNaN()) null else wy, svcE,
            zoneMatch?.nested ?: emptySet())
    }

    /** creature entry ids the player has met AT the bundle's spot (svc rows' `e`), into [out] */
    private fun harvestedEntries(out: HashSet<Int>) {
        out.clear()
        val a = map?.optJSONArray("svc") ?: return
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { if (it.has("e")) out.add(it.optInt("e")) }
    }

    // ---- THE SERVICE LAYER, WORKED OUT WHEN ITS DATA CHANGES. Everything onDraw needs from
    // map.svc and the seed is derived here, into fields reused from one call to the next.
    // recomputeSeed is the one door: update(), updatePos(), the filter and the continent load
    // all come through it. (adoptRect also empties the seed on a continent change, but its only
    // caller is update(), which calls recomputeSeed right after it in the same UI-thread call, so
    // no frame ever sees the derived fields out of step.) onDraw runs at up
    // to 60 Hz while the trail animates, and there it now only projects and draws: no JSON
    // reads, no set lookups and no boxed Integer per pin.
    // ---- PIN KINDS (NpcKind). Every service pin has a KEY naming UI Art's cut-out picture
    // ui/kit/mm_<key>.png (the user, 2026-09-29: every icon a cut-out, the game's own minimap icon
    // for the kind, class and profession trainers by class and profession, vendors by what they
    // sell). Keys are registered once and handled as small ints, so the declutter grid and the draw
    // loop never touch a string per frame. Until UiKit has the picture on the device, the old strip
    // cell for that key stands in (pinFallback).
    private val KIND_MAX = 96
    private val kindKeys = ArrayList<String>()
    private val kindNames = ArrayList<String>()        // "mm_" + key, built once per key
    private val kindIdx = HashMap<String, Int>()
    // regex once per KIND of NPC (issue 612: kept under the Poi object it grew with every position update; PoiKindMemo)
    private val kindMemo = PoiKindMemo { flags, title -> kindOf(NpcIcons.icon(NpcKind.key(flags, title), flags)) }
    private fun kindOf(key: String): Int {
        kindIdx[key]?.let { return it }
        if (kindKeys.size >= KIND_MAX) return kindOf("generic").coerceAtMost(KIND_MAX - 1)
        kindKeys.add(key); kindNames.add("mm_$key")
        val i = kindKeys.size - 1
        kindIdx[key] = i
        return i
    }
    private fun kindOfPoi(p: PoiStore.Poi): Int = kindMemo.of(p)

    /** the old strip's cell for a key (NpcIcons'): what a pin looks like until the NPC icons are harvested */
    private fun pinFallback(key: String): Int = when {
        key == "mailbox" -> Ic.MAILBOX
        key == "banker" -> Ic.BANKER
        key == "auctioneer" -> Ic.AUCTIONEER
        key == "flightmaster" -> Ic.FLIGHT
        key == "innkeeper" -> Ic.INNKEEPER
        key == "trainer" || key.startsWith("class_") -> Ic.TRAINER_CLASS
        key == "profession" || key.startsWith("prof_") -> Ic.TRAINER_PROF
        key == "stablemaster" -> Ic.STABLE
        key == "repair" -> Ic.REPAIR
        key == "anvil" -> Ic.ANVIL
        key == "guild" -> Ic.TABARD
        key == "reagents" -> Ic.REAGENT
        key == "food" -> Ic.FOOD
        key == "ammo" -> Ic.AMMO
        key == "poisons" -> Ic.POISON
        key == "forge" -> Ic.FORGE
        key == "vendor" -> Ic.VENDOR
        else -> Ic.GENERIC
    }

    /** Draw pin kind [k] centred on ([cx], [cy]) at [box] px: the harvested NPC icon (NpcSheet, the user's 2026-10-12 icons), else
     *  the old strip cell */
    private fun drawPin(c: Canvas, k: Int, cx: Float, cy: Float, box: Float = SVC_ICON_PX) {
        val key = kindKeys[k]
        if (!NpcSheet.draw(c, key, cx, cy, box, pArt, this)) drawIcon(c, pinFallback(key), cx, cy, box)
    }

    private val seedTitle = HashMap<Int, String>()     // bundled subtitle per entry (an `mv` row's)
    private var seedKind = IntArray(16)                // the pin kind of seedDraw[i]
    private val svcE = HashSet<Int>()              // entries met AT the bundle's spot (`e`)
    private val seedSpawns = HashMap<Int, Int>()   // bundled spawns per entry on this map
    private val movedE = HashSet<Int>()            // seed pins hidden by `mv` (rules below)
    private val seedDraw = ArrayList<PoiStore.Pin>()  // seed pins to draw, in claim order
    private var svcN = 0                           // svc rows to draw, as x, y, icon
    private var svcX = DoubleArray(16)
    private var svcY = DoubleArray(16)
    private var svcIc = IntArray(16)

    /**
     * Fill the fields above from [seed], map.svc and the filter [mask].
     *
     * SVC ROWS TO DRAW: the harvested services the bundle does not already draw -- a Forever-only
     * NPC, or one met away from its bundled spot. A row passes the filter, is not a seed pin
     * itself (`e` naming one of this map's seed pins, which draws it) and has a usable x, y.
     *
     * SEED PINS TO DRAW, in claim order: the pins the player has confirmed, then the guesses,
     * each nearest-first as pinsFor sorted them. onDraw says why that order matters.
     *
     * MOVED NPCs (`mv`). A harvested NPC met ELSEWHERE than the bundle says (a wanderer: Kira
     * Songshine is 468 yd from her bundled spot) arrives as an svc row where she was met, carrying
     * `mv` = her creature entry. With every pin looking the same, the bundle's stale copy would
     * read as a second NPC, so that seed pin is skipped -- but only where skipping it can never
     * hide the NPC, or a different spawn of her, completely:
     *   (a) the mv row is one this view actually draws: it passes the filter and has a valid
     *       x, y (the same tests as SVC ROWS TO DRAW). A filtered-out or position-less row puts
     *       nothing on the map, and hiding the seed pin too would leave the NPC nowhere.
     *   (b) a CONFIRMED seed pin is never skipped: its entry is also some row's `e`, so the
     *       player has met this NPC at the bundle's spot as well, and that spot is real.
     *   (c) only an entry with exactly ONE bundled spawn on this map is skipped. With several (a
     *       patrol, the same creature placed in two towns) `mv` cannot say which spawn the
     *       player met away from home, so every spawn keeps its pin.
     * (`e` keeps its meaning: that seed pin IS the harvested one, and it is drawn once, as a pin.)
     */
    private val metNew = ArrayList<ReplacedTrainers.Met>()   // met class trainers the old data lacks (see ReplacedTrainers)
    private val metIds = HashSet<Int>()                      // the creature ids of the opened (harvested) NPCs on this map

    private fun deriveServiceLayer() {
        NpcKind.init(context)
        seedSpawns.clear()
        seedTitle.clear()
        for (p in seed) {
            seedSpawns[p.poi.entry] = (seedSpawns[p.poi.entry] ?: 0) + 1
            if (p.poi.title.isNotEmpty()) seedTitle[p.poi.entry] = p.poi.title
        }
        svcN = 0
        movedE.clear()
        metNew.clear()
        metIds.clear()
        map?.optJSONArray("svc")?.let { a ->
            for (i in 0 until a.length()) {
                val s = a.optJSONObject(i) ?: continue
                val f = s.optInt("f")
                // a met CLASS trainer the old data lacks (neither "e" nor "mv"): it replaces the old ones nearby (ReplacedTrainers)
                if (f and PoiStore.TRAINER_CLASS != 0 && !s.has("e") && !s.has("mv")) {
                    val mx = s.optDouble("x", Double.NaN); val my = s.optDouble("y", Double.NaN)
                    if (!mx.isNaN() && !my.isNaN()) metNew.add(ReplacedTrainers.Met(mx, my, if (s.has("n")) s.optString("n") else null))
                }
                if (s.has("i")) metIds.add(s.optInt("i"))       // an opened NPC: its own row draws it, its QuestieDB row does not
                if (f and mask == 0) continue
                if (s.has("e") && seedSpawns.containsKey(s.optInt("e"))) continue
                val nx = s.optDouble("x", Double.NaN); val ny = s.optDouble("y", Double.NaN)
                if (nx.isNaN() || ny.isNaN()) continue
                if (svcN == svcX.size) {
                    svcX = svcX.copyOf(svcN * 2); svcY = svcY.copyOf(svcN * 2)
                    svcIc = svcIc.copyOf(svcN * 2)
                }
                // a Forever-only NPC has no subtitle; one met away from home (`mv`) has its
                // bundled one
                // what it is: QuestieDB's row for this creature when there is one (its subtitle, its full roles), else its own
                val id = if (s.has("i")) s.optInt("i") else (if (s.has("mv")) s.optInt("mv") else 0)
                val db = if (id != 0) seed.firstOrNull { it.poi.entry == id }?.poi else null
                val sub = db?.title ?: (if (s.has("mv")) seedTitle[s.optInt("mv")] else null)
                val ff = f or (db?.flags ?: 0)
                svcX[svcN] = nx; svcY[svcN] = ny; svcIc[svcN] = kindOf(NpcIcons.icon(NpcKind.key(ff, sub), ff)); svcN++
                // (a): only a row that got this far is drawn, so only it may hide a seed pin
                if (s.has("mv")) {
                    val e = s.optInt("mv")
                    if (e !in svcE && seedSpawns[e] == 1) movedE.add(e)      // (b), (c)
                }
            }
        }
        seedDraw.clear()
        // ONLY NPCs ACTUALLY SEEN (the user, 2026-10-12: the pins were ghosts, "the icon is on the minimap but nothing is in the
        // game"): a QuestieDB row is drawn only for an NPC DS Forever has seen in the game (SeenNpcs: the soft target, a minimap dot;
        // an opened one is its harvested row above), at QuestieDB's spot when the sighting is near it, else where it was seen.
        // Never a database-only NPC, in any zone, capitals included (the old capital lean folds into this).
        val r = rect
        val ax = if (r != null && r.valid) r.width else 1.0; val ay = if (r != null && r.valid) r.height else 1.0
        val mid = map?.optInt("mapID", Int.MIN_VALUE) ?: Int.MIN_VALUE
        for (p in seed) {
            if (p.poi.entry in metIds) continue
            val s = SeenNpcs.get(mid, p.poi.entry) ?: continue
            val at = SeenNpcs.spot(p.nx, p.ny, s, ax, ay)
            seedDraw.add(if (at[0] == p.nx && at[1] == p.ny) p else PoiStore.Pin(p.poi, at[0], at[1], p.dist, true))
        }
        if (seedKind.size < seedDraw.size) seedKind = IntArray(seedDraw.size * 2)
        for (i in 0 until seedDraw.size) seedKind[i] = kindOfPoi(seedDraw[i].poi)
    }

    // ---- THE DECLUTTER GRID: one flag per (icon kind, SVC_CELL_PX screen cell) over the field
    // and the margin onField allows around it. A flat array cleared once a frame instead of a
    // HashSet<Long> built every frame, so a claim neither allocates nor boxes.
    private var claimGrid = BooleanArray(0)
    private var claimCols = 1
    private var claimRows = 1
    private var claimX0 = 0f
    private var claimY0 = 0f

    /** Empty the grid for a frame whose claimable area starts at ([x0], [y0]) and is [w] x [h] px. */
    private fun resetClaims(x0: Float, y0: Float, w: Float, h: Float) {
        claimX0 = x0; claimY0 = y0
        claimCols = (w / SVC_CELL_PX).toInt() + 1
        claimRows = (h / SVC_CELL_PX).toInt() + 1
        val n = KIND_MAX * claimCols * claimRows
        if (claimGrid.size < n) claimGrid = BooleanArray(n)
        else java.util.Arrays.fill(claimGrid, 0, n, false)
    }

    /** Take the cell under ([x], [y]) for icon kind [idx]; false when that kind already holds it. */
    private fun claim(idx: Int, x: Float, y: Float): Boolean {
        if (idx < 0 || idx >= KIND_MAX) return true
        val col = ((x - claimX0) / SVC_CELL_PX).toInt().coerceIn(0, claimCols - 1)
        val row = ((y - claimY0) / SVC_CELL_PX).toInt().coerceIn(0, claimRows - 1)
        val k = (idx * claimRows + row) * claimCols + col
        if (claimGrid[k]) return false
        claimGrid[k] = true
        return true
    }

    /**
     * Pick up the zone rect and load the right continent file.
     *
     * The rect comes from the addon, which read it out of the LIVE client, so it is right for
     * whatever map art this build ships. The name-matched fallback exists only so the layer is
     * not blank on the very first frame after a zone change, and it is drawn with a warning
     * because it is a 3.3.5a rect being trusted for a modern client's map.
     */
    private var rectSaid = ""          // the last WCMAP "rect:" line (printed only when it changes)
    private fun adoptRect(m: JSONObject) {
        val fromClient = PoiStore.Rect.fromJson(m.optJSONObject("rect"))
        // fix/map-rect: no rect from the add-on (build 1585: "no world rect" on uiMap 1437) -> the art harvest's rect for this map
        // (WorldMapModel, its index.json files read off the UI thread at the host's start; a map lookup here, no file read)
        val mapId = m.optInt("mapID", 0)
        val harvested = if (mapId > 0) runCatching { worldOf?.invoke(mapId) }.getOrNull() else null
        val pick = PoiStore.pickRect(fromClient, harvested)
        val r = pick.rect
        val rectLine = "rect: from ${pick.src} map=$mapId c=${r?.continent ?: "-"} has=${if (harvested?.valid == true) "harvest" else "no harvest"}"
        if (rectLine != rectSaid) { rectSaid = rectLine; android.util.Log.i("WCMAP", rectLine) }
        val changed = r?.continent != rect?.continent ||
                r?.top != rect?.top || r?.left != rect?.left
        rect = r
        zoneMatch = r?.let { PoiStore.identify(context, it) }
        val chk = m.optJSONObject("chk")
        seedNote = when {
            chk != null && chk.optInt("ok", 1) == 0 ->
                "coord check FAILED (${chk.optString("why", "")} ${chk.optInt("e", -1)}yd)"
            r == null -> "no zone rect - service layer off"
            !r.fromClient -> "harvest rect - addon sent none"
            zoneMatch == null -> "rect off the baked continents"
            // The one link that could not be verified off the device. If it ever reads "re-cut",
            // the client's map art no longer matches the 3.3.5a rects and every bundled pin is
            // displaced -- say so instead of drawing a confidently wrong map.
            !zoneMatch!!.exact -> "map art re-cut - pins may be off"
            else -> ""
        }
        if (r != null && r.continent != continentId) {
            continentId = r.continent
            continentList = null
            seed = emptyList()
            val want = r.continent
            Thread {
                val l = PoiStore.forContinent(context, want)
                post {
                    if (continentId == want) {
                        continentList = l
                        if (l == null) seedNote = PoiStore.note
                        recomputeSeed(); deriveMarkers(map); invalidate()
                    }
                }
            }.start()
        } else if (changed) recomputeSeed()
    }

    // Buttons are sized for a THUMB on a 369 dpi panel, not for a mouse. At the old 56 px they
    // were 3.9 mm across and the user could not reliably hit them; BTN_SIZE is ~7 mm, which is
    // the usual minimum for a touch target, and they are drawn over a dark scrim so they stay
    // findable against bright parchment.
    private val BTN_SIZE = 104f
    private val BTN_GAP = 14f

    private fun fade(color: Int, a: Float) =
        Color.argb((Color.alpha(color) * a).toInt().coerceIn(0, 255),
                   Color.red(color), Color.green(color), Color.blue(color))

    /**
     * The floor spine: one slab per storey, highest at the top, with a dot showing where the
     * tracker thinks you are. A connector is drawn between two slabs only where a staircase
     * actually joins them, so "there is no way up from here" is visible rather than implied.
     *
     * The dot goes HOLLOW when the app is running on dead reckoning rather than on evidence,
     * and sits between two slabs while you are on the stairs. That is the whole uncertainty
     * UI: no text, no dialog, it just stops looking certain.
     */
    private val SPINE_H = 34f
    private val SPINE_GAP = 12f

    private fun drawSpine(c: Canvas, p: Place, yTop: Float, x0: Float) {
        spine.clear()
        val a = 1f                              // the Map room's controls no longer fade (user 17:30)
        val n = p.levels.size
        val w = BTN_SIZE
        val h = SPINE_H
        val gap = SPINE_GAP
        val bl = floorBlend(p)
        val lo = bl[0].toInt(); val hi = bl[1].toInt(); val u = bl[2]
        val pick = pinnedHere(p)
        val unsure = floorUnsure()

        for (i in 0 until n) {
            val lvl = n - 1 - i                       // drawn top-down, highest storey first
            val r = RectF(x0, yTop + i * (h + gap), x0 + w, yTop + i * (h + gap) + h)
            spine.add(r)
            val on = lvl == lo || (u > 0f && lvl == hi)
            pFill.color = fade(if (on) Color.argb(235, 46, 36, 17)
                               else Color.argb(200, 22, 18, 12), a)
            c.drawRoundRect(r, 8f, 8f, pFill)
            val st = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = if (on) 3f else 2f
                color = fade(if (lvl == pick) cGold
                             else if (on) cGold else Color.parseColor("#6A5428"), a)
            }
            c.drawRoundRect(r, 8f, 8f, st)
            // a connector wherever a staircase joins this storey to the one below it
            if (lvl > 0 && joined(p, lvl - 1, lvl)) {
                val lp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    strokeWidth = 3f; color = fade(cBronze, a * 0.8f)
                }
                c.drawLine(r.centerX(), r.bottom, r.centerX(), r.bottom + gap, lp)
            }
        }
        if (lo < 0) return
        // the dot rides between the two slabs while you climb, so it physically walks the spine
        val iLo = n - 1 - lo
        val iHi = n - 1 - hi
        val yLo = yTop + iLo * (h + gap) + h / 2f
        val yHi = yTop + iHi * (h + gap) + h / 2f
        val cy = yLo + (yHi - yLo) * u
        val dp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fade(cPlayer, a)
            style = if (unsure) Paint.Style.STROKE else Paint.Style.FILL
            strokeWidth = 3f
        }
        c.drawCircle(x0 + 14f, cy, 7f, dp)
    }

    /** Is there a baked staircase linking these two storeys? (Place.stairs: parsed with the placements, off the UI thread) */
    private fun joined(p: Place, a: Int, b: Int): Boolean =
        InteriorStairs.joined(p.stairs, p.levels[a].zlo, p.levels[a].zhi, p.levels[b].zlo, p.levels[b].zhi)

    private fun drawButton(c: Canvas, r: RectF, glyph: String, active: Boolean, a: Float = buttonAlpha()) {
        // the game's own tracker buttons; a button that can do nothing now is drawn fainter
        val what = when (glyph) { "+" -> "plus"; "-" -> "minus"; else -> "filter" }
        if (UiKit.trackerButton(c, what, r.centerX(), r.centerY(), r.width(),
                alpha = (255 * a * (if (active) 1f else 0.4f)).toInt())) return
        pFill.color = fade(if (active) Color.argb(235, 46, 36, 17) else Color.argb(220, 22, 18, 12), a)
        c.drawRoundRect(r, 12f, 12f, pFill)
        val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f
            color = fade(if (active) cGold else Color.parseColor("#6A5428"), a)
        }
        c.drawRoundRect(r, 12f, 12f, p)
        val t = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 52f; textAlign = Paint.Align.CENTER
            color = fade(if (active) cGold else cDim, a)
        }
        c.drawText(Tr.t(glyph), r.centerX(), r.centerY() + 19f, t)
    }

    private val cGold = Color.parseColor("#FFD100")
    private val cBronze: Int get() = Theme.bronze          // the theme's (2026-11-12); Classic #C8AA6E
    private val cDim: Int get() = Theme.dim          // the theme's (2026-11-12); Classic #8F8168
    private val cInk: Int get() = Theme.ink          // the theme's (2026-11-12); Classic #0E0B08
    private val cField: Int get() = Theme.field          // the theme's (2026-11-12); Classic #141009
    private val cPanel: Int get() = Theme.panel          // the theme's (2026-11-12); Classic #17120C
    private val cPlayer = Color.parseColor("#AAD372")
    private val cFlight = Color.parseColor("#7FC4E8")
    private val cText: Int get() = Theme.text          // the theme's (2026-11-12); Classic #E8DCC0

    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 3f; color = cBronze
    }
    private val pGrid = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 1f; color = Color.argb(34, 200, 170, 110)
    }
    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLabel = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 25f; color = cText }
    private val pDist = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 21f; color = cDim }
    private val pTitle = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 34f; color = cGold; isFakeBoldText = true
    }
    private val pSmall = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 21f; color = cDim }
    private val pHalo = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 25f; color = cInk; style = Paint.Style.STROKE; strokeWidth = 5f
    }

    // ---- small paints from the service layer's labelled days. The pins no longer use them (they
    // are bare icons now); pSeed strokes the objective blob's rim and the filter's swatches, and
    // pLabelS sets the filter's text.
    private val cSeedText = Color.parseColor("#9C8F78")
    private val pSeed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2f
    }
    private val pLabelS = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 20f }
    private val pHaloS = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textSize = 20f; style = Paint.Style.STROKE; strokeWidth = 4.5f
    }

    // ---- OFFICIAL MAP ICONS ------------------------------------------------------------
    // A strip of 22 64px cells built by tools/icons/poi_icons.py out of WoW's own art:
    // Interface\Minimap\ObjectIcons.blp (the 8x8 sheet the game itself puts on the minimap and
    // world map) plus a few named Interface\Icons entries for roles that sheet has no
    // unambiguous cell for. A vendor is therefore the same stack of coins the player already
    // reads without thinking, instead of a coloured dot that needed a name beside it.
    // The strip is harvested from the game's files on the device (MapHarvestSteps.POI_ICONS, before Play), not in the APK: read once
    // it is there (a map drawn before it exists tries again on the next draw)
    // (decoded off the UI thread, asked for at most every 3 s; the map redraws when it lands)
    private var iconSheetMemo: Bitmap? = null
    private var iconSheetAsked = 0L
    private val iconSheet: Bitmap?
        get() {
            iconSheetMemo?.let { return it }
            val now = android.os.SystemClock.elapsedRealtime()
            if (now - iconSheetAsked < 3_000L) return null
            iconSheetAsked = now
            val f = ArtHarvest.file("ui/poi_icons.png")
            Thread {
                val bm = if (f.isFile) runCatching { BitmapFactory.decodeFile(f.path) }.getOrNull() else null
                if (bm != null) post { iconSheetMemo = bm; invalidate() }
            }.apply { isDaemon = true }.start()
            return null
        }
    private val iconSrc = Rect()
    private val iconDst = RectF()

    private object Ic {
        const val VENDOR = 0; const val REPAIR = 1; const val TRAINER_CLASS = 2
        const val TRAINER_PROF = 3; const val TRAINER = 4; const val BANKER = 5
        const val AUCTIONEER = 6; const val MAILBOX = 7; const val INNKEEPER = 8
        const val FLIGHT = 9; const val STABLE = 10; const val REAGENT = 11
        const val FOOD = 12; const val AMMO = 13; const val POISON = 14; const val TABARD = 15
        const val ANVIL = 16; const val FORGE = 17; const val QUEST = 18
        const val QUEST_DONE = 19; const val VIGNETTE = 20; const val GENERIC = 21
        // the object beside the player: the game's own cursor for it (poi_icons.py 'cur' rows)
        const val SOFT_ORE = 22; const val SOFT_HERB = 23; const val SOFT_LOOT = 24
        const val SOFT_LOCK = 25; const val SOFT_QUEST = 26; const val SOFT_USE = 27
        const val SOFT_FISH = 28; const val SOFT_SKIN = 29
        const val QUEST_ARROW = 30                  // the game's minimap rim arrow, pointing UP
        const val COUNT = 31                        // cells in the strip
    }

    /** the guard's flag (gp1): its cell of the game's POIIcons sheet, [GUARD_FLAG_PX] square, centred on the spot */
    private fun drawGuardFlag(c: Canvas, f: GuardFlag.Flag, cx: Float, cy: Float) {
        val art = UiKit.tex(GuardFlag.ART) ?: return
        val cut = f.cut() ?: return
        guardSrc.set((cut[0] * art.width).toInt(), (cut[2] * art.height).toInt(), (cut[1] * art.width).toInt(), (cut[3] * art.height).toInt())
        if (guardSrc.isEmpty) return
        val h = GUARD_FLAG_PX / 2f
        guardDst.set(cx - h, cy - h, cx + h, cy + h)
        c.drawBitmap(art, guardSrc, guardDst, pArt)
    }
    private val guardSrc = Rect()
    private val guardDst = RectF()
    /** the guard's flag on this map: a service icon's size (SVC_ICON_PX), the game's 16 px pin at Home's scale */
    private val GUARD_FLAG_PX = 38f

    /** Draw cell [idx] centred on (cx, cy) at [size] px. Falls back to nothing if no sheet. */
    private fun drawIcon(c: Canvas, idx: Int, cx: Float, cy: Float, size: Float, paint: Paint = pArt) {
        val sheet = iconSheet ?: return
        val cell = sheet.height                     // the strip is one row of square cells
        iconSrc.set(idx * cell, 0, (idx + 1) * cell, cell)
        val h = size / 2f
        iconDst.set(cx - h, cy - h, cx + h, cy + h)
        c.drawBitmap(sheet, iconSrc, iconDst, paint)
    }

    // ---- MARKER SIZES (px on the bottom screen, 369 dpi) and kinds.
    // Service pins are ~2x the old 19 px (user ruling 2026-09-27), and the declutter cell grew
    // with them, keeping the old ratio of a hair under one icon width (18 px for 19 px). A flight
    // point's live boot is drawn at SVC_ICON_PX as well: it is the same icon as a flightmaster's
    // service pin, and one boot at two sizes reads as two different things.
    private val SVC_ICON_PX = 38f
    private val PLAYER_ART_PX = 44f     // UI Art's mm_player (SPEC section 4)
    private val SVC_CELL_PX = 36f
    // "!" and "?" fill only the middle of their cell (the "!" is 25x58 of 64), so at 40 px the
    // glyph stands ~36 px tall: level with a service icon, never lost among them.
    private val QUEST_ICON_PX = 40f
    // the objective's centre: a 19 px gold dot inside a 2.5 px dark rim, 24 px across in all.
    // The first cut (10 px) was lost on busy terrain; this is still about half a "!", so it
    // stays the lesser mark.
    private val OBJ_DOT_R = 9.5f
    private val OBJ_RIM_PX = 2.5f
    private val SH_OBJECTIVE = 0
    private val SH_FLIGHT = 1
    private val SH_VIGNETTE = 2
    private val SH_TURNIN = 3
    private val SH_AVAIL = 4
    private val SH_AVAIL_DAILY = 5
    private val TRIVIAL_DIM = 0.62f     // the trivial "!" brightness: (255,209,0) -> (158,130,0)
    private val SH_AVAIL_LOW = 6         // a low-level (trivial) quest's "!": a DIMMED yellow, the game's own trivial look
    private val SH_OBJ_OTHER = 7         // an UNTRACKED quest's objective (QuestLayers OTHER): the gold dot, dimmer
    private val SH_DUNGEON = 8           // a dungeon / raid entrance (the game's C_Map.GetDungeonEntrancesForMap; Map.lua dent)
    // the user, 2026-10-07: "Normally grey is stuff these too high level. I think it should instead be a dimmed yellow like it
    // normally is": the yellow "!" at reduced brightness (an olive gold, as the game's trivialquests mark), the dark outline kept
    private val pTrivial = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            TRIVIAL_DIM, 0f, 0f, 0f, 0f,
            0f, TRIVIAL_DIM, 0f, 0f, 0f,
            0f, 0f, TRIVIAL_DIM, 0f, 0f,
            0f, 0f, 0f, 1f, 0f)))
    }
    // A daily's "!" is blue in the game. The strip only has the yellow one, so swap red and blue
    // (yellow 255,209,0 -> 0,~160,255) and leave the dark outline dark.
    private val pDaily = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            0f, 0f, 1f, 0f, 0f,
            0f, 0.77f, 0f, 0f, 0f,
            1f, 0f, 0f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f)))
    }

    /**
     * Where a map.quests row belongs on THIS map, into [out] as (x, y).
     * A quest READY TO TURN IN (done = true) goes to its turn-in point (tx, ty) when the addon
     * found one on this map; otherwise, and for every quest still in progress, to its own x, y.
     * @return 2 = the turn-in point, 1 = the row's x, y, 0 = no usable position
     */
    private fun questXY(q: JSONObject, out: DoubleArray): Int {
        if (q.optBoolean("done", false)) {
            val tx = q.optDouble("tx", Double.NaN); val ty = q.optDouble("ty", Double.NaN)
            if (!tx.isNaN() && !ty.isNaN()) { out[0] = tx; out[1] = ty; return 2 }
        }
        val x = q.optDouble("x", Double.NaN); val y = q.optDouble("y", Double.NaN)
        if (x.isNaN() || y.isNaN()) return 0
        out[0] = x; out[1] = y
        return 1
    }
    private val qxy = DoubleArray(2)       // scratch for questXY; UI thread only
    private val OTHER_SPOTS = 3             // an untracked quest's QuestieDB spots drawn at most (the nearest)
    private val dungeonNames = HashMap<Int, String>()   // a dungeon entrance marker's qid (negative) -> its name
    private var dentLogged = Int.MIN_VALUE

    /**
     * Colour by the most specific role, from a deliberately small palette. Only the filter's
     * swatches use it now: the pins are the game's own icons, which say the kind by themselves,
     * and provenance is no longer drawn on the map at all (user ruling 2026-09-27).
     */
    private fun roleColour(f: Int): Int = when {
        f and PoiStore.MAILBOX != 0 -> Color.parseColor("#D8C07A")
        f and PoiStore.BANKER != 0 -> Color.parseColor("#7FE0B0")
        f and PoiStore.AUCTIONEER != 0 -> Color.parseColor("#E0A87F")
        f and PoiStore.FLIGHTMASTER != 0 -> cFlight
        f and PoiStore.INNKEEPER != 0 -> Color.parseColor("#E08FC0")
        f and (PoiStore.TRAINER_CLASS or PoiStore.TRAINER_PROF or PoiStore.TRAINER) != 0 ->
            Color.parseColor("#8FB8E8")
        f and PoiStore.STABLEMASTER != 0 -> Color.parseColor("#B9E08F")
        else -> Color.parseColor("#C0A878")     // vendors and the rest
    }


    /** Feed the storey tracker. Called from the data path, NOT from onDraw: it integrates
     *  over samples, so running it once per frame would make it depend on the frame rate. */
    private fun trackFromMap(m: JSONObject?) {
        val here = m?.let { placeHere(it) }
        // a capital's rooms share the root's own space: the floor known in one carries out into the hall (IndoorCityArt)
        if (here != null && !zEst.isNaN() && !floorUnsure()) cityRoomZ(here)?.let { (root, z) -> cityZRoot = root; cityZ = z; cityZAt = android.os.SystemClock.elapsedRealtime() }
        if (here == null) {
            unpin("no room here")          // (tracked or not, 2026-12-22: a room whose height file cannot be read never is, and its pick came back)
            if (trackFor != "") {          // left the building: forget everything about it
                trackFor = ""; zEst = Float.NaN; zAt = 0L
                provisionalUsed = false
            }
            return
        }
        track(here, m.optDouble("wx"), m.optDouble("wy"))
    }

    fun update(m: JSONObject?, ageMs: Long) {
        map = m; staleMs = ageMs
        m?.let { noteMapChange(it.optInt("mapID", 0)) }
        m?.let { if (it.has("mpo") && it.optInt("mpo") != probeWanted) askProbeOptions(force = false) }   // Map.lua mp3: sparkles taken
        addTrail(m?.optString("tr", null), -1L,  // the view is handed the map object itself
                 m?.optInt("mapID", Int.MIN_VALUE) ?: Int.MIN_VALUE)
        if (m != null) { adoptRect(m); recomputeSeed() }
        deriveMarkers(m)
        deriveFocusTarget(m)
        deriveCorpse(m)
        deriveQuestAreas(m)
        refreshDefault(m)
        m?.let { pinTick(it) }
        fireFocus()
        noteIndoor(m)
        val where = m?.let { it.optString("zone", "") + "\u0000" + it.optString("subzone", "") }
        if (where != null && where != listWhere) { listWhere = where; rebuildItems() }
        trackFromMap(m)
        postInvalidate()
    }

    /** merge a cheap position-only update into the last full map */
    fun updatePos(pos: JSONObject, gameMs: Long = -1L) {
        val m = map ?: return
        // "indoors"/"inst" MUST be here: the position tick is the only thing that carries them,
        // and a key missing from this list silently never reaches the map object -- the indoor
        // framing simply never fired even though the addon was sending indoors=true.
        for (k in listOf("x", "y", "facing", "zone", "subzone", "mapID", "wx", "wy",
                         "indoors", "inst", "cont", "onTaxi")) {
            if (pos.has(k)) m.put(k, pos.get(k))
        }
        noteMapChange(m.optInt("mapID", 0))
        staleMs = 0
        // the group (Map.lua grpRead, b-group-map): once a second; grpN = 0 when the group went
        if (pos.has("grpN")) {
            group = GroupMembers.parse(pos.optJSONArray("grp")); groupAt = android.os.SystemClock.uptimeMillis()
            // 2026-12-12: the party's rows under the portrait follow who is in it
            partyNames().let { n -> if (n != listedMembers) { listedMembers = n; rebuildItems(); invalidate() } }
            // (issue #30, 2026-11-11) a redraw just after the members would age out, so a group nobody re-sends leaves the map
            if (group.isNotEmpty()) postInvalidateDelayed(GroupMembers.STALE_MS + 100L)
        }
        // QuestTrail's arrow (Map.lua qtrailRead): every tick says it, absent = not showing (b-route-questtrail)
        qtrail = pos.optJSONObject("qtrail"); qtrailAt = android.os.SystemClock.elapsedRealtime()
        // why QuestTrail's golden path is not read (Map.lua gpWhy; test58: never any gp on the device), logged when it changes
        qtrail?.optString("gpWhy", "")?.takeIf { it.isNotEmpty() && it != gpWhyLogged }?.let { gpWhyLogged = it; android.util.Log.i("WCMAP", "qtrail: golden path not read: $it") }
        if (qtrail?.has("gp") == true && gpWhyLogged != "read") { gpWhyLogged = "read"; android.util.Log.i("WCMAP", "qtrail: golden path read (${qtrail?.optJSONObject("gp")?.optJSONArray("s")?.length()} pieces)") }
        refreshQtStep()                             // its step may name another quest (b-qtrail-focus)
        absorbSoft(pos.optJSONObject("soft"), m)    // absent = nothing beside the player now
        // the quest-area tracer's samples (Map.lua traceSample), taken at this update's wx / wy
        pos.optJSONArray("qb")?.let { qb ->
            val r = rect
            val wx = m.optDouble("wx", Double.NaN); val wy = m.optDouble("wy", Double.NaN)
            if (r != null && !wx.isNaN() && !wy.isNaN()) {
                QuestTrace.init(context)
                if (QuestTrace.absorb(qb, wx, wy, r.continent)) deriveQuestAreas(m)
                QuestTrace.saveIfDue()
            }
        }
        addTrail(pos.optString("tr", null), gameMs, m.optInt("mapID", Int.MIN_VALUE))
        noteIndoor(m)
        trackFromMap(m)
        maybeRecentre(m.optDouble("x", Double.NaN), m.optDouble("y", Double.NaN))
        // only the distances change on a position update, so re-sort rather than re-filter
        recomputeSeed()
        refreshDefault(m)                           // the nearest tracked quest may have changed
        guardTick(m)                                // gp1: the guard's flag reached
        pinTick(m)                                  // the custom pin reached (CustomPin)
        fireFocus()
        postInvalidate()
    }

    /**
     * Start the glide home if the player has actually walked since the drag.
     *
     * The threshold matters: position is sampled ten times a second and the last decimal
     * wobbles even standing still, so any non-zero delta would snatch the view back the
     * instant you let go. MOVE_EPS is ~0.2% of the zone -- about 7 yards in Elwynn -- which no
     * amount of standing still produces. The grace period stops the glide firing between two
     * scroll events of one continuous drag.
     */
    private fun maybeRecentre(px: Double, py: Double) {
        if (followPlayer || recentreFrom != null || px.isNaN() || py.isNaN()) return
        if (controls) return                                  // Home's map controls: the sticks hold the view (it recentres after)
        if (System.currentTimeMillis() - lastDragAt < DRAG_GRACE_MS) return
        val dx = px.toFloat() - panAnchorX
        val dy = py.toFloat() - panAnchorY
        if (dx * dx + dy * dy < MOVE_EPS * MOVE_EPS) return
        recentreFrom = floatArrayOf(panX, panY)
        recentreStart = System.currentTimeMillis()
        postInvalidate()
    }

    // ---- THE OBJECT BESIDE THE PLAYER (the addon's collectSoft; the user's pick 2026-09-29 13:58:
    // "mark what you're standing next to"). The game names the object in front of the player and,
    // through the cursor it would show for it, what it is -- the mining pick, the herb glove. It
    // gives NO position for an object, so the mark goes where the player stood when it came into
    // reach, a step ahead along the facing, and stays there. Live only: once the game stops naming
    // it (gathered, walked off, turned away) it fades. Remembering nodes was the other option,
    // which was not chosen. Only game objects: a corpse to loot or skin is not what this is for.
    private class Soft(val key: String, val icon: Int, val x: Double, val y: Double, val mapId: Int) {
        var goneAt = 0L
    }
    private var soft: Soft? = null
    private val SOFT_FADE_MS = 1200L
    private val SOFT_AHEAD_YD = 3.0
    private val SOFT_ICON_PX = 36f
    private val SOFT_MIN_PX = 30f          // never under the player's own arrow
    private val pSoft = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)

    private fun softIcon(k: String?): Int = when (k) {
        "ore" -> Ic.SOFT_ORE; "herb" -> Ic.SOFT_HERB; "loot" -> Ic.SOFT_LOOT
        "lock" -> Ic.SOFT_LOCK; "quest" -> Ic.SOFT_QUEST; "fish" -> Ic.SOFT_FISH
        else -> -1      // "use" (doors, mailboxes), "skin", unknown: not what the mark is for
    }

    private fun absorbSoft(s: JSONObject?, m: JSONObject) {
        val now = android.os.SystemClock.elapsedRealtime()
        val mapId = m.optInt("mapID", Int.MIN_VALUE)
        if (s != null && !s.optBoolean("go") && s.optString("t") == "Creature") seeSoft(s, m, mapId)
        val icon = if (s != null && s.optBoolean("go") && s.optBoolean("r"))
            softIcon(s.optString("k", null)) else -1
        if (s == null || icon < 0) {
            soft?.let { if (it.goneAt == 0L) it.goneAt = now }
            postInvalidate()
            return
        }
        val key = s.optString("s", "") + ":" + s.optInt("e", 0) + ":" + s.optString("n", "")
        val cur = soft
        if (cur != null && cur.key == key && cur.mapId == mapId) { cur.goneAt = 0L; return }
        val r = rect
        val wx = m.optDouble("wx", Double.NaN)
        val wy = m.optDouble("wy", Double.NaN)
        val f = m.optDouble("facing", Double.NaN)
        val x: Double
        val y: Double
        if (r != null && r.valid && s.has("wx") && s.has("wy")) {
            // the game gave the object's own position after all (to be measured on the device)
            x = r.nx(s.optDouble("wy")); y = r.ny(s.optDouble("wx"))
        } else if (r != null && r.valid && !wx.isNaN() && !wy.isNaN()) {
            // world X is north, world Y is west; facing 0 = north, counter-clockwise
            val a = if (f.isNaN()) 0.0 else SOFT_AHEAD_YD
            val ff = if (f.isNaN()) 0.0 else f
            x = r.nx(wy + a * sin(ff)); y = r.ny(wx + a * cos(ff))
        } else {
            x = m.optDouble("x", Double.NaN); y = m.optDouble("y", Double.NaN)
            if (x.isNaN() || y.isNaN()) return
        }
        soft = Soft(key, icon, x, y, mapId)
        postInvalidate()
    }

    // ---- THE CORPSE (the user, 2026-10-01: "when dying the Gravestone and marker back to it needs to show up on the minimap").
    // While the player is a ghost the map document carries `corpse` {x, y} on this map (Map.lua: the game's own
    // C_DeathInfo.GetCorpseMapPosition, else where the player died; x / y outside 0..1 = on another map). Both maps draw the
    // game's gravestone there (UI Art's mm_corpse: the world map's corpse pin); the rim arrow points back to it in the game's
    // own corpse arrow (mm_corpse_arrow) INSTEAD of the quest arrow while a ghost; the full map frames the player and the
    // corpse. With no corpse known (Map.lua then lets the game's own minimap show while dead) the quest arrow stays.
    private var ghost = false
    private var corpseX = Double.NaN
    private var corpseY = Double.NaN
    private val CORPSE_PX = 44f          // the game's 17 px pin, filtered (its world map draws it at 24)
    // RED (the user, 2026-10-01: "The Corpse arrow should be red"): the game's gold chevron recoloured by its own brightness
    // (R 1.6, G 0.18, B 0.14 x luminance) -- light parts bright red, the dark rim near black -- so the picture's shading stays
    private val pCorpseArrow = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix(floatArrayOf(
            0.478f, 0.939f, 0.182f, 0f, 0f,
            0.054f, 0.106f, 0.021f, 0f, 0f,
            0.042f, 0.082f, 0.016f, 0f, 0f,
            0f, 0f, 0f, 1f, 0f)))
    }
    private val corpseDst = RectF()
    private fun deriveCorpse(m: JSONObject?) {
        ghost = m?.optBoolean("ghost", false) == true
        val c = if (ghost) m?.optJSONObject("corpse") else null
        corpseX = c?.optDouble("x", Double.NaN) ?: Double.NaN
        corpseY = c?.optDouble("y", Double.NaN) ?: Double.NaN
        if (corpseX.isNaN() || corpseY.isNaN()) { corpseX = Double.NaN; corpseY = Double.NaN }
        // THE CORPSE RUN (CorpseRoute): alive again, or the corpse gone off this map - its leg dropped at once, every store under its key
        if (corpseRun.see(ghost, corpseX, corpseY)) dropCorpseLeg()
    }
    private fun corpseKnown() = ghost && !corpseX.isNaN()
    // ---- THE CORPSE RUN (the user, 2026-10-20: "when im dead I want the absolute quickest path back to my body to show"; CorpseRoute):
    // while a ghost with the corpse on this map (Quest tracking SafePath), the focused quest's machinery plans a leg from the player to
    // the corpse under CorpseRoute.KEY - no danger, no live aggro, no detour cap, no transports, the ground's walls kept. The red rim
    // arrow and the game's pin (routePin) follow its next checkpoint; the leg is dropped the moment the player is alive again
    private val corpseRun = CorpseRoute.Run()
    private fun corpseLeg(): List<DoubleArray>? {
        if (!CorpsePath.safeWanted(Settings.questTracking, corpseOnMap())) { corpseRun.leg = null; return null }
        val m = map ?: return null
        if (m.optDouble("x", Double.NaN).isNaN() || m.optDouble("y", Double.NaN).isNaN()) { corpseRun.leg = null; return null }
        val route = CursorRoute.Route(CursorRoute.Kind.GOAL, corpseX, corpseY, "your corpse")
        val q = CorpseRoute.KEY
        // the network's leg (the shipped network, else the draft) and the grid's (the only one with drops and open water), both planned;
        // the grid's followed when clearly shorter (CorpseRoute.pick); the grid's clear straight line (no wall, no cliff) wins outright
        val shipped = shippedLeg(q, route, ghost = true)
        val net = shipped?.leg ?: (if (shipped == null) netLeg(q, route, ghost = true) else null)
        val grid = gridLeg(q, route, ghost = true)
        // the network's leg whenever there is one (CorpseRoute.pick: the grid cannot see a bank a ghost cannot climb); the grid's clear
        // straight line only where there is no network
        val gridStraight = net == null && grid == null && dangerLegs[q]?.let { it.pts.size == 2 && hypot((it.tx - corpseX) * (rect?.width ?: 1.0),
            (it.ty - corpseY) * (rect?.height ?: 1.0)) <= 20.0 } == true
        val ax = rect?.width ?: 1.0; val ay = rect?.height ?: 1.0
        val src = if (gridStraight) CorpseRoute.Src.GRID
            else CorpseRoute.pick(net?.let { DangerGrid.yards(it, ax, ay) }, grid?.let { DangerGrid.yards(it, ax, ay) }, corpseSrc)
        if (src != null && src != corpseSrc) android.util.Log.i("WCMAP", "safepath ghost: following the ${if (src == CorpseRoute.Src.GRID)
            "grid's leg (drops, water${if (gridStraight) ", straight" else ""})" else "network's leg"}")
        corpseSrc = src ?: corpseSrc
        val leg = when (src) { CorpseRoute.Src.GRID -> grid; CorpseRoute.Src.NET -> net; null -> null }
        corpseRun.leg = leg
        return leg
    }
    private var corpseSrc: CorpseRoute.Src? = null
    /** r1557 (CorpsePath): Polestar's live route when it is the corpse's (Polestar tracking, its walk ending at the corpse), else null */
    private fun polestarCorpseLegs(): List<PolestarNav.Leg>? {
        polestarGhostLegs()?.let { return it }                           // cd1: Polestar's own held corpse run, its advice's end
        if (Settings.questTracking != "polestar" || !corpseOnMap()) return null
        val r = rect?.takeIf { it.valid } ?: return null
        val legs = polestar.liveRoute(android.os.SystemClock.elapsedRealtime()) ?: return null
        return legs.takeIf { CorpsePath.endsAtCorpse(it, r.continent, { wx, wy -> doubleArrayOf(r.nx(wy), r.ny(wx)) }, corpseX, corpseY,
            r.width, r.height) }
    }
    /** cd1 (r1664, CorpsePath.endsAt; the user, 2026-12-09: "would it be possible to have the dead pathing use polestars paths instead
     *  of pointing straight to my body?"): as a ghost in Polestar's mode, Polestar's held corpse run - to the corpse, the Spirit Healer
     *  it found faster, or a dungeon's entrance, on this map or not - when its route ends where its advice says; else null */
    private fun polestarGhostLegs(): List<PolestarNav.Leg>? {
        if (Settings.questTracking != "polestar" || !ghost) return null
        val now = android.os.SystemClock.elapsedRealtime()
        val a = polestar.deathNow(now) ?: return null
        return polestar.liveRoute(now)?.takeIf { CorpsePath.endsAt(it, a) }
    }
    /** cd1: the way back is on (quest lines stand down): a corpse known, or Polestar's death advice standing */
    private fun ghostRun() = corpseKnown() || (ghost && polestar.deathNow(android.os.SystemClock.elapsedRealtime()) != null)
    /** the corpse path's source at the last draw (null: none shown); for the checks */
    var lastCorpseSrc: CorpsePath.Src? = null; private set
    private fun dropCorpseLeg() {
        val q = CorpseRoute.KEY
        shipLegs.remove(q); shipAt.remove(q); shipNone.remove(q); shipSaid.remove(q); shipLive.remove(q); shipAnswered.remove(q)
        netLegs.remove(q); netSaid.remove(q); dangerLegs.remove(q)
        corpseRun.leg = null; corpseSrc = null
        android.util.Log.i("WCMAP", "safepath ghost: alive again (or the corpse off this map): the corpse leg dropped")
        invalidate()
    }
    /** a plan for the corpse leg landed after the player was alive again: thrown away */
    private fun corpseStale(q: Int) = q == CorpseRoute.KEY && !corpseOnMap()
    private fun corpseOnMap() = corpseKnown() && corpseX in 0.0..1.0 && corpseY in 0.0..1.0

    /** the game's gravestone at ([x], [y]); a drawn stand-in until the picture is on the device */
    private fun drawCorpse(c: Canvas, x: Float, y: Float) {
        val pic = UiKit.tex("mm_corpse")
        val h = CORPSE_PX / 2f
        if (pic != null) {
            corpseDst.set(x - h, y - h, x + h, y + h)
            c.drawBitmap(pic, null, corpseDst, pArt)
        } else {
            pFill.color = Color.argb(200, 0, 0, 0)
            c.drawRoundRect(x - h * 0.55f, y - h * 0.8f, x + h * 0.55f, y + h * 0.8f, h * 0.5f, h * 0.5f, pFill)
            pFill.color = Color.rgb(170, 170, 160)
            c.drawRoundRect(x - h * 0.45f, y - h * 0.7f, x + h * 0.45f, y + h * 0.7f, h * 0.42f, h * 0.42f, pFill)
        }
    }

    // ---- THE FOCUSED QUEST'S ARROW (user 2026-09-29 14:06: "the focused quest arrow on the mini
    // map"). The game's super-tracked quest; the arrow points at its objective on this map, at its
    // turn-in when it is ready, and off this map at the game's own next waypoint for this map
    // (map.stWay). Worked out when a full map lands, like the other live markers.
    private var focusTX = Double.NaN
    private var focusTY = Double.NaN
    // Three times its first size (the user, 2026-09-30 via Home: "the quest arrow marker needs to be like 3 times
    // bigger, and have special rules for the top side of the screen so that it doesnt go under the map name bar")
    private val RIM_ARROW_PX = 102f
    private val RIM_R = RIM_ARROW_PX / 2f + 4f     // what the marker covers around its centre, at any rotation
    private val FLY_ICON_PX = 44f                   // the flight step's winged boot beside the arrow / on the flight master
    private val FLY_ICON_OFF = RIM_ARROW_PX * 0.62f // that far inside the arrow's centre
    private val FLY_BACK_PX = 52f                   // its dark round backing (the kit's overlay dot: black at 140)
    private val pFlyBack = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    /** the flight master to fly from, on the field: its winged boot on a filled soft gold light (no outline: the kit's rule) */
    private fun drawFlyStep(c: Canvas, x: Float, y: Float) {
        val r = FLY_ICON_PX * 0.95f
        pFlyGlow.shader = RadialGradient(x, y, r, intArrayOf(Color.argb(200, 255, 209, 0), Color.argb(110, 255, 190, 0),
            Color.argb(0, 255, 190, 0)), floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, pFlyGlow)
        pFlyGlow.shader = null
        drawIcon(c, Ic.FLIGHT, x, y, FLY_ICON_PX)
    }
    private val pFlyGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

    /**
     * The top of the COMPACT map the rim arrow must stay below: Home's zone-name bar runs 4..68 px down the
     * small map (home ad6d86f), so the whole marker keeps under 72. 0 = no bar.
     */
    /**
     * The HOST hides the open module's + / - (Home, while its buff / debuff list is open over that corner: UI Art, b129, their
     * edges stuck out past the list), as the filter hides the quest cards: not drawn, not touched. LB / RB still zoom.
     */
    var hostZoomHidden = false
        set(v) { if (field != v) { field = v; invalidate() } }

    var compactRimTop = 72f
        set(v) { if (field != v) { field = v; invalidate() } }

    /**
     * THE HOST'S CARD OVER THE SMALL MAP (the user 2026-10-09: "the current quest arrow goes behind the quest overlay making it hard to
     * see. additionally, moving it down would kind of overlap the player, so the players location on the minimap should probably
     * shift down a bit to make space for the arrow"): how far down from this view's top the host covers the small map (Home's
     * focused-quest card lying over the map under its zone band, b121), px; 0 = nothing beyond the name bar. The rim arrow stays
     * below it (a mark under it counts as off the map, so its arrow shows instead), and the player sits lower by half of what the
     * card covers beyond the name bar, so the arrow has the band between the card and the player. The host sets it as its card
     * moves (folds, fades), so the player glides with it.
     */
    var compactCover = 0f
        set(v) { if (abs(field - v) > 0.5f) { field = v; invalidate() } }

    /** the small map's top rule: the host's name bar or its card, whichever reaches lower. It rules the MARKS (the rim arrow, a pinned
     *  flag, the goal's disc, the group's chevrons), never the route's LINES: r1556 (the user, 2026-12-02: "the quest path should appear
     *  under the minimapp stuff like the quest and map name instead of just hitting a dead end on the frame") - every route on the small
     *  map (Polestar's, SafePath's stretches, QuestTrail's, the custom pin's, the corpse run's) is clipped to the map's own frame only and
     *  runs on under the host's zone band and quest card (they draw over it; the card's see-through plate lets it show) */
    private fun compactTop(): Float = max(compactRimTop, compactCover)

    /** how far below the view's middle the player sits on the small map: half of what the card covers beyond the name bar */
    private fun compactDown(): Float = max(0f, compactCover - compactRimTop) / 2f

    /**
     * What the last frame said where the terrain would be ([HomeMapNote]: issues #316 #317 #284, Home's map pictures not made yet), or
     * null when it drew the terrain or needed no word. Read by the tests.
     */
    var artNote: String? = null
        private set
    private val pArtNote = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    /** [note] centred across the field ([left], [fw]: the part the open map's quest list leaves), under the player's arrow
     *  ([HomeMapNote.baseline]), shrunk to fit a narrow map */
    private fun drawArtNote(c: Canvas, note: String, left: Float, top: Float, fw: Float, fh: Float, compact: Boolean) {
        val t = Tr.t(note)
        pArtNote.color = cText
        pArtNote.textSize = HomeMapNote.SIZE
        UiKit.asBody(pArtNote)
        val s = HomeMapNote.fit(pArtNote.measureText(t), HomeMapNote.SIZE, fw - 2f * HomeMapNote.PAD)
        if (s != HomeMapNote.SIZE) { pArtNote.textSize = s; UiKit.asBody(pArtNote) }
        val playerY = top + fh / 2f + (if (compact) compactDown() else 0f)
        c.drawText(t, left + fw / 2f, HomeMapNote.baseline(playerY, top + fh), pArtNote)
    }

    /**
     * Boxes of the HOST's own controls over the map (view coordinates: Home's buff / debuff buttons and their list on the
     * small map, its buff / debuff rows over the open module), which the rim arrow slides along the edge to stay clear of.
     * NOT Home's + / - column: there the arrow keeps the true edge, under the faded buttons (the user, 2026-10-12: "It
     * should show on the edge of the screen for those"). The open module also keeps clear of its own buttons, storey
     * spine and tracked-quest list.
     */
    var rimKeepOut: List<RectF> = emptyList()
        set(v) { if (v != field) { field = v.map { RectF(it) }; invalidate() } }   // copies; same boxes = no redraw
    private val trackerRect = RectF()              // the tracked-quest list as last drawn (full map)
    private val keepTmp = ArrayList<RectF>(8)
    private val keepBox = RectF()

    /**
     * Slide a rim point ([p] = x, y on the rim rectangle l0..r0 / t0..b0) out of every keep-out box, along the
     * rim: a point on a left / right side moves up or down past the box, one on the top / bottom moves left or
     * right, whichever way is shorter and stays on the rim. Twice over, in case one move lands in another box.
     */
    private fun slideClear(p: FloatArray, l0: Float, t0: Float, r0: Float, b0: Float, keep: List<RectF>) {
        repeat(2) {
            for (k in keep) {
                if (k.isEmpty) continue
                keepBox.set(k.left - RIM_R, k.top - RIM_R, k.right + RIM_R, k.bottom + RIM_R)
                if (!keepBox.contains(p[0], p[1])) continue
                var bx = p[0]; var by = p[1]; var best = Float.MAX_VALUE
                val onV = abs(p[0] - l0) < 1f || abs(p[0] - r0) < 1f
                val onH = abs(p[1] - t0) < 1f || abs(p[1] - b0) < 1f
                if (onV) for (y in floatArrayOf(keepBox.top - 1f, keepBox.bottom + 1f)) if (y in t0..b0 && abs(y - p[1]) < best) {
                    best = abs(y - p[1]); bx = p[0]; by = y
                }
                if (onH) for (x in floatArrayOf(keepBox.left - 1f, keepBox.right + 1f)) if (x in l0..r0 && abs(x - p[0]) < best) {
                    best = abs(x - p[0]); bx = x; by = p[1]
                }
                p[0] = bx; p[1] = by
            }
        }
    }
    private val rimPt = FloatArray(2)

    /** the quest the rim arrow is for (the game's focus, else the default), 0 = none */
    private var focusTq = 0

    /**
     * THE ARROW'S TARGET: the guard's flag while the game holds one on this map and the player has not reached it (gp1, [guardTarget]),
     * else the focused quest's ([deriveQuestTarget]). The corpse still comes first, at draw time.
     */
    private fun deriveFocusTarget(m: JSONObject?) {
        deriveQuestTarget(m)
        guardTarget(m)
        pinTarget()
    }

    // ---- THE GUARD'S FLAG (gp1; the user, 2026-11-13: "when asking a guard for directions, it does not put the arrow and flag to what I
    // am looking for on our map"): the gossip POI the game holds (Map.lua map.gpoi, [GuardFlag]) is drawn on this map as the game's world
    // map draws it, for as long as the game holds it. The game's own minimap only draws it (its quest arrow stays on the quest); the user
    // asked for the arrow too, so it takes the rim arrow ahead of the focused quest (below the corpse), no flight step, until the player
    // is within GuardFlag.ARRIVE_YD of it (then the quest's arrow again, until the game holds a new or different flag).
    private var guardFlag: GuardFlag.Flag? = null
    private val guardArrival = GuardFlag.Arrival()
    /** the rim arrow points at the guard's flag (focusTX / focusTY are its spot) */
    private var guardArrow = false
    private var guardSaid: String? = null

    private fun guardTarget(m: JSONObject?) {
        guardArrow = false
        val f = GuardFlag.parse(m)
        guardFlag = f
        if (m == null) return
        val p = f?.on(m.optInt("mapID", 0))
        val r = rect?.takeIf { it.valid }
        val wants = guardArrival.wants(f, m.optDouble("x", Double.NaN), m.optDouble("y", Double.NaN),
            p?.get(0) ?: Double.NaN, p?.get(1) ?: Double.NaN, r?.width ?: 0.0, r?.height ?: 0.0)
        val said = if (f == null) null else "${f.key} ${if (p == null) "not on this map" else if (wants) "arrow" else "arrived"}"
        if (said != guardSaid) { guardSaid = said; android.util.Log.i("WCMAP", "guard flag: ${said ?: "none"}") }
        if (!wants || p == null) return
        focusTX = p[0]; focusTY = p[1]; flyStep = false; guardArrow = true
    }

    /** a position tick: the guard's arrow goes once the player reaches its flag (the quest's comes back) */
    private fun guardTick(m: JSONObject) {
        if (!guardArrow) return
        val r = rect?.takeIf { it.valid } ?: return
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        if (px.isNaN() || py.isNaN()) return
        if (hypot((focusTX - px) * r.width, (focusTY - py) * r.height) <= GuardFlag.ARRIVE_YD) deriveFocusTarget(m)
    }

    // ---- THE CUSTOM PIN ([CustomPin]; the user, 2026-11-30: "On both maps I want to be able to press A in an empty space to set and focus
    // a custom pin. I want it to add it to my tracker list kind of like the polestar objective and be able to clear it if needed. It
    // should also auto clear itself when I get close to it"). The app's own pin, in world yards (this map's rect turns them into its
    // 0..1): A on an empty spot of the controls page (the cursor) or a long press on an empty spot of the open map sets it there and
    // focuses it; A / a long press on the pin clears it. Its row in the list (A Focus / Unfocus, X or a long press Clear pin); while it
    // is the focus, Home's card is its card and the rim arrow and the marching dots lead to it. Reached (GuardFlag's 10 yd): it goes.
    // Nothing goes to the game.
    private var pinSeen = -1                 // CustomPin.version this view last took in
    /** the rim arrow points at the custom pin (focusTX / focusTY are its spot) */
    private var pinArrow = false
    private var pinPx = Float.NaN            // the pin's point on the screen this frame (NaN: not drawn)
    private var pinPy = Float.NaN
    private var pinWayDrawn = false
    private var pinWayPolestar = false       // the pin's way drawn last was Polestar's route (else straight)
    private var pinYdShown = Int.MIN_VALUE
    /** the full map's projection this frame: left, top, field w, h, view centre x, y, half x, y (the long press's spot) */
    private val proj = FloatArray(8)
    private val CPIN_PX = 58f
    private val CPIN_SMALL_PX = 42f
    /** the pin's distance changed by a yard (Home's card redraws) */
    var onPinMoved: (() -> Unit)? = null

    /** the custom pin is the focus */
    private fun pinHolds(): Boolean = CustomPin.focused

    /** the pin on this map's 0..1 (outside it in another zone of the continent), or null (none, no rect, another continent) */
    private fun pinSpot(): DoubleArray? {
        val p = CustomPin.pin ?: return null
        val r = rect?.takeIf { it.valid } ?: return null
        if (r.continent != p.cont) return null
        return doubleArrayOf(r.nx(p.wy), r.ny(p.wx))
    }

    /** the focused pin as Polestar's goal (uiMapID, x, y): the map it was set on, or the map shown when its spot is past that map's
     *  edge (a party member's pin, an off-zone spot) - inside 0..1 either way (Polestar's GO says 0..1 only); else null */
    private fun pinGoal(): DoubleArray? {
        val p = CustomPin.pin ?: return null
        fun inside(x: Double, y: Double) = !x.isNaN() && !y.isNaN() && x in 0.0..1.0 && y in 0.0..1.0
        if (p.map > 0 && inside(p.x, p.y)) return doubleArrayOf(p.map.toDouble(), p.x, p.y)
        val id = map?.optInt("mapID", 0) ?: 0
        val s = pinSpot() ?: return null
        return if (id > 0 && inside(s[0], s[1])) doubleArrayOf(id.toDouble(), s[0], s[1]) else null
    }

    /** this map can turn a spot into world yards */
    private fun pinCan(): Boolean = map != null && rect?.valid == true

    /** the pin's point or its head within a finger of ([x], [y]) on the screen */
    private fun pinUnder(x: Float, y: Float): Boolean {
        if (pinPx.isNaN()) return false
        val h = if (compact) CPIN_SMALL_PX else CPIN_PX
        val reach = BUBBLE_HIT * 0.5f
        return hypot(pinPx - x, pinPy - y) <= reach || hypot(pinPx - x, pinPy - h * 0.68f - y) <= reach
    }

    /** a travel point (a flight master, a boat) within a finger of ([x], [y]): A and a long press leave it alone */
    private fun travelUnder(x: Float, y: Float): Boolean = travelHits.any { (_, xy) -> hypot(xy[0] - x, xy[1] - y) <= BUBBLE_HIT }

    /** A / a long press at ([x], [y]) on the screen, ([u], [v]) on this map; [thing] = something else is there. True = it acted */
    private fun pinPress(x: Float, y: Float, u: Float, v: Float, thing: Boolean): Boolean =
        when (CustomPin.press(thing, pinUnder(x, y), pinCan())) {
            CustomPin.Press.SET -> pinAt(u, v)
            CustomPin.Press.CLEAR -> { pinClear(); true }
            CustomPin.Press.PASS -> { if (!thing && !pinCan()) note(CustomPin.CANT_LINE); false }
        }

    /** the pin at ([u], [v]) of this map, focused (a new one replaces the old) */
    private fun pinAt(u: Float, v: Float): Boolean {
        val m = map ?: return false
        val r = rect?.takeIf { it.valid } ?: return false
        val inZone = u in 0f..1f && v in 0f..1f
        CustomPin.set(CustomPin.Pin(r.continent, r.top - v * r.height, r.left - u * r.width, m.optInt("mapID", 0), u.toDouble(), v.toDouble(),
            if (inZone) m.optString("zone", "") else "", System.currentTimeMillis()))
        android.util.Log.i("WCMAP", "custom pin: set at %.4f,%.4f of map %d".format(u, v, m.optInt("mapID", 0)))
        note(CustomPin.SET_LINE)
        pinChanged()
        return true
    }

    private fun pinClear() {
        if (CustomPin.pin == null) return
        CustomPin.clear()
        android.util.Log.i("WCMAP", "custom pin: cleared")
        pinChanged()
    }

    /** A / a touch on the pin's row: it takes the focus, or lets it go */
    private fun pinToggle() {
        if (CustomPin.pin == null) return
        CustomPin.focus(!CustomPin.focused)
        pinChanged()
    }

    /** an explicit focus pick elsewhere (a quest, the light blue row): the pin lets the focus go (the pin stays) */
    fun pinRelease() {
        if (CustomPin.focused) { CustomPin.focus(false); pinChanged() }
        if (TrackedTasks.releaseNow()) recipeSync()          // feat/levelsmith-hide: a focused task (recipe / guide) lets go too (latest wins)
    }

    /** A / a touch on the light blue row: while the pin holds the focus the row takes it, else the row's own toggle */
    private fun psPick() { if (pinHolds()) { pinRelease(); psSetPicked(true) } else psToggle() }

    /** a long press on the open map: an empty spot sets the pin, the pin clears it (a quest's disc or a flight point: nothing) */
    fun pinLong(x: Float, y: Float) {
        if (compact || morphOn || filterOpen || panelId != 0 || pmenu.open || stepChoice.open || proj[2] <= 0f || proj[3] <= 0f) return
        var disc = false
        for (i in 0 until bubbleN) if (hypot(bubbleXY[2 * i] - x, bubbleXY[2 * i + 1] - y) <= BUBBLE_HIT) { disc = true; break }
        val u = proj[4] - proj[6] + (x - proj[0]) / proj[2] * 2f * proj[6]
        val v = proj[5] - proj[7] + (y - proj[1]) / proj[3] * 2f * proj[7]
        if (pinPress(x, y, u, v, thing = disc || travelUnder(x, y))) performHapticFeedback(android.view.HapticFeedbackConstants.LONG_PRESS)
        invalidate()
    }

    // ---- TRACKED RECIPES IN THE TRACKER (fix/professions-1610; the user on test 1609, 2026-12-08: "The track recipe button should track it in
    // our quests tracker"): [TrackedRecipes]' rows under the tracked quests ([MapList.Item.Recipe]), each a card: its name, its profession's
    // icon in the disc's place, the reagents as "have/need name" (done when the bags hold enough), "Can make N". A opens it in the
    // Professions room ([onRecipeOpen], the host), X (or a long press) untracks it. Re-read when the store moved or the bags / books changed.
    /** the host's way to show recipe [id] of profession [prof] in the Professions room (null: A says nothing) */
    var onRecipeOpen: ((prof: Int, id: Int) -> Unit)? = null
    private var recipeRows: List<TrackedRecipes.Row> = emptyList()
    private var recipeSig = ""
    /** the tracked recipes (and the tracked guide, the focused task: [TrackedTasks]) again, from the stores, the books and the bags: the
     *  list rebuilt when the rows changed; a new focused task re-lays Home's card (onShownFocusChanged) */
    fun recipeSync() {
        val rows = TrackedRecipes.rowsNow()
        val ge = TrackedTasks.guide(ProfessionsStore.who)
        val task = TrackedTasks.focusNow()
        val sig = TrackedRecipes.version.toString() + "/" + TrackedTasks.version + "|" + rows.joinToString(";") { r ->
            r.entry.id.toString() + ":" + r.name + ":" + r.canMake + ":" + r.profIcon + ":" + r.lines.joinToString(",") { "${it.have}/${it.need}" } } +
            "|" + (ge?.let { it.name + ":" + it.doc } ?: "") + "|" + task + "|" + Tr.lang()
        if (sig == recipeSig) return
        recipeSig = sig
        recipeRows = rows
        guideEntry = ge
        val taskMoved = task != taskSeen
        taskSeen = task
        if (taskMoved) cards.clear()                     // the focused quest's gold bar follows the task's focus
        rebuildItems()
        if (cursor.shown && (MapList.isRecipe(cursor.sel) || cursor.sel == MapList.GUIDE)) cursor.keepValid(listKeys())
        if (taskMoved) onShownFocusChanged?.let { cb -> post { cb() } }
        else onShownFocusChanged?.let { cb -> if (task != null) post { cb() } }       // the focused task's card changed: Home redraws it
        postInvalidate()
    }
    /** a tracked recipe's card (null: not tracked any more); the focused task's with the focused gold */
    private fun recipeCard(id: Int): UiKit.QuestCard? {
        val r = recipeRows.firstOrNull { it.entry.id == id } ?: return null
        val lines = r.lines.map { it.text to it.done }
        return UiKit.QuestCard(r.name, 0, Theme.gameGold, lines, focused = taskSeen == TrackedTasks.Focus.Recipe(id),
            tag = TrackedRecipes.canMakeWord(r.canMake), icon = r.profIcon, recipe = true)
    }

    // ---- THE TRACKED GUIDE AND THE FOCUSED TASK (feat/levelsmith-hide; the user, 2026-12-10: "I think that it makes sense for us to be
    // able to track things like the guied in professions and that tracking should become the active focused ttask/quest on the home"):
    // [TrackedTasks]. The guide's row beside the tracked recipes (LevelSmith's current step: the recipe, "Craft N more (to skill Y)", the
    // materials, the step n/of); the recipe or guide tracked LAST is the focused task: Home's card ([focusedCard]) and the list's top
    // spot, until a quest, the custom pin or Polestar's row is picked ([pinRelease] / [psSetPicked]) or it is untracked
    /** the host's way to show profession [prof]'s Guide tab in the Professions room (null: A says nothing) */
    var onGuideOpen: ((prof: Int) -> Unit)? = null
    private var guideEntry: TrackedTasks.GuideEntry? = null
    private var taskSeen: TrackedTasks.Focus? = null
    /** a tracked recipe or the tracked guide is the focus (it holds Home's card) */
    private fun taskHolds(): Boolean = taskKey() != 0
    /** the focused task's list key (0 none) */
    private fun taskKey(): Int = when (val f = taskSeen) {
        is TrackedTasks.Focus.Recipe -> if (recipeRows.any { it.entry.id == f.id }) MapList.recipeKey(f.id) else 0
        TrackedTasks.Focus.Guide -> if (guideEntry != null) MapList.GUIDE else 0
        null -> 0
    }
    /** the tracked guide's card (null: none tracked) */
    private fun guideCard(): UiKit.QuestCard? {
        val e = guideEntry ?: return null
        val k = TrackedTasks.card(e, e.guide())
        val icon = e.icon.takeIf { it > 0 } ?: ProfessionsStore.overview?.list?.firstOrNull { it.id == e.prof }?.icon ?: 0
        return UiKit.QuestCard(k.title, 0, Theme.gameGold, k.lines, focused = taskSeen == TrackedTasks.Focus.Guide, tag = k.tag,
            icon = icon, recipe = true)
    }
    fun guideCardNow(): UiKit.QuestCard? { recipeSync(); return guideCard() }
    /** the focused task's card (null: no task holds) */
    private fun taskCard(): UiKit.QuestCard? = when (val f = taskSeen) {
        is TrackedTasks.Focus.Recipe -> recipeCard(f.id)
        TrackedTasks.Focus.Guide -> guideCard()
        null -> null
    }
    /** the tests: the focused task now (null none) */
    fun taskNow(): TrackedTasks.Focus? { recipeSync(); return taskSeen?.takeIf { taskHolds() } }
    private fun guideOpen() {
        val e = guideEntry ?: return
        val go = onGuideOpen ?: run { note("Open it in the Professions room"); return }
        go(e.prof)
    }
    private fun guideUntrack() {
        val e = guideEntry ?: return
        val before = listKeys()
        val onIt = cursor.shown && cursor.sel == MapList.GUIDE
        if (!TrackedTasks.setGuide(ProfessionsStore.who, e.prof, e.name, e.icon, null, on = false)) return
        recipeSync()
        if (onIt) { val st = cursor.stay(MapList.GUIDE, before, listKeys(), wasOn = true); if (st != 0) cameOnto(st) }
        invalidate()
    }
    fun recipeCardNow(id: Int): UiKit.QuestCard? { recipeSync(); return recipeCard(id) }
    private fun recipeOpen(id: Int) {
        val r = recipeRows.firstOrNull { it.entry.id == id } ?: return
        val go = onRecipeOpen ?: run { note("Open it in the Professions room"); return }
        go(r.entry.prof, id)
    }
    private fun recipeUntrack(id: Int) {
        val before = listKeys()
        val key = MapList.recipeKey(id)
        val onIt = cursor.shown && cursor.sel == key
        if (!TrackedRecipes.untrack(ProfessionsStore.who, id)) return
        recipeSync()
        if (onIt) { val st = cursor.stay(key, before, listKeys(), wasOn = true); if (st != 0) cameOnto(st) }
        invalidate()
    }

    /** the pin was set, cleared or (un)focused, here or in the Map room: the list, the arrow's target and Home's card follow */
    private fun pinChanged() {
        pinSeen = CustomPin.version
        rebuildItems()
        if (cursor.shown && cursor.sel == MapList.PIN && CustomPin.pin == null) cursor.keepValid(listKeys())
        deriveFocusTarget(map)
        pinYdShown = Int.MIN_VALUE
        onShownFocusChanged?.let { cb -> post { cb() } }
        postInvalidate()
    }

    /** the rim arrow's target while the pin is the focus (after the quest's and the guard's flag's: the player's own pick wins) */
    private fun pinTarget() {
        pinArrow = false
        if (!pinHolds()) return
        val p = pinSpot() ?: return
        focusTX = p[0]; focusTY = p[1]; flyStep = false; guardArrow = false; pinArrow = true
    }

    /** a map / position document: the player's place for the pin's distance, and its arrival ("Pin reached", then it goes) */
    private fun pinTick(m: JSONObject) {
        pinFollow()                                 // a pin on a party member goes with them (2026-12-12)
        val r = rect?.takeIf { it.valid }
        val reached = CustomPin.onPlayer(r?.continent, m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN))
        if (CustomPin.version != pinSeen) pinChanged()
        if (reached) { android.util.Log.i("WCMAP", "custom pin: reached"); note(CustomPin.REACHED_LINE, small = true); return }
        if (CustomPin.pin == null) return
        val yd = CustomPin.distance()?.roundToInt() ?: -1
        if (yd != pinYdShown) { pinYdShown = yd; onPinMoved?.invoke(); postInvalidate() }
    }

    /** the pin's card: "Custom pin" in gold, its zone, its distance ("Other zone" on another continent); its gold pin in the disc's place */
    private fun pinCard(): UiKit.QuestCard? {
        val p = CustomPin.pin ?: return null
        val lines = ArrayList<Pair<String, Boolean>>(2)
        p.who?.let { lines.add(CustomPin.followLine(it) to false) } ?: run { if (p.zone.isNotEmpty()) lines.add(p.zone to false) }
        lines.add(CustomPin.distanceLine(CustomPin.distance()) to false)
        return UiKit.QuestCard(CustomPin.WORD, 0, CustomPin.GOLD, lines, focused = pinHolds(), pin = true)
    }

    // ---- THE PARTY IN THE LIST (the user, 2026-12-12: "can we add party members to my list of things below myself in my map module. I
    // want to be able to select them as a custom pin"): a row per party member under the portrait ([MapList.Item.Member]; a party only:
    // a raid's forty would bury the quests); A on it sets the custom pin on them - focused, following them ([CustomPin.shouldFollow]) -
    // and A again clears it. Landing on the row brings the map to them. Read only: the group the position ticks already send (Map.lua).
    private var listedMembers: List<String> = emptyList()
    private var pinFollowAt = 0L                    // when the pin last moved with its member (uptimeMillis)

    /** the group's members now (aged out: [GroupMembers.live]) */
    private fun liveGroup(): List<GroupMembers.Member> = GroupMembers.live(group, groupAt, android.os.SystemClock.uptimeMillis())

    /** the party's names, in the game's order: none in a raid (more than four others) */
    private fun partyNames(): List<String> {
        return GroupMembers.party(liveGroup())
    }

    private fun memberOf(key: Int): GroupMembers.Member? = liveGroup().firstOrNull { MapList.memberKey(it.name) == key }

    /** the member's spot on the map shown (its uiMapID, 0..1 of it, maybe past its edge), or null (another continent, no rect) */
    private fun memberSpot(key: Int): Pair<Int, DoubleArray>? {
        val mem = memberOf(key) ?: return null
        val r = rect?.takeIf { it.valid } ?: return null
        val id = map?.optInt("mapID", 0) ?: 0
        if (id == 0 || mem.cont == null || mem.cont != r.continent) return null
        return id to doubleArrayOf(r.nx(mem.wy), r.ny(mem.wx))
    }

    /** the custom pin follows this row's member */
    private fun memberPinned(key: Int): Boolean = CustomPin.pin?.who?.let { MapList.memberKey(it) == key } == true

    /** the row's second line: how far they are, or why not */
    private fun memberLine(mem: GroupMembers.Member?): String {
        val r = rect?.takeIf { it.valid }
        val wx = map?.optDouble("wx", Double.NaN) ?: Double.NaN; val wy = map?.optDouble("wy", Double.NaN) ?: Double.NaN
        return GroupMembers.line(mem, r?.continent, wx, wy)
    }

    /** the pin on that member ([key]), focused and following them; on them already: cleared */
    private fun memberPin(key: Int) {
        if (memberPinned(key)) { pinClear(); return }
        val mem = memberOf(key) ?: return
        val r = rect?.takeIf { it.valid }
        val m = map
        val s = memberSpot(key)
        if (r == null || m == null || s == null) { note("${mem.name} is in another zone"); return }
        val (id, uv) = s
        val inZone = uv[0] in 0.0..1.0 && uv[1] in 0.0..1.0
        CustomPin.set(CustomPin.Pin(r.continent, mem.wx, mem.wy, id, uv[0], uv[1], if (inZone) m.optString("zone", "") else "",
            System.currentTimeMillis(), who = mem.name))
        pinFollowAt = android.os.SystemClock.uptimeMillis()
        android.util.Log.i("WCMAP", "custom pin: set on a party member")
        note(CustomPin.SET_LINE)
        pinChanged()
    }

    /** the pin following a member goes with them ([CustomPin.shouldFollow]): onto their spot on the map shown */
    private fun pinFollow() {
        val p = CustomPin.pin ?: return
        val who = p.who ?: return
        val mem = liveGroup().firstOrNull { it.name == who } ?: return
        val now = android.os.SystemClock.uptimeMillis()
        if (!CustomPin.shouldFollow(p, mem.cont, mem.wx, mem.wy, now - pinFollowAt)) return
        val (id, uv) = memberSpot(MapList.memberKey(who)) ?: return
        val inZone = uv[0] in 0.0..1.0 && uv[1] in 0.0..1.0
        CustomPin.move(CustomPin.Pin(p.cont, mem.wx, mem.wy, id, uv[0], uv[1], if (inZone) map?.optString("zone", "") ?: "" else "", p.at, who))
        pinFollowAt = now
    }

    /** the tests: the pin's point drawn this frame (NaN: none), the way drawn, the rim arrow on the pin, the card */
    fun pinDrawn(): FloatArray = floatArrayOf(pinPx, pinPy)
    fun pinWayShown(): Boolean = pinWayDrawn
    fun pinWayPolestar(): Boolean = pinWayPolestar
    fun pinArrowOn(): Boolean = pinArrow
    fun pinCardNow(): UiKit.QuestCard? = pinCard()
    /** the tests: A's pin word on the controls page now ("Set pin" / "Clear pin"), null = none */
    fun pinHint(): String? = if (!controls || cursorX.isNaN()) null else CustomPin.pressWord(travelUnder(cursorX, cursorY), pinUnder(cursorX, cursorY), pinCan())

    private fun deriveQuestTarget(m: JSONObject?) {
        focusTX = Double.NaN; focusTY = Double.NaN; flyStep = false
        if (m == null) return
        val st = m.optInt("superTracked", 0)
        if (m.has("superTracked")) {
            val was = focusQid
            rawFocus = MapCursor.focusFromMap(true, st, rawFocus)          // 0 = none (Map.lua mp1 sends it)
            focusQid = focusNow()
            if (askedQid != 0 && askedQid == focusQid) askedQid = 0
            if (was != focusQid) cards.clear()           // the focused card's gold moves with the focus
            if (was != focusQid && !orderingDoc) orderTracked(trackedIds())
        }
        // QuestTrail's step (b-qtrail-focus; it always wins, a step not in the log has no arrow here), else the game's focus, else the default
        // (ps3: the Polestar row's quest while it holds; an accept / go-to step has none here, Polestar draws its own arrow)
        val tq = if (psHolds()) psFocus() else if (qtHolds()) qtFocus() else if (st > 0 && focusQid == st) st else if (focusQid == 0) defaultQid else 0
        focusTq = if (tq > 0 && shownQuest(tq)) tq else 0
        if (tq <= 0 || !shownQuest(tq)) return            // an untracked focus has no arrow (not on the map at all)
        val qs = m.optJSONArray("quests")
        if (qs != null) for (i in 0 until qs.length()) {
            val q = qs.optJSONObject(i) ?: continue
            if (q.optInt("questID", 0) != tq) continue
            val done = q.optBoolean("done", false)
            val tx = q.optDouble("tx", Double.NaN); val ty = q.optDouble("ty", Double.NaN)
            if (done && !tx.isNaN() && !ty.isNaN()) { focusTX = tx; focusTY = ty }
            else { focusTX = q.optDouble("x", Double.NaN); focusTY = q.optDouble("y", Double.NaN) }
            if (focusTX.isNaN() || focusTY.isNaN()) { focusTX = Double.NaN; focusTY = Double.NaN }
            return
        }
        // off this map: the game's own next waypoint for this map (stWay, the game focus's) when the game answers...
        if (tq == st) m.optJSONObject("stWay")?.let { w ->
            val wx = w.optDouble("x", Double.NaN); val wy = w.optDouble("y", Double.NaN)
            if (!wx.isNaN() && !wy.isNaN()) { focusTX = wx; focusTY = wy; return }
        }
        // ...else where the game's own zone maps show the quest (Map.lua's mapquests via the Map room: offMapSpots), the nearest of
        // them, carried onto this map through the world rects; an arrow needs only the direction. MEASURED 2026-10-07: this build's
        // GetNextWaypointForMap answers nothing across zones (Goldshire, the focus a Dun Morogh quest: no stWay), so without this
        // there was no arrow at all (the user: "I am in stormwind and I dont have a marker for quests in elwyn forest"). The
        // default quest (no game focus) is pointed at the same way.
        val r = rect ?: return
        if (!r.valid) return
        val spots = offMapSpots?.invoke(tq) ?: return
        val best = WorldMapModel.nearestWorld(spots, r.continent, m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN)) ?: return
        focusTX = r.nx(best[2]); focusTY = r.ny(best[1])
        routeFlight(m, r)
    }

    /** the arrow points at a flight master first (routeFlight): it wears the step's icon, the winged boot */
    private var flyStep = false

    /**
     * THE FLIGHT STEP (the user, 2026-10-07: "a marker to a flight master and then the quest Icon"; their picks: the edge arrow wears
     * the step's icon, a flight only when clearly faster): for a quest in another zone, when flying from the known flight point
     * nearest the player to the one nearest the quest is clearly faster than walking (FlightRoute), the arrow goes to that flight
     * master first. The known points are the game's own (Map.lua map.fly, this map's coordinates); after the flight the quest is the
     * nearer walk and the arrow points at it again.
     */
    private fun routeFlight(m: JSONObject, r: PoiStore.Rect) {
        val a = m.optJSONArray("fly") ?: return
        val pxm = m.optDouble("x", Double.NaN); val pym = m.optDouble("y", Double.NaN)
        if (pxm.isNaN() || pym.isNaN()) return
        val nodes = ArrayList<DoubleArray>(a.length())
        val ids = ArrayList<Int>(a.length())
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { o ->
            val x = o.optDouble("x", Double.NaN); val y = o.optDouble("y", Double.NaN)
            // b-route-unknown-taxi: a point without its node id (an older add-on) cannot be shown connected: never a flight from it
            if (!x.isNaN() && !y.isNaN()) { nodes.add(doubleArrayOf(x, y)); ids.add(o.optInt("id", 0)) }
        }
        val k = FlightRoute.pick(pxm, pym, focusTX, focusTY, nodes, r.width, r.height) { i, j ->
            ids[i] != 0 && ids[j] != 0 && TaxiNet.connected(ids[i], ids[j])
        } ?: return
        focusTX = nodes[k][0]; focusTY = nodes[k][1]; flyStep = true
    }

    /**
     * THE SOURCES OF A MAP'S WAYS OUT, asked in turn for the route ([CursorRoute] takes the best of them all): each turns a map id and
     * that map's rectangle into ways in its 0..1. Learned crossings, then the measured table; a later path source (Track B's walking
     * map from the player's own game files) is one more entry here.
     */
    val waySources: MutableList<(Int, PoiStore.Rect) -> List<CityExits.Way>> = mutableListOf(
        { mapId, r -> learnedWays(mapId, r) },
        { mapId, r -> tableWays(mapId, r) },
        { mapId, r -> rideWays(mapId, r, emptyList()) },
    )

    // ---- THE GAME'S BOATS AND ZEPPELINS (b-route-rides): the art harvest's transports.json (TransportRoutes, from the game's own
    // TaxiPathNode table on this device), read again when the harvest rewrites it
    var ridesFile: () -> java.io.File = { ArtHarvest.file("transports.json") }
    private val RIDE_NEAR = 0.25
    private val TAKEN_YD = 300.0                              // a learned ride this near both docks is that ride, taken
    private val ridesSkipped = HashSet<String>()             // each skip logged once a run
    var zoneAt: ((Int, Double, Double) -> String?)? = null
    /** the zone a world point lies on (continent, wx, wy): a dock's or a flight master's map, for the multi-hop route (b-travel-layer) */
    var zoneIdAt: ((Int, Double, Double) -> Int?)? = null
    /** every zone whose world rectangle holds a point (continent, wx, wy): the multi-hop route's "the quest is a walk from here" */
    var zonesAt: ((Int, Double, Double) -> List<Int>)? = null
    private var rides: List<TransportRoutes.Ride> = emptyList()
    private var travelMasters: List<TransportRoutes.FlightMaster> = emptyList()
    private var travelFlights: List<IntArray> = emptyList()
    private var ridesStamp = -1L
    /** off-thread results come back here (a View's post waits for the view to be attached) */
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    private var ridesCheckedAt = Long.MIN_VALUE / 2
    private var ridesLoading = false
    /** the game's rides (and the travel layer's masters and flights): the file looked at every few seconds and read OFF the UI thread
     *  (test56's ANRs: it was stat'ed and parsed in onDraw) */
    private fun rides(): List<TransportRoutes.Ride> {
        val now = android.os.SystemClock.elapsedRealtime()
        if (now - ridesCheckedAt >= 5_000L && !ridesLoading) {
            ridesCheckedAt = now
            ridesLoading = true
            val f = ridesFile(); val was = ridesStamp
            planDecoder.execute {
                val st = if (f.isFile) f.lastModified() + f.length() else 0L
                val o = if (st != was && st != 0L) runCatching { JSONObject(f.readText()) }.getOrNull() else null
                mainHandler.post {
                    ridesLoading = false
                    if (st == ridesStamp) return@post
                    ridesStamp = st
                    rides = TransportRoutes.fromJson(o)
                    travelMasters = TransportRoutes.mastersFromJson(o)           // b-travel-layer
                    travelFlights = TransportRoutes.flightsFromJson(o)
                    if (st != 0L) android.util.Log.i("WCMAP", "route: ${rides.size} rides read from transports.json")
                    routeEpoch++
                    invalidate()
                }
            }
        }
        return rides
    }

    /** the rides from a dock on this map's continent, as ways out of [mapId]: walk to the dock, ride, on from the far dock (on this
     *  continent: its place on this map; to [spots] on another: the yards from it to the nearest) */
    private fun rideWays(mapId: Int, r: PoiStore.Rect, spots: List<DoubleArray>): List<CityExits.Way> =
        TransportRoutes.hops(rides(), r.continent, spots).filter { it.tailYd.isNaN() == spots.isEmpty() }.filter { h ->
            // the hostile-town rule (b-route-faction, the user's pick): never a ride from or to a town hostile to this character
            var bad = h.ride.hostileDock(TransportRoutes.factionOf(map?.optString("fac", null)))
            // ... unless this character has taken it: a learned ride from this map starting at its near dock and landing at its far one
            if (bad != 0 && (exitLearner()?.of(mapId) ?: emptyList()).any { e -> e.transport && !e.toWx.isNaN() &&
                    hypot(e.wx - h.ride.a[0], e.wy - h.ride.a[1]) <= TAKEN_YD && hypot(e.toWx - h.ride.b[0], e.toWy - h.ride.b[1]) <= TAKEN_YD })
                bad = 0
            if (bad != 0) {
                val why = "route: ride path ${h.ride.path} skipped: its ${if (bad == 1) "near" else "far"} dock's town is " +
                    "${if ((if (bad == 1) h.ride.fa else h.ride.fb) == TransportRoutes.HORDE) "Horde" else "Alliance"}'s"
                if (ridesSkipped.add(why)) android.util.Log.i("WCMAP", why)
            }
            bad == 0
        }.filter { h ->
            // test42: a ride is a way out of THIS map only from a dock on it or just past its edge (a quarter of the map), not from
            // any dock on the continent (Elwynn offered Hillsbrad's)
            val at = here(r, h.ride.a[0].toDouble(), h.ride.a[1].toDouble())
            at[0] in -RIDE_NEAR..(1.0 + RIDE_NEAR) && at[1] in -RIDE_NEAR..(1.0 + RIDE_NEAR)
        }.map { h ->
            val rd = h.ride
            val at = here(r, rd.a[0].toDouble(), rd.a[1].toDouble())
            val end = if (h.tailYd.isNaN()) here(r, rd.b[0].toDouble(), rd.b[1].toDouble()) else at
            val name = zoneAt?.invoke(rd.cb, rd.b[0].toDouble(), rd.b[1].toDouble())?.takeIf { it.isNotEmpty() }
            val e = CityExits.Exit(mapId, if (name != null) "Ride to $name" else "Boat or zeppelin", wx = rd.a[0].toDouble(), wy = rd.a[1].toDouble(),
                toWx = rd.b[0].toDouble(), toWy = rd.b[1].toDouble(), rideYd = rd.yd.coerceAtLeast(1.0))
            CityExits.Way(e, at[0], at[1], end[0], end[1], h.tailYd)
        }

    private fun here(r: PoiStore.Rect, wx: Double, wy: Double) = doubleArrayOf(r.nx(wy), r.ny(wx))

    /** a map's type (the game's UiMap type: 0 cosmic, 1 world, 2 continent, 3 zone, 4 dungeon, 5 micro, 6 orphan), null = unknown */
    var mapType: ((Int) -> Int?)? = null
    /** a zone, a city or smaller: never a continent / world / cosmic map (by the game's map data; these four ids while it is not read) */
    fun isZoneMap(id: Int): Boolean = id != 0 && (mapType?.invoke(id)?.let { it >= 3 } ?: (id !in NOT_ZONES))
    private val NOT_ZONES = setOf(946, 947, 1414, 1415)          // the classic cosmic, Azeroth, Kalimdor, Eastern Kingdoms maps
    private var purgedWays = false
    /** once a run: ways learned from or into a continent (test42) go from the device's store */
    private fun purgeContinentWays() {
        if (purgedWays || mapType == null) return
        val l = exitLearner() ?: return
        purgedWays = true
        val prefs = runCatching { context.getSharedPreferences("cityexits", Context.MODE_PRIVATE) }.getOrNull() ?: return
        val maps = prefs.all.keys.mapNotNull { it.removePrefix("x:").toIntOrNull() }
        val gone = l.purge(maps) { !isZoneMap(it) }
        if (gone > 0) { android.util.Log.i("WCMAP", "route: $gone learned ways from / to a continent map dropped"); routeEpoch++ }
    }

    // ---- MORE THAN ONE WAY OUT (b-route-multihop): every known way of the continent as one graph's hops (MultiHop)
    private var hopsKey = ""
    private var hopsCache: List<MultiHop.Hop> = emptyList()
    /** the continent's hops in world yards: the learned crossings and rides of every map on it, and the measured table's */
    private fun continentHops(cont: Int): List<MultiHop.Hop> {
        val key = "$cont:$routeEpoch:$ridesStamp:${map?.optString("fac", "")}:${map?.optJSONArray("fly")?.length() ?: 0}"
        if (key == hopsKey) return hopsCache
        val out = ArrayList<MultiHop.Hop>()
        val l = exitLearner()
        val prefs = runCatching { context.getSharedPreferences("cityexits", Context.MODE_PRIVATE) }.getOrNull()
        val maps = prefs?.all?.keys?.mapNotNull { it.removePrefix("x:").toIntOrNull() } ?: emptyList()
        fun onCont(id: Int) = worldOf?.invoke(id)?.let { it.valid && it.continent == cont } == true
        fun name(id: Int) = mapName?.invoke(id)?.takeIf { it.isNotEmpty() } ?: "map $id"
        val learnedFrom = HashMap<Int, MutableSet<Int>>()
        if (l != null) for (from in maps) {
            if (!isZoneMap(from) || !onCont(from)) continue
            for (e in l.of(from)) {
                if (!isZoneMap(e.toMap) || !onCont(e.toMap)) continue
                if (e.transport && e.toWx.isNaN()) continue
                learnedFrom.getOrPut(from) { HashSet() }.add(e.toMap)
                val bx = if (e.transport) e.toWx else e.wx; val by = if (e.transport) e.toWy else e.wy
                out.add(MultiHop.Hop(from, e.wx, e.wy, e.toMap, bx, by, e.rideYd,
                    if (e.transport) "Ride to ${name(e.toMap)}" else "To ${name(e.toMap)}", "l:$from>${e.toMap}:${e.wx.toInt()}:${e.wy.toInt()}"))
            }
        }
        for (e in CityExits.TABLE) {
            if (learnedFrom[e.map]?.contains(e.toMap) == true) continue
            val w = worldOf?.invoke(e.map)?.takeIf { it.valid && it.continent == cont } ?: continue
            val tw = worldOf?.invoke(e.toMap)?.takeIf { it.valid && it.continent == cont } ?: continue
            // (a measured entry in world yards: #578's Undercity elevators; a walk ends where it starts)
            val ax = if (e.x.isNaN()) e.wx else w.wx(e.y); val ay = if (e.x.isNaN()) e.wy else w.wy(e.x)
            if (ax.isNaN() || ay.isNaN()) continue
            if (!e.transport) {
                out.add(MultiHop.Hop(e.map, ax, ay, e.toMap, ax, ay, 0.0, "${e.name} to ${name(e.toMap)}", "t:${e.map}>${e.toMap}"))
                // (a way on foot runs both ways: the elevators down as well)
                if (learnedFrom[e.toMap]?.contains(e.map) != true)
                    out.add(MultiHop.Hop(e.toMap, ax, ay, e.map, ax, ay, 0.0, "To ${name(e.map)}", "t:${e.toMap}>${e.map}"))
                continue
            }
            val tx = if (e.toX.isNaN()) 0.5 else e.toX; val ty = if (e.toY.isNaN()) 0.5 else e.toY
            out.add(MultiHop.Hop(e.map, ax, ay, e.toMap, tw.wx(ty), tw.wy(tx), e.rideYd, "${e.name} to ${name(e.toMap)}", "t:${e.map}>${e.toMap}"))
        }
        // the game's boats and zeppelins on this continent (b-travel-layer), never from or to a hostile town (b-route-faction)
        val zid = zoneIdAt
        val mine = TransportRoutes.factionOf(map?.optString("fac", null))
        // (each ride back too, but on a round of three stops or more: it runs one way - TransportRoutes.legs)
        if (zid != null) { val all = rides(); for (r0 in all) for (rd in TransportRoutes.legs(r0, all)) {
            if (rd.ca != cont || rd.cb != cont || rd.hostileDock(mine) != 0) continue
            val ax = rd.a[0].toDouble(); val ay = rd.a[1].toDouble(); val bx = rd.b[0].toDouble(); val by = rd.b[1].toDouble()
            val fm = zid(cont, ax, ay) ?: continue; val tm = zid(cont, bx, by) ?: continue
            if (fm == tm || !isZoneMap(fm) || !isZoneMap(tm)) continue
            val to = rd.nb ?: name(tm)
            out.add(MultiHop.Hop(fm, ax, ay, tm, bx, by, rd.yd.coerceAtLeast(1.0), "${if (rd.air) "Zeppelin" else "Boat"} to $to",
                "r:${rd.path}:${ax.toInt()}:${ay.toInt()}"))
        } }
        // this character's known flights (TaxiNet: two nodes a flight master showed connected), as the game's taxi flies them
        if (zid != null) {
            val fly = HashSet<Int>()
            map?.optJSONArray("fly")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optInt("id", 0)?.takeIf { it != 0 }?.let { fly.add(it) } }
            val known = travelMasters.filter { it.real && it.cont == cont && (it.id in fly || TaxiNet.known(it.id)) }
            val at = known.associateWith { zid(cont, it.x.toDouble(), it.y.toDouble()) }
            for (a in known) for (b in known) {
                if (a === b || !TaxiNet.connected(a.id, b.id)) continue
                val fm = at[a] ?: continue; val tm = at[b] ?: continue
                if (fm == tm || !isZoneMap(fm) || !isZoneMap(tm)) continue
                val d = hypot((b.x - a.x).toDouble(), (b.y - a.y).toDouble())
                out.add(MultiHop.Hop(fm, a.x.toDouble(), a.y.toDouble(), tm, b.x.toDouble(), b.y.toDouble(), FLIGHT_FIX_YD + d * FLIGHT_K,
                    "Flight to ${b.town}", "f:${a.id}>${b.id}"))
            }
        }
        hopsKey = key; hopsCache = out
        return out
    }
    /** a flight's cost in walking yards: the yards flown at the taxi's speed (about 4x a run) and the talking and landing */
    private val FLIGHT_K = 0.25
    private val FLIGHT_FIX_YD = 150.0

    /** the multi-hop route for quest [q] at world [farW] ([continent, wx, wy]): its first hop on this map, or null (no chain, or the
     *  quest is a walk from here: the one-map choice stands) */
    private fun chainRoute(q: Int, mapId: Int, r: PoiStore.Rect, m: JSONObject, farW: DoubleArray): CursorRoute.Route? {
        val za = zonesAt ?: return null
        val pwx = m.optDouble("wx", Double.NaN); val pwy = m.optDouble("wy", Double.NaN)
        if (pwx.isNaN() || pwy.isNaN() || farW.size < 3 || farW[0].toInt() != r.continent) return null
        val cont = r.continent
        val goalZones = za(cont, farW[1], farW[2]).toSet()
        if (goalZones.isEmpty()) return null
        val p = MultiHop.plan(mapId, pwx, pwy, farW[1], farW[2], continentHops(cont), { _, wx, wy -> za(cont, wx, wy).any { it in goalZones } })
            ?: return null
        if (p.hops.isEmpty()) return null
        val first = p.hops[0]
        val at = here(r, first.ax, first.ay)
        val label = if (p.hops.size == 1) first.label else "${first.label}, then ${p.hops[1].label.let { l -> if (l.startsWith("To ") || l.startsWith("Ride ")) l.replaceFirstChar { it.lowercase() } else l }}"
        // a flight first wears the flight's look (the winged boot on the rim arrow)
        val kind = if (first.key.startsWith("f:")) CursorRoute.Kind.FLIGHT else CursorRoute.Kind.EXIT
        return CursorRoute.Route(kind, at[0], at[1], label, "mh:${first.key}",
            "the chain ${p.describe()} (${p.cost.toInt()} yd)")
    }

    // ---- THE CHAIN OVER THE SHIPPED NETWORK (the user, 2026-10-19: "Ship our path network"; ShippedCross): for a goal on another zone
    // or continent, TravelLinks' hop chain over the shipped nets' exits and link starts, the rides, flights, tram and portals - taken
    // only where every zone on the chain has a shipped net (else null: continentHops' chain, as before). Planned on the route thread and
    // kept per quest until the player walks XZ_MOVE_YD, the goal moves or the data changes; null meanwhile (the old way stands in)
    private class SxRoute(val key: String, val map: Int, val route: CursorRoute.Route?)
    private val sxRoutes = HashMap<Int, SxRoute>()
    private val sxPending = HashSet<Int>()
    private val sxSaid = HashMap<Int, String>()
    private fun shippedChainRoute(q: Int, mapId: Int, r: PoiStore.Rect, m: JSONObject, goalW: DoubleArray): CursorRoute.Route? {
        ShippedCrossStore.init(context)
        if (!ShippedCrossStore.ready || mapId !in ShippedCrossStore.maps || goalW.size < 3) return null
        val mine = TransportRoutes.factionOf(m.optString("fac", null))
        if (mine == 0) return null
        val pwx = m.optDouble("wx", Double.NaN); val pwy = m.optDouble("wy", Double.NaN)
        if (pwx.isNaN() || pwy.isNaN()) return null
        val zid = zoneIdAt ?: return null; val wo = worldOf ?: return null
        val gc = goalW[0].toInt(); val gx = goalW[1]; val gy = goalW[2]
        val fly = HashSet<Int>()
        m.optJSONArray("fly")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optInt("id", 0)?.takeIf { it != 0 }?.let { fly.add(it) } }
        val key = "$gc:${(gx / 25).toInt()}:${(gy / 25).toInt()}:$mapId:${(pwx / XZ_MOVE_YD).toInt()}:${(pwy / XZ_MOVE_YD).toInt()}:$mine:" +
            "$routeEpoch:$ridesStamp:${fly.size}:${ShippedCrossStore.version}"
        val have = sxRoutes[q]
        if (have?.key != key && sxPending.add(q)) {
            // the main thread's data, taken now (the route thread reads only these copies and the stores)
            val allRides = rides(); val masters = travelMasters; val learner = exitLearner()
            val names = mapName
            val ids = (learner?.let { runCatching { context.getSharedPreferences("cityexits", Context.MODE_PRIVATE).all.keys }.getOrNull() } ?: emptySet())
                .mapNotNull { it.removePrefix("x:").toIntOrNull() }.filter { isZoneMap(it) }
            val nameMap = HashMap<Int, String>()
            RouteWork.run({
                fun name(id: Int) = names?.invoke(id)?.takeIf { it.isNotEmpty() } ?: "map $id"
                fun toWorld(map: Int, x: Double, y: Double): DoubleArray? = wo(map)?.takeIf { it.valid }?.let { doubleArrayOf(it.wx(y), it.wy(x)) }
                // the portals' places: every map a QuestieDB portal could name, by the game's own names
                for (z in ShippedCrossStore.maps + ids + CityExits.CITIES) nameMap[z] = name(z)
                val base = TravelLinks.Inputs(
                    mapAt = { c, x, y -> zid(c, x, y)?.takeIf { isZoneMap(it) } }, mapName = ::name,
                    learnedMaps = ids, learned = { learner?.of(it)?.filter { e -> isZoneMap(e.toMap) } ?: emptyList() },
                    rides = allRides, masters = masters, taxiKnown = { it in fly || TaxiNet.known(it) }, taxiConnected = TaxiNet::connected,
                    tableAt = ::toWorld, portals = ShippedCrossStore.portals(::toWorld, nameMap))
                val zones = ShippedCrossStore.zones(mine)
                val gm = zid(gc, gx, gy)
                val chain = gm?.let { ShippedCross.plan(ShippedCross.inputs(base, zones), TravelLinks.Character(mine), mapId, pwx, pwy, it, gx, gy,
                    zones.map { z -> z.map }.toSet(), ShippedCrossStore.stale(mine), ShippedCrossStore.legYards(mine)) }
                val first = chain?.first
                val route = if (chain == null || !chain.covered || first == null) null else {
                    val at = here(r, first.ax, first.ay)
                    fun words(l: TravelLinks.Link, w: String) = ShippedCross.exitName(zones, l)?.let { "$w (${it})" } ?: w
                    val s = chain.route.steps
                    val label = if (s.size == 1) words(first, s[0].words) else "${words(first, s[0].words)}, then ${s[1].words.let { l ->
                        if (l.startsWith("To ") || l.startsWith("Ride ")) l.replaceFirstChar { it.lowercase() } else l }}"
                    CursorRoute.Route(if (first.kind == TravelLinks.Kind.FLIGHT) CursorRoute.Kind.FLIGHT else CursorRoute.Kind.EXIT, at[0], at[1],
                        label, "sx:${first.key}", "the shipped chain ${chain.describe(::name)} (${chain.yards.toInt()} yd)" +
                            if (chain.stale.isNotEmpty()) "; may be out of date: ${chain.stale}" else "")
                }
                val said = when {
                    gm == null -> "no zone at the goal"
                    chain == null -> "no chain"
                    !chain.covered -> "not taken: no shipped net for ${chain.missing.joinToString { "${name(it)} ($it)" }} (the old way)"
                    else -> "taken: ${chain.describe(::name)}"
                }
                route to said
            }) { (route, said) ->
                sxPending.remove(q)
                sxRoutes[q] = SxRoute(key, mapId, route)
                if (sxSaid[q] != said) { sxSaid[q] = said; android.util.Log.i("WCMAP", "shipped cross: quest $q from map $mapId: $said") }
                invalidate()
            }
        }
        return have?.takeIf { it.map == mapId }?.route
    }

    /** the zones whose world rectangle meets a box (continent, x0, x1, y0, y1): the cross-zone plan's (b-route-cross-zone) */
    var zonesIn: ((Int, Double, Double, Double, Double) -> List<Int>)? = null
    private class XzRoute(val key: String, val route: CursorRoute.Route?)
    private val xzRoutes = HashMap<Int, XzRoute>()
    private val xzPending = HashSet<Int>()

    /**
     * quest [q]'s border crossing from the plan across the zones (CrossZone), worked out on the route thread and kept until the player
     * has moved [XZ_MOVE_YD] or the data changed; the last one meanwhile (null the first time: the edge stands in for a moment)
     */
    private fun crossZoneRoute(q: Int, mapId: Int, r: PoiStore.Rect, m: JSONObject, farW: DoubleArray): CursorRoute.Route? {
        val zi = zonesIn ?: return null
        val pwx = m.optDouble("wx", Double.NaN); val pwy = m.optDouble("wy", Double.NaN)
        if (pwx.isNaN() || pwy.isNaN() || farW.size < 3 || farW[0].toInt() != r.continent) return null
        val cont = r.continent
        val gx = farW[1]; val gy = farW[2]
        val strength = if (Settings.questTracking == "safepath") Settings.avoidDanger else "off"
        val key = "${(gx / 25).toInt()}:${(gy / 25).toInt()}:${(pwx / XZ_MOVE_YD).toInt()}:${(pwy / XZ_MOVE_YD).toInt()}:$strength:" +
            "${Terrain.files.version}:${Terrain.buildings.version}:${Roads.version}:${Roads.files.version}:${DangerStore.version}:$questsPlv"
        val have = xzRoutes[q]
        if (have?.key != key && xzPending.add(q)) {
            val plv = questsPlv ?: 0
            val mine = TransportRoutes.factionOf(m.optString("fac", null))
            val wo = worldOf; val za = zoneAt
            RouteWork.run(run@{
                val x0 = minOf(pwx, gx) - CrossZone.MARGIN; val x1 = maxOf(pwx, gx) + CrossZone.MARGIN
                val y0 = minOf(pwy, gy) - CrossZone.MARGIN; val y1 = maxOf(pwy, gy) + CrossZone.MARGIN
                val ids = zi(cont, x0, x1, y0, y1)
                // the smallest zones first: a city's own grid over its parent zone's (the same ground; its buildings are its own)
                val l8 = DeviceTier.light8()
                val zones = ids.mapNotNull { id ->
                    val w = wo?.invoke(id) ?: return@mapNotNull null
                    Triple(id, w, (w.top - w.bottom) * (w.left - w.right))
                }.sortedBy { it.third }.map { (id, _, _) ->
                    // Light 8 (the 8 GB Thors): each zone's road grid read once for the plan and held by it, as its terrain is, so the
                    // bound never sends one zone's grid out for another's in the middle of the A*, read again for each cell - and read
                    // lazily, on the first cell that asks (as 1516's per-cell read). Every other Thor: test build 1516's per-cell read
                    val rg by lazy(LazyThreadSafetyMode.NONE) { if (l8) Roads.of(id) else null }
                    CrossZone.Zone(id, Terrain.of(id), Terrain.buildingsOf(id)) { wx, wy ->
                        if (l8) rg.let { g -> g != null && Roads.isRoad(g, wx, wy) } else Roads.isRoad(id, wx, wy) }
                }
                val threats = ArrayList<CrossZone.Threat>()
                for (id in ids) {
                    val w = wo?.invoke(id) ?: continue
                    for (s in DangerStore.spawns(id)) {
                        if (mine != 0 && s.hostile and mine == 0) continue
                        val wt = DangerGrid.weight(s.minLv, s.maxLv, s.elite, plv)
                        if (wt > 0f) threats.add(CrossZone.Threat(w.wx(s.y.toDouble()), w.wy(s.x.toDouble()), wt))
                    }
                }
                val k = DangerGrid.strength(strength)
                // THE CAPITALS ARE WALLED (test61: "a quest marker literally taking me somewhere that I cannot go" - from inside Stormwind
                // the plan left by its walls, the city WMO being level ground in the stitch): every capital's box is a wall in the
                // stitch, and from INSIDE one the plan starts at its gates instead - the ways out this device learned (the main gate)
                val cityBoxes = ids.filter { it in CityExits.CITIES }.mapNotNull { id -> wo?.invoke(id)?.let { w -> doubleArrayOf(w.top, w.bottom, w.left, w.right) } }
                fun walled(wx: Double, wy: Double) = cityBoxes.any { b -> wx <= b[0] && wx >= b[1] && wy <= b[2] && wy >= b[3] }
                // (a gate stands inside its city's box: the walls lift within GATE_FREE_YD of the plan's start, its way out)
                fun costFrom(sx: Double, sy: Double) = { wx: Double, wy: Double ->
                    if (walled(wx, wy) && hypot(wx - sx, wy - sy) > GATE_FREE_YD) Float.NaN
                    else CrossZone.cost(zones, wx, wy) { a, b -> Terrain.Walked.walked(cont, a, b) }
                }
                val cost = costFrom(pwx, pwy)
                if (mapId in CityExits.CITIES) {
                    // the best learned way out on foot: the walk to it, then the plan from just outside it
                    val gates = (exitLearner()?.of(mapId) ?: emptyList()).filter { !it.transport && isZoneMap(it.toMap) }
                    var best: Triple<CityExits.Exit, CrossZone.Plan, Double>? = null
                    for (e in gates) {
                        val p = CrossZone.plan(e.wx, e.wy, gx, gy, costFrom(e.wx, e.wy), threats, k) ?: continue
                        val total = hypot(e.wx - pwx, e.wy - pwy) + p.cost
                        if (best == null || total < best.third) best = Triple(e, p, total)
                    }
                    val route = best?.let { (e, p, total) ->
                        val name = mapName?.invoke(e.toMap)?.takeIf { it.isNotEmpty() }
                        CursorRoute.Route(CursorRoute.Kind.EXIT, (r.left - e.wy) / r.width, (r.top - e.wx) / r.height,
                            if (name != null) "To $name" else "City gate", "xz-gate:${e.wx.toInt()}:${e.wy.toInt()}",
                            "cross-zone from the city gate (${e.wx.toInt()}, ${e.wy.toInt()}) [map $mapId -> ${e.toMap}], cost ${total.toInt()} " +
                                "(plan ${p.cost.toInt()} over ${zones.size} zones, ${gates.size} gates known)")
                    }
                    return@run XzRoute(key, route)
                }
                val plan = CrossZone.plan(pwx, pwy, gx, gy, cost, threats, k)
                val ex = plan?.let { CrossZone.exit(it, r.top, r.bottom, r.left, r.right) }
                val route = if (plan == null || ex == null) null else {
                    val (a, b) = ex
                    val wx = (a[0] + b[0]) / 2; val wy = (a[1] + b[1]) / 2
                    val next = za?.invoke(cont, b[0], b[1])
                    val nextId = zi(cont, b[0], b[0], b[1], b[1]).firstOrNull { it != mapId } ?: 0
                    CursorRoute.Route(CursorRoute.Kind.EXIT, (r.left - wy) / r.width, (r.top - wx) / r.height,
                        if (next != null) "To $next" else "Exit ${CursorRoute.compass(0.0, 0.0, (r.left - wy) / r.width - (r.left - pwy) / r.width, (r.top - wx) / r.height - (r.top - pwx) / r.height, r.width, r.height)}",
                        "xz:${(wx / 50).toInt()}:${(wy / 50).toInt()}",
                        "cross-zone via (${wx.toInt()}, ${wy.toInt()}) [map $mapId -> $nextId], cost ${plan.cost.toInt()} over ${zones.size} zones")
                }
                XzRoute(key, route)
            }) { res ->
                xzPending.remove(q)
                val was = xzRoutes[q]?.route?.key
                xzRoutes[q] = res
                if (res.route?.key != was) {
                    android.util.Log.i("WCMAP", "route: quest $q: " + (res.route?.why ?: "cross-zone: no way found over the stitched zones"))
                    routeEpoch++
                }
                invalidate()
            }
        }
        return have?.route
    }
    private val XZ_MOVE_YD = 100.0
    private val GATE_FREE_YD = 120.0

    /**
     * THE EDGE, ONLY WHERE ONE CAN WALK OUT (b-route-multihop; test51: north out of Elwynn over the mountains): with the zone's slope
     * grid (Terrain), the edge toward the quest slides along the border to the nearest stretch whose ground, a few cells in, is no
     * climb ([Terrain.STEEP]); none within [EDGE_SLIDE_YD] = no edge at all (no line rather than one over a mountain).
     */
    private fun walkableEdge(q: Int, mapId: Int, r: PoiStore.Rect, route: CursorRoute.Route): CursorRoute.Route? {
        val g = Terrain.of(mapId) ?: return route
        val p = EdgeWalk.slide(route.x, route.y, r.width, r.height, EDGE_SLIDE_YD) { x, y ->
            Terrain.factor(g.at(r.top - y * r.height, r.left - x * r.width)) < Terrain.STEEP
        }
        if (p != null && p[2] == 0.0) return route
        val why = if (p != null) "the edge toward the quest, slid ${p[2].toInt()} yd along the border to walkable ground"
            else "no walkable border within ${EDGE_SLIDE_YD.toInt()} yd of the edge toward the quest: no line over the mountains"
        if (edgeLogged[q] != why) { edgeLogged[q] = why; android.util.Log.i("WCMAP", "route: quest $q on map $mapId: $why") }
        return p?.let { route.copy(x = it[0], y = it[1], key = "edge:${Math.round(it[0] * 200)}:${Math.round(it[1] * 200)}", why = why) }
    }
    private val edgeLogged = HashMap<Int, String>()
    private val EDGE_SLIDE_YD = 600.0

    // ---- TRAVEL ON THE MAPS (b-travel-layer): the game's docks, the tram, flight masters and known flights (Travel), for this
    // module, Home's small map and the Map room (the host hands the room [travelScene])
    private var travelKey = ""
    private var travelCache: Travel.Scene? = null
    /** the travel scene, null while the "Travel" filter is off or nothing is harvested */
    fun travelScene(): Travel.Scene? {
        if (!on(QuestLayers.Layer.TRAVEL)) return null
        rides()
        val m = map
        val fly = HashSet<Int>()
        m?.optJSONArray("fly")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optInt("id", 0)?.takeIf { it != 0 }?.let { fly.add(it) } }
        val fac = m?.optString("fac", "") ?: ""
        val tram = tramEnds()
        val key = "$ridesStamp:$fac:${fly.sorted().hashCode()}:${tram?.contentHashCode()}:$routeEpoch:${travelMasters.count { TaxiNet.known(it.id) }}"
        if (key == travelKey) return travelCache
        travelKey = key
        travelCache = if (rides.isEmpty() && travelMasters.isEmpty() && tram == null) null
            else Travel.scene(rides, travelMasters, travelFlights, TransportRoutes.factionOf(fac.ifEmpty { null }),
                { id -> id in fly || TaxiNet.known(id) }, { a, b -> TaxiNet.connected(a, b) }, tram,
                { c, wx, wy -> zoneAt?.invoke(c, wx, wy) })
        return travelCache
    }

    /** the Deeprun Tram's ends [cont, ax, ay, bx, by] in world yards: the measured Stormwind end (or the learned one) and the learned
     *  Ironforge end, else Ironforge's map centre (the game's world map data) */
    fun tramEnds(): DoubleArray? {
        val e = CityExits.TABLE.firstOrNull { it.name == "Deeprun Tram" } ?: return null
        val w = worldOf?.invoke(e.map)?.takeIf { it.valid } ?: return null
        val learned = exitLearner()?.of(e.map)?.firstOrNull { it.toMap == e.toMap && it.transport && !it.toWx.isNaN() }
        if (learned != null) return doubleArrayOf(w.continent.toDouble(), learned.wx, learned.wy, learned.toWx, learned.toWy)
        val t = worldOf?.invoke(e.toMap)?.takeIf { it.valid && it.continent == w.continent } ?: return null
        return doubleArrayOf(w.continent.toDouble(), w.wx(e.y), w.wy(e.x), t.wx(0.5), t.wy(0.5))
    }

    /** this frame's travel points on the field, for the taps */
    private var travelHits: List<Pair<Travel.Point, FloatArray>> = emptyList()

    /** the crossings this device has learned out of [mapId] (any map, on any continent: CityExits.Learner) */
    private fun learnedWays(mapId: Int, r: PoiStore.Rect): List<CityExits.Way> = (exitLearner()?.of(mapId) ?: emptyList()).filter { isZoneMap(it.toMap) }.mapNotNull { e ->
        val at = here(r, e.wx, e.wy)
        val end = if (e.transport) (if (!e.toWx.isNaN()) here(r, e.toWx, e.toWy) else null) else at
        end?.let { CityExits.Way(e, at[0], at[1], it[0], it[1]) }
    }

    /** the measured table's ways out of [mapId], less any a learned way to the same map replaces; a ride's unknown far end = the
     *  far map's own centre (the game's world map data) */
    private fun tableWays(mapId: Int, r: PoiStore.Rect): List<CityExits.Way> {
        val learnedTo = (exitLearner()?.of(mapId) ?: emptyList()).map { it.toMap }.toSet()
        return CityExits.TABLE.filter { it.map == mapId && it.toMap !in learnedTo }.mapNotNull { e ->
            // its own 0..1, or its measured world yards on this map (#578: the Undercity's elevators)
            val at = CityExits.tableAt(e) { wx, wy -> here(r, wx, wy) } ?: return@mapNotNull null
            val end = if (!e.transport) at
                else worldOf?.invoke(e.toMap)?.takeIf { it.valid && it.continent == r.continent }?.let { w ->
                    val tx = if (e.toX.isNaN()) 0.5 else e.toX; val ty = if (e.toY.isNaN()) 0.5 else e.toY
                    here(r, w.wx(ty), w.wy(tx))
                }
            end?.let { CityExits.Way(e, at[0], at[1], it[0], it[1]) }
        }
    }

    /** a map's world rectangle and its name (the Map room's model, read from the game's own world map data) */
    var worldOf: ((Int) -> WorldMapModel.World?)? = null
    var mapName: ((Int) -> String)? = null
    private var learner: CityExits.Learner? = null
    private fun exitLearner(): CityExits.Learner? {
        learner?.let { return it }
        val prefs = runCatching { context.getSharedPreferences("cityexits", Context.MODE_PRIVATE) }.getOrNull() ?: return null
        return CityExits.Learner(object : CityExits.Learner.Store {
            override fun get(k: String): String? = prefs.getString(k, null)
            override fun put(k: String, v: String?) { prefs.edit().apply { if (v == null) remove(k) else putString(k, v) }.apply() }
        }).also { learner = it }
    }

    /**
     * one LIVE map document for the learner (the host calls it for current documents only: a replayed log would join two sessions
     * into a false crossing): a way out it just learned is logged (WCMAP) in both world yards and the old map's 0..1
     */
    /** the position tick merged into the map document: the learner sees it as well (current ticks only, as [learnExit]) */
    fun learnNow() {
        map?.let { m ->
            learnExit(m)
            // the walked ground (b-route-terrain): this cell is one the player walks
            if (m.optInt("onTaxi", 0) != 1 && !m.optBoolean("indoors", false)) {
                Terrain.Walked.init(java.io.File(context.filesDir, "walked.bin"))
                // SafePath's review: "Add my last walk" (b-safepath-review)
                SafePath.noteWalk(m.optInt("mapID", 0), m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN), System.currentTimeMillis())
                Terrain.Walked.note(m.optInt("cont", rect?.continent ?: -1), m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN),
                    android.os.SystemClock.elapsedRealtime())
            }
        }
    }

    fun learnExit(m: JSONObject) {
        val mapId = m.optInt("mapID", 0)
        // test42: only zone and city maps teach ways (a continent / world map as the player's map is the world map open or a load)
        if (!isZoneMap(mapId)) return
        purgeContinentWays()
        // the continent: the game's own (UnitPosition's instance id, Map.lua `cont`), else the map rectangle's
        val cont = if (m.has("cont")) m.optInt("cont", -1) else m.optJSONObject("rect")?.optInt("c", -1) ?: -1
        val e = exitLearner()?.onDoc(mapId, cont, m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN), m.optInt("onTaxi", 0) == 1,
            android.os.SystemClock.elapsedRealtime()) ?: return
        val w = worldOf?.invoke(e.map)
        val at = if (w != null && w.valid) String.format(java.util.Locale.US, " = %.1f, %.1f on its map", w.nx(e.wy) * 100, w.ny(e.wx) * 100) else ""
        android.util.Log.i("WCMAP", "learned a way out of map ${e.map} (${mapName?.invoke(e.map) ?: ""}) to ${e.toMap} " +
            "(${mapName?.invoke(e.toMap) ?: ""})${if (e.transport) " by a transport" else " on foot"}: world ${e.wx.toInt()}, ${e.wy.toInt()}$at")
        routeEpoch++
    }

    /** where the game's zone maps show a quest, in world yards ([continent, wx, wy] each): the Map room's kept mapquests (MainActivity) */
    var offMapSpots: ((Int) -> List<DoubleArray>)? = null

    // ---- QUESTIEDB'S GUESSES (the user, 2026-10-06 via tracking: "Yes, Quests room + map"; "QuestieDB only, nothing of Questie's
    // on top"). Quests' add-on reads QuestieDB and puts every quest's spots on the quests document: "qdb" {"src":"qdb", "obj": the
    // objective spots per objective index, nearest first, "turnin": the finisher with its name}, in each map's 0..1 space. A TRACKED
    // quest the game shows nothing for on this map (no point and no turn-in in the map document's `quests`) gets them here, DIMMED
    // under the game's own marks, in UI Art's GHOST look (art-kit 20e67f80: see-through, pale parchment ink, never the focus yellow):
    // a ghost dot at every objective spot plus the quest's number once, as a ghost disc on the spot NEAREST THE PLAYER (it takes taps
    // like a bubble), or its turn-in "?" as a ghost disc when it is ready. The game's answer always wins; no "!" for quests not taken.
    private val qdbSpots = ArrayList<QdbSpots.Spot>()
    private val QDB_SCALE = 0.8f                 // of BUBBLE_ART (UI Art: a guess at 80 % of the live disc)

    private fun deriveQdb(m: JSONObject?) {
        qdbSpots.clear()
        if (m == null || tracked.isEmpty()) return
        val r = rect
        val ax = if (r != null && r.valid) r.width else 1.5; val ay = if (r != null && r.valid) r.height else 1.0   // 0..1 -> yards
        qdbSpots.addAll(QdbSpots.derive(m, tracked, ax, ay))
    }

    // ---- QUESTIEDB'S PINS AND SPAWN SPOTS (QdbPins: Quests' q21 pair per uiMap; the user's pick 2026-10-06, "Try QuestieDB's NPC +
    // node data first"). The SERVICE NPCs and mailboxes replace the bundle's for the map they came for (equal in Westfall, measured
    // by Map's probe: counts, and places within 0.2 yd); the bundle stays the fallback for a map with no answer, and for forge /
    // anvil while ObjectDB has none. The SPAWN SPOTS draw under the service pins in UI Art's ghost family (UiKit.spawnSpot,
    // art-kit e675ef37): herbs while the game's Find Herbs tracking is on (map.track.h, Map.lua), ore while Find Minerals is (m),
    // rares while [showRares]; dots at zone zoom, the game's pictures close in. CHESTS are not drawn: QuestieDB's spots mostly hold
    // nothing (b-ghost-chests) and the minimap probe that saw the real ones is gone (issue #87, Map.lua mp3).
    // Places things CAN spawn, never "it is there now" (the minimap's own blips stay unreadable).
    private val qdbPins = LinkedHashMap<Int, QdbPins.Pins>()     // by uiMap, the last QDB_MAPS
    private val qdbNodes = LinkedHashMap<Int, QdbPins.Nodes>()
    private val QDB_MAPS = 6
    private val SPAWN_DOT = 11f                  // UI Art: herb / ore / chest at zone zoom, a texture of dots
    private val SPAWN_PIC = 26f                  // ... and the game's picture from SPAWN_PIC_PX_PER_YD in
    private val SPAWN_PIC_PX_PER_YD = 1.7f       // a cluster's spots (~15 yd apart) stop overlapping at 26 px
    private val RARE_PX = 30f; private val RARE_ELITE_PX = 36f
    /** rares' spawn spots */
    var showRares = runCatching { filterPrefs.getBoolean("rares", true) }.getOrDefault(true)
        set(v) { if (field != v) { field = v; invalidate() } }

    /** {"type":"qdbpins"} (MainActivity routes it): this map's service NPCs, mailboxes and rares */
    fun onQdbPins(d: JSONObject) {
        val p = QdbPins.pins(d) ?: return                       // an error: keep what we had
        if (qdbPins[p.m]?.set == p.set) return                 // a loading screen's re-send: nothing changed
        qdbPins.remove(p.m); qdbPins[p.m] = p
        while (qdbPins.size > QDB_MAPS) qdbPins.remove(qdbPins.keys.first())
        if (p.m == map?.optInt("mapID", Int.MIN_VALUE)) { recomputeSeed(); invalidate() }
    }

    /** {"type":"qdbavail"} (Quests' add-on): this map's quests the player can take, by QuestieDB; the "!" layer's source here */
    fun onQdbAvail(d: JSONObject) {
        val a = QdbPins.avail(d) ?: return
        if (qdbAvail[a.m]?.set == a.set) return                 // the heartbeat's re-send: nothing changed
        qdbAvail.remove(a.m); qdbAvail[a.m] = a
        while (qdbAvail.size > QDB_MAPS) qdbAvail.remove(qdbAvail.keys.first())
        if (a.m == map?.optInt("mapID", Int.MIN_VALUE)) { deriveMarkers(map); invalidate() }
    }
    private val qdbAvail = LinkedHashMap<Int, QdbPins.Avail>()
    /** the Quests tab's switches (QuestLayers), kept with the other filters */
    private val layers = QuestLayers({ k, d -> runCatching { filterPrefs.getBoolean(k, d) }.getOrDefault(d) },
        { k, v -> runCatching { filterPrefs.edit().putBoolean(k, v).apply() }; deriveMarkers(map); invalidate() })
    private fun on(l: QuestLayers.Layer) = layers.on(l)
    /** which of QuestieDB's quests show (the user's pick 2026-10-07, "A: Gold now + grey low"): low-level (trivial) ones, in a
     *  dimmed yellow (the user's correction), yes; those 1-2 levels away ("soon": grey in the game) and holiday ones, no */
    var showTrivialQuests = true
        set(v) { if (field != v) { field = v; deriveMarkers(map); invalidate() } }
    var showSoonQuests = false
        set(v) { if (field != v) { field = v; deriveMarkers(map); invalidate() } }
    /** holiday / world-event quests (offered only while their event runs): hidden until the user's pick */
    var showHolidayQuests = false
        set(v) { if (field != v) { field = v; deriveMarkers(map); invalidate() } }

    /** {"type":"qdbnodes"}: this map's herb / ore / chest spawn spots */
    fun onQdbNodes(d: JSONObject) {
        val n = QdbPins.nodes(d) ?: return
        if (qdbNodes[n.m]?.set == n.set) return
        qdbNodes.remove(n.m); qdbNodes[n.m] = n
        while (qdbNodes.size > QDB_MAPS) qdbNodes.remove(qdbNodes.keys.first())
        if (n.m == map?.optInt("mapID", Int.MIN_VALUE)) invalidate()
    }

    /** this map's QuestieDB services and mailboxes as bundle rows (world yards through [r]), plus the bundle's forge / anvil it lacks */
    private fun qdbRows(p: QdbPins.Pins, r: PoiStore.Rect, bundle: List<PoiStore.Poi>?): List<PoiStore.Poi> {
        val out = ArrayList<PoiStore.Poi>(p.svc.size + 8)
        fun add(entry: Int, name: String, title: String, bits: Int, x: Double, y: Double) {
            out.add(PoiStore.Poi(entry, name, title, bits, r.top - y * r.height, r.left - x * r.width, 0, 0))
        }
        // the developer pedestals go as they do from the bundle; the spirit healer (bits 0) has no pin kind yet
        for (v in QdbPins.dropPedestals(p.svc, r.width, r.height)) if (v.bits != 0) add(v.id, v.name, v.sub, v.bits, v.x, v.y)
        for (q in p.mail) add(0, "Mailbox", "", QdbPins.MAILBOX, q[0], q[1])
        for (q in p.forge) add(0, "Forge", "", QdbPins.FORGE, q[0], q[1])
        for (q in p.anvil) add(0, "Anvil", "", QdbPins.ANVIL, q[0], q[1])
        val smithy = (if (p.forge.isEmpty()) QdbPins.FORGE else 0) or (if (p.anvil.isEmpty()) QdbPins.ANVIL else 0)
        if (smithy != 0 && bundle != null) for (b in bundle) if (b.flags and smithy != 0 && b.flags and smithy.inv() == 0) out.add(b)
        return out
    }

    /** the service rows for this map: QuestieDB's when it answered for it, else the bundle's (the pins and the filter's counts) */
    private fun zoneRows(): List<PoiStore.Poi>? {
        val r = rect
        val qp = map?.let { qdbPins[it.optInt("mapID", Int.MIN_VALUE)] }
        return if (qp != null && r != null && r.valid) qdbRows(qp, r, continentList) else continentList
    }

    /** a tappable mark of quest [qid] at ([x], [y]) for this frame's tap test, as the numbered bubbles are */
    private fun addBubble(x: Float, y: Float, qid: Int) {
        if (bubbleN * 2 + 2 > bubbleXY.size) { bubbleXY = bubbleXY.copyOf(bubbleXY.size * 2); bubbleQ = bubbleQ.copyOf(bubbleQ.size * 2) }
        bubbleXY[2 * bubbleN] = x; bubbleXY[2 * bubbleN + 1] = y; bubbleQ[bubbleN] = qid; bubbleN++
    }

    /** one QuestieDB spot as a ghost: the turn-in "?" disc; an objective's dot, with the quest's numbered disc on its lead spot */
    private fun drawQdbSpot(c: Canvas, x: Float, y: Float, s: QdbSpots.Spot) {
        val size = BUBBLE_ART * QDB_SCALE
        val focus = s.qid == shownFocus()
        if (s.turnIn) { UiKit.questDisc(c, x, y, size, state = UiKit.Quest.TURN_IN, focus = focus, ghost = true); return }
        UiKit.ghostDot(c, x, y)
        if (s.lead) UiKit.questDisc(c, x, y, size, focus = focus, number = trackedNo[s.qid], ghost = true)
    }

    // ---- QUEST AREAS (QuestAreas): the real shapes the game's map shades around an objective, in
    // this zone's 0..1 space, worked out when a full map lands. Drawn the game's way (user pick
    // 2026-09-29 14:34): the FOCUSED quest filled with the game's blue under a soft light-blue rim
    // (the colours of this build's QuestBlob textures), every other quest as a faint outline. A
    // quest with no baked shape (Forever's own quests) keeps a circle of AREA_CIRCLE_YD yards
    // around the game's point, in the same look. Drawn whenever ANY part is in view: the old disc
    // was skipped when its CENTRE left the view, even with the player standing inside the area,
    // and its size was in pixels, so it shrank to a spot exactly when the player arrived.
    private class QArea(
        val xs: FloatArray, val ys: FloatArray, val focused: Boolean,
        val minX: Float, val maxX: Float, val minY: Float, val maxY: Float,
        val traced: Boolean = false,        // QuestTrace's: mapped from the user's play, may still grow
        val floored: Boolean = false        // a QuestieDB area (filled or outlined): never drawn narrower than QdbAreas.FLOOR_PX
    )
    private class QCircle(val x: Double, val y: Double, val focused: Boolean)
    private val qAreas = ArrayList<QArea>()
    private val qCircles = ArrayList<QCircle>()
    private val AREA_CIRCLE_YD = 50.0
    /** ARRIVED (QuestArrival; the user on test60: the arrow stayed up "even when I am in the quests blue zone"): the player stands in the
     *  FOCUSED quest's blue area - any of its shapes - with the edge's hysteresis. No rim arrow, no route line, no pin while so */
    private val arrival = QuestArrival.Gate()
    private var arrivalSaid: Boolean? = null
    private fun arrivedInFocusArea(): Boolean {
        val m = map ?: return false
        val r = rect ?: return false
        if (!r.valid) return false
        val shapes = qAreas.filter { it.focused }.map { QuestArrival.Shape.Poly(it.xs, it.ys) } +
            qCircles.filter { it.focused }.map { QuestArrival.Shape.Circle(it.x, it.y, AREA_CIRCLE_YD) }
        val a = arrival.look(shapes, m.optDouble("x", Double.NaN), m.optDouble("y", Double.NaN), r.width, r.height)
        if (arrivalSaid != a) {
            arrivalSaid = a
            android.util.Log.i("WCMAP", if (a) "arrived: inside the focused quest's area (${(-arrival.lastOutside).toInt()} yd in) - no arrow, line or pin"
                else "arrival: outside the focused quest's area (${arrival.lastOutside.let { if (it == Double.MAX_VALUE) "no area" else "${it.toInt()} yd out" }})")
        }
        return a
    }
    private val qPath = Path()
    private val pAreaFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL; color = Color.argb(128, 57, 109, 255)
    }
    private val pAreaRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 4f; strokeJoin = Paint.Join.ROUND
        color = Color.argb(191, 150, 190, 255)
    }
    private val pAreaLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeWidth = 2.5f; strokeJoin = Paint.Join.ROUND
        color = Color.argb(120, 130, 170, 255)
    }
    // a TRACED area (QuestTrace) wears the same colours with a DASHED edge: "mapped by you so far"
    private val pAreaRimDash = Paint(pAreaRim).apply { pathEffect = DashPathEffect(floatArrayOf(12f, 8f), 0f) }
    private val pAreaLineDash = Paint(pAreaLine).apply { pathEffect = DashPathEffect(floatArrayOf(10f, 8f), 0f) }

    /** a list of world points (x north, y west) as a QArea in this zone's 0..1 space, or null off the zone */
    private fun toQArea(r: PoiStore.Rect, wx: DoubleArray, wy: DoubleArray, focused: Boolean, traced: Boolean): QArea? {
        val n = wx.size
        val xs = FloatArray(n); val ys = FloatArray(n)
        var inZone = false
        var x0 = Float.MAX_VALUE; var x1 = -Float.MAX_VALUE
        var y0 = Float.MAX_VALUE; var y1 = -Float.MAX_VALUE
        for (j in 0 until n) {
            val x = r.nx(wy[j]).toFloat(); val y = r.ny(wx[j]).toFloat()
            xs[j] = x; ys[j] = y
            if (x > -0.05f && x < 1.05f && y > -0.05f && y < 1.05f) inZone = true
            x0 = min(x0, x); x1 = max(x1, x); y0 = min(y0, y); y1 = max(y1, y)
        }
        return if (inZone) QArea(xs, ys, focused, x0, x1, y0, y1, traced) else null
    }

    /** a QuestieDB area's outline (x, y in this map's 0..1) as a QArea, or null when it lies off the map */
    private fun qAreaOf01(pts: List<DoubleArray>, focused: Boolean, floored: Boolean = false): QArea? {
        if (pts.size < 3) return null
        val xs = FloatArray(pts.size) { pts[it][0].toFloat() }; val ys = FloatArray(pts.size) { pts[it][1].toFloat() }
        val x0 = xs.minOrNull()!!; val x1 = xs.maxOrNull()!!; val y0 = ys.minOrNull()!!; val y1 = ys.maxOrNull()!!
        if (x1 < -0.05f || x0 > 1.05f || y1 < -0.05f || y0 > 1.05f) return null
        return QArea(xs, ys, focused, x0, x1, y0, y1, floored = floored)
    }

    /**
     * QUESTIEDB'S OBJECTIVE AREAS for this map (Quests' qdbareas; QdbAreas groups the spawn spots and rounds each group), the user's
     * picks 2026-10-07: "Soft area per group" (the game's blob look) and "QuestieDB first". True when the quest got one here.
     */
    private fun qdbAreasFor(m: JSONObject, id: Int, focused: Boolean): Boolean {
        val r = rect ?: return false
        if (!r.valid) return false
        val a = qdbAreas[m.optInt("mapID", Int.MIN_VALUE)] ?: return false
        var any = false
        // #153: the groups come from QdbAreas' cache; a big objective is worked out on its own thread and the map draws again then
        val groups = QdbAreas.groupsFor(a, id, r.width, r.height) { qdbReady(a.m) } ?: return false
        for (g in QdbAreas.keep(groups, focused)) qAreaOf01(g.outline, focused, floored = true)?.let { qAreas.add(it); any = true }
        return any
    }

    /** #153: map [m]'s QuestieDB groups are worked out (the areas thread): the quest areas again when it is still this map's */
    private fun qdbReady(m: Int) {
        post { if (m == map?.optInt("mapID", Int.MIN_VALUE)) { deriveQuestAreas(map); invalidate() } }
    }

    /** {"type":"qdbareas"} (Quests' add-on): this map's QuestieDB spawn spots of the tracked quests' objectives */
    fun onQdbAreas(d: JSONObject) {
        val a = QdbAreas.parse(d) ?: return
        QdbAreas.remember(a)                                    // the Map room shows the same map's areas
        if (qdbAreas[a.m]?.set == a.set) return                 // the heartbeat's re-send: nothing changed
        qdbAreas.remove(a.m); qdbAreas[a.m] = a
        while (qdbAreas.size > QDB_MAPS) qdbAreas.remove(qdbAreas.keys.first())
        // #153: this map's groups worked out on the areas thread first (the areas then come from the cache), not on this thread
        val r = rect
        if (a.m == map?.optInt("mapID", Int.MIN_VALUE) && r != null && r.valid) { QdbAreas.prepare(a, r.width, r.height) { qdbReady(a.m) }; return }
        if (a.m == map?.optInt("mapID", Int.MIN_VALUE)) { deriveQuestAreas(map); invalidate() }
    }
    private val qdbAreas = LinkedHashMap<Int, QdbAreas.Areas>()
    /** Home's area pick's inputs, [st] the shown focus (FocusAreas: tracked quests as 1427, plus the merged Polestar quest tracked
     *  or not - the user, 2026-11-11: "isn't showing the questie quest areas for the focused quest") */
    private fun areaIn(st: Int): FocusAreas.In {
        val rd = { e: JSONObject -> e.optBoolean("ready") || e.optBoolean("done") }
        val tRD = HashMap<Int, Boolean>(); for (e in tracked) e.optInt("id", 0).takeIf { it != 0 }?.let { if (it !in tRD) tRD[it] = rd(e) }
        val merged = psMerged()
        return FocusAreas.In(trackedKnown, trackedNo.keys.toSet(), st, merged, tRD,
            questById[merged]?.let { mapOf(merged to rd(it)) } ?: emptyMap())
    }
    private var areaSaid = ""

    /**
     * SINGLE SCREEN MODE'S QUESTS POD (the docks pass; the user, 2026-12-06: "Quests A's corner minimap, which stays and shows the quest's
     * area"): the quest picked in the pod's list, whose area the docked minimap draws as the focus while the pod is up; 0 = the map's own
     * shown focus (every other time; two screens never set it). Display only: nothing goes to the game, the focus is not moved
     */
    var roomQuest = 0
        set(v) { if (field != v) { field = v; deriveQuestAreas(map); invalidate() } }

    private fun deriveQuestAreas(m: JSONObject?) {
        qAreas.clear(); qCircles.clear()
        deriveQdb(m)
        if (m == null) return
        QuestTrace.init(context)
        val st = roomQuest.takeIf { it != 0 } ?: shownFocus()   // the game's focus, else the default (refreshDefault); merged: psFocus() = the merged quest
        val r = rect
        val placed = HashSet<Int>()
        val ai = areaIn(st)
        val qs0 = m.optJSONArray("quests")
        val mapQs = if (qs0 == null) emptyList() else (0 until qs0.length()).map { i ->
            qs0.optJSONObject(i)?.let { it.optInt("questID", 0) to it.optBoolean("done", false) } ?: (0 to true) }
        // a tracked quest the GAME places no point for on this map but QuestieDB has spawns for here still gets its areas
        val qdbQids = qdbAreas[m.optInt("mapID", Int.MIN_VALUE)]?.objs?.map { it.qid } ?: emptyList()
        for (p in FocusAreas.qdbOnly(ai, qdbQids, mapQs.map { it.first }.toSet())) if (qdbAreasFor(m, p.qid, p.focused)) placed.add(p.qid)
        val picks = FocusAreas.onMap(ai, mapQs)        // done: the "?" at the hand-in, no area; untracked: no area (merged: FocusAreas)
        "areas: st=$st merged=${ai.merged} tracked=${ai.tracked.sorted()} qdb=${qdbQids.distinct()} placed=${placed.sorted()} map=${picks.map { it.qid }}".let {
            if (it != areaSaid) { areaSaid = it; android.util.Log.i("WCMAP", it) }   // the device check: which quests Home draws
        }
        val qs = qs0 ?: run { qAreas.sortBy { if (it.focused) 1 else 0 }; return }
        for (p in picks) {
            val q = qs.optJSONObject(p.index) ?: continue
            val id = p.qid
            val focused = p.focused
            // QuestieDB's areas first (the user's pick), then the shape traced from the user's play, the circle. (The baked
            // AzerothCore shapes, assets/quest_areas.json, left the app with the art harvest, the user 2026-10-09.)
            var any = id in placed || qdbAreasFor(m, id, focused)
            // t2: one area per separate traced blob (never one strip joining them), only real areas (no thin strips)
            if (!any && r != null && r.valid) for (pts in QuestTrace.shapes(id, r.continent)) {
                val wx = DoubleArray(pts.size) { pts[it][0] }
                val wy = DoubleArray(pts.size) { pts[it][1] }
                toQArea(r, wx, wy, focused, true)?.let { qAreas.add(it); any = true }
            }
            if (!any) {
                val x = q.optDouble("x", Double.NaN); val y = q.optDouble("y", Double.NaN)
                if (!x.isNaN() && !y.isNaN()) qCircles.add(QCircle(x, y, focused))
            }
        }
        qAreas.sortBy { if (it.focused) 1 else 0 }     // the focused fill lies over the outlines
        qCircles.sortBy { if (it.focused) 1 else 0 }
    }

    // ---- THE TRACKED QUESTS, down the Map room's left side (user 2026-09-29 17:30: "when the map is
    // open, show the currently tracked quests on the left side"), as the game's objective tracker lists
    // them: title, then each objective. From the Quests room's own feed (the "quests" document, `watch`
    // set = tracked in the game), handed over by MainActivity. A tap on a quest shows it on the map
    // (focusOn, the Quests room's "Show on map"); nothing is sent to the game. The host may turn it off.
    var showTracker = true
        set(v) { if (field != v) { field = v; invalidate() } }
    private val tracked = ArrayList<JSONObject>()
    /** every quest of the last quests document by id (the focused one may not be a tracked one: p-card-invisible) */
    private val questById = HashMap<Int, JSONObject>()
    private var trackedMap = Int.MIN_VALUE
    private val trackerHits = ArrayList<Pair<RectF, MapList.Item>>()
    private val TRACKER_W = 400f
    /** pm3: the step choice's row (the Map room's OPT_ROW) and a long press on the light blue row (the Map room's) */
    private val STEP_ROW = PolestarStepChoice.ROW
    private val LONG_PRESS_MS = PolestarStepChoice.LONG_PRESS_MS

    // ---- NUMBERED QUEST BUBBLES (the user, LATER.md item 10, 2026-09-30: "in the map function the yellow quest bubble
    // should be numbered and correlate with the quests on the left side, these bubbles are small, so they should be large
    // enough to click at a certain zoom scale, once clicked the focus needs to change to that quest. additionally when
    // clicking on a quest from the tracked list on the left side, it should change the focus to that quest").
    // The tracked quests are numbered 1..n in the left list's order; the same number sits in that quest's objective
    // bubble on the Map room's map. A tap on either asks the HOST to focus the quest ([onFocusQuest]): the host owns the
    // one focus path (Home's checks, QuestPad's cells, TapBridge); this view never taps the pad itself.
    private val trackedNo = HashMap<Int, Int>()          // questID -> its number in the left list
    private var focusQid = 0                             // the game's focused quest (map.superTracked, else the doc's flag)
    // fix/untrack-unfocus (the user, 2026-11-30: "When untracking a quest it shiuld not remain focused."): [rawFocus] is the game's word
    // as it came; [focusQid] drops it while its quest just left the tracker ([UntrackFocus]; the add-on clears the game's too, Quests.lua
    // q72), so Home's card, the list's gold, the route and the arrows let go at the X press, not a document later
    private var rawFocus = 0
    private val untrackFocus = UntrackFocus()
    private fun focusNow(): Int = untrackFocus.focus(rawFocus, trackedNo.keys)
    /** the player picked quest [id] as the focus outside this list (More > Focus): shown even while the game's focus did not move */
    fun focusPicked(id: Int) { untrackFocus.picked(id); focusQid = focusNow() }
    // THE DEFAULT FOCUS (the user, 2026-10-06: "I want the focused quest to default to the closest tracked quest if there is
    // "No focused quest""): with no game focus, the nearest TRACKED quest on this map is SHOWN as the focus -- Home's card
    // (focusedCard), the list's top spot, the gold look, the area's fill and the rim arrow. Since 2026-10-19 the game is made to follow
    // it ([DefaultFocusPush]: the user, "the DS forever should be synced and force the game to follow what ever it has focused"), except
    // in QuestTrail and the game's own (vanilla) tracking. FocusDefault.pick holds the
    // choice until another quest is clearly nearer, so walking between two does not make the top card jump.
    private var defaultQid = 0
    // in QuestTrail mode its step ALWAYS wins (the user on test61: "the QuestTrail objective needs to trump the focus objective"): while
    // it has one, never the game's / the app's focus, even for a step whose quest is not in the log (its own card: qtCard)
    private fun shownFocus(): Int = if (psHolds()) psFocus() else if (qtHolds()) qtFocus() else if (focusQid != 0) focusQid else defaultQid
    /** true while the SHOWN focus is the default (the game has none): Home may label its card, or act on the game's focus only */
    fun focusIsDefault(): Boolean = !psHolds() && !qtHolds() && focusQid == 0 && defaultQid != 0

    // ---- POLESTAR'S OWN OBJECTIVE, THE LIGHT BLUE ROW (ps1; the user, 2026-11-11: "rather than syncing the tracked quest to polestar
    // maybe we add a light blue objective to select from the tracker list that has the polestar objective"). With "Quest tracking:
    // Polestar" and a live Polestar step, the list holds one more row above the tracked quests: Polestar's step (its title, and the
    // words of the goal its arrow leads to) in light blue. Picking it (A, or a touch) makes it the SHOWN focus - Home's card, the list's
    // top, the line - and Polestar routes to its waypoint; picking it again (or another quest) gives the normal focus back. Read from
    // Map.lua's {"type":"pstep"}.
    // ps3 (the user, 2026-11-11: "using the polestar objective tracker should behave like any other quest that gets focused, and should
    // probably be the default selection if its enabled when logging in"): the row is PICKED at each login and /reload (pstep's boot stamp
    // "b"; an off choice lasts until the next login, Settings.polestarOffBoot), and the game's focus follows it through the one focus
    // path ([PolestarFocusSync]): the step's tracked quest focused, the focus cleared for a step with no quest in the log (the user's
    // ruling), debounced against the game's own auto-track. The default push waits while the row is picked ([psWaits]).
    // ps3 (the user, 2026-11-11: "The polestar tracked quest went missing from my quests"): a step with no spot of its own (Map.lua's
    // nl: talk / use / train goals) keeps the row ([PolestarStep.parse]); only the goal sent to the router has none ([polestarGoal]).
    private var psStep: PolestarStep? = null
    private var psPicked = true                          // ps3: the default at login (an older add-on without "b": in memory only)
    private var psBoot = 0L                              // the login's stamp (pstep "b") the pick belongs to
    private var psStepAt = 0L                            // the last pstep WITH a step (ms; 0 none yet): a lasting none is no gap
    private var psLiveAt = 0L                            // when the game was first seen live (ms; 0 not live)
    private val psBlue = Color.rgb(120, 200, 255)
    private fun psShown(): Boolean = Settings.questTracking == "polestar" && psStep != null
    // ---- pg1 / D6 (the user, 2026-11-16: "I need some kind of header in the quests menu of the homeroom map indicating that it is the
    // polestar objective"): Map.lua's pguide ([PolestarTab.Guide]) names the guide, so the light blue row's ribbon reads
    // "Polestar · Westfall" (the guide's zone, else its title; Polestar's words: never translated), and with no row the header stands
    // alone ([MapList.Item.PsHead], never a cursor stop): "Polestar · No guide", or the guide when it has nothing to do now. D4: a path
    // choice waiting (the guide done, Polestar wants the next zone picked: pstep says none) is the light blue row "Choose your path";
    // A opens the Quests room's Polestar tab straight on the choice ([onPolestarChoose]). An older add-on (no pguide): as before.
    private var psGuide: PolestarTab.Guide? = null
    /** A on the "Choose your path" row: the host opens the Quests room on the choice */
    var onPolestarChoose: (() -> Unit)? = null
    // pm3 (the user's pick, 2026-11-16: "Yes, match the Map room"): the light blue row's X opens THE Polestar menu (the Quests room's
    // Polestar tab: the host opens that room on it, on the path choice when one waits), its Y the Next / Previous step choice
    // ([PolestarStepChoice], the Map room's own; one press closes it: "Close after one press"). Skip step / Undo skip stay the menu's
    // own X / Y. Touch: a long press on the row opens the choice (as in the Map room)
    /** the one Polestar menu (the host hands QuestsView's): the step choice's sender and the dim rows */
    var psMenu: PolestarMenu? = null
    /** X on the light blue row: the host opens the Quests room's Polestar tab ([path]: on the waiting path choice) */
    var onPolestarMenu: ((path: Boolean) -> Unit)? = null
    private val stepChoice = PolestarStepChoice({ psMenu }) { note(it) }
    /** X can open the Polestar menu */
    private fun psMenuCan(): Boolean = onPolestarMenu != null && psMenu?.shows() == true
    private fun openPsMenu() { if (psMenuCan()) { stepChoice.close(); onPolestarMenu?.invoke(psChoose()) } }
    private fun openSteps() { if (stepChoice.open()) { pmenu.close(); closePanel() }; syncB() }
    /** the step choice shows */
    fun stepsOpen(): Boolean = stepChoice.open
    /** the light blue row stands for a waiting path choice (D4) */
    private fun psChoose(): Boolean = Settings.questTracking == "polestar" && psStep == null && psGuide?.let { it.have && it.waiting } == true
    /** the light blue row is in the list (a step, or a waiting choice) */
    private fun psRow(): Boolean = psShown() || psChoose()
    /** the header alone: Polestar is the tracker and has answered, and there is no row */
    private fun psHeadOnly(): Boolean = Settings.questTracking == "polestar" && psGuide?.have == true && !psRow()
    /** the header's words: "Polestar · <zone>", "Polestar · No guide"; an older add-on: "Polestar" */
    fun polestarHead(): String {
        val g = psGuide?.takeIf { it.have } ?: return Tr.t(PolestarTab.TAB)
        val place = if (g.none) Tr.t(PolestarTab.NO_GUIDE) else g.place() ?: return Tr.t(PolestarTab.TAB)
        return Tr.t(PolestarTab.fill(PolestarTab.HEAD, place))
    }
    /** the Map room's row is the waiting path choice */
    fun polestarChoose(): Boolean = psChoose()
    /** the Map room's header line: shown while Polestar is the tracker and has answered (an older add-on: none) */
    fun polestarHeadShown(): Boolean = Settings.questTracking == "polestar" && psGuide?.have == true
    /** {"type":"pguide"} (Map.lua pg1) */
    fun onPolestarGuide(d: JSONObject) {
        val was = psGuide
        val before = psRow(); val beforeHead = psHeadOnly(); val beforeWord = polestarHead()
        psGuide = PolestarTab.Guide.parse(d) ?: return
        if (psRow() != before || psHeadOnly() != beforeHead || polestarHead() != beforeWord || was?.waiting != psGuide?.waiting) {
            cards.remove(MapList.POLESTAR)
            rebuildItems()
            if (cursor.shown && cursor.sel == MapList.POLESTAR && !psRow()) cursor.reset()
        }
        postInvalidate()
    }
    private fun psHolds(): Boolean = psPicked && psShown()
    /** pn4 (the user, 2026-11-11: "a polestar objective that is not in my bag and not telling me where to go"): Polestar is the
     *  tracker - the setting, the light blue row picked, and a Polestar step seen within the last minute (through a step's none-gaps:
     *  no flapping word; no guide at all: no word, no taps) - said to the add-on (PolestarNav.tick's ps), so its compass leads to
     *  Polestar's waypoint whether or not a quest is focused or in the log */
    // r1557 (CorpsePath.holds): held back while the corpse path shows, so the add-on reads only our GO's route (the corpse's)
    // 2026-12-12: not while the custom pin is the focus - the add-on then reads the route of our GO (the pin's), not Polestar's own step
    fun polestarHolds(): Boolean = !pinHolds() && CorpsePath.holds(Settings.questTracking == "polestar" && psPicked && psStepAt != 0L &&
        System.currentTimeMillis() - psStepAt < 60_000L, corpseOnMap())
    private fun psFocus(): Int { val q = psStep?.quest ?: 0; return if (psHolds() && q > 0 && questById.containsKey(q)) q else 0 }
    /** {"type":"pstep"}: Polestar's live objective, or none */
    fun onPolestarStep(d: JSONObject) {
        val before = psRow(); val beforeHolds = psHolds(); val beforeWords = psStep?.sig()
        val beforeMerged = psMerged()
        psStep = PolestarStep.parse(d)
        if (psStep != null) psStepAt = System.currentTimeMillis()   // (Map.lua re-sends a none every 15 s: only a real step stamps)
        // ps3: a gap with no step keeps the pick (psHolds needs a step anyway); a new login's stamp picks the row again, unless this
        // login's off choice was stored (an app restart in the same login keeps it)
        val b = d.optLong("b", 0L)
        // (a release before the first stamp, up to 15 s after an app restart, is kept: stored against this login's stamp)
        if (b != 0L && b != psBoot) {
            val first = psBoot == 0L; psBoot = b
            psPicked = if (first && !psPicked) { Settings.polestarOffBoot = b; false } else Settings.polestarOffBoot != b
        }
        if (psRow() != before) { rebuildItems(); if (cursor.shown && cursor.sel == MapList.POLESTAR && !psRow()) cursor.reset() }
        if (psHolds() != beforeHolds || psStep?.sig() != beforeWords || psMerged() != beforeMerged) psChanged()
        psSyncTick()
        postInvalidate()
    }
    /** A / a touch on the light blue row: follow Polestar's objective, or stop following it (its A reads "Unfocus" while it holds,
     *  the user's word, 2026-11-11; the game's focus is left on the step's quest, which the default push then never takes back) */
    private fun psToggle() {
        if (!psShown()) return
        // ps8 (the user's pick, 2026-12-01: "Keep the row, read-only: Home keeps showing the live step with a 'looking back' mark"): while
        // Polestar looks at a done step, the held row's A is Polestar's own Back (the away banner's), never an unfocus
        if (psPicked && psStep?.looking == true && psMenu?.back() == true) return
        // issue 650: the row still picked but its sync stopped by the player's own track / focus: A picks it again (the sync resumes)
        if (psPicked && psSync.paused) { psResume(); return }
        if (psPicked) psStep?.quest?.let { focusPush.cleared(it) }
        psSetPicked(!psPicked)
    }
    /** issue 650: the player picked the Polestar row again: its focus sync resumes */
    private fun psResume() {
        psSync.picked(); Settings.polestarSyncPaused = false
        android.util.Log.i("WCMAP", "polestar focus sync: on again (the row picked)")
        psChanged()
    }
    /** issue 650 ("Manual track wins"): the PLAYER tracked or focused quest [id] through the app (the Map room, the Quests room,
     *  Home): Polestar's focus sync stops re-pushing its step until the row is picked again */
    fun playerTracked(id: Int) {
        if (psSync.paused) return
        psSync.playerPick(); Settings.polestarSyncPaused = true
        android.util.Log.i("WCMAP", "polestar focus sync: paused (the player's own pick of $id)")
    }
    /** every change of the pick: this login's off choice stored (until the next login: the user, 2026-11-11) */
    private fun psSetPicked(on: Boolean) {
        if (psPicked == on) return
        psPicked = on
        Settings.polestarOffBoot = if (on) 0L else psBoot
        if (on) { psSync.picked(); Settings.polestarSyncPaused = false }   // an explicit re-pick lifts the re-send cap (issue 650: and the pause)
        if (on && TrackedTasks.releaseNow()) recipeSync()                  // feat/levelsmith-hide: the row picked later wins over a focused task
        psChanged()
    }
    // ---- SKIP POLESTAR'S STEP / UNDO THE LAST SKIP (pk1; the user, 2026-11-12: "we need to make a way to skip a polestar objective,
    // idealy in the home map moduale with X or Y, maybe we also add a previous step button? idk"): the light blue row's X / Y, the Map
    // room's Polestar row and the pause wheel's two slices all come here; the host taps Map.lua's "pnav" row ([PolestarSkip.cols])
    /** the host's way to tap a Skip ([prev] false) or a Previous; null = not wired (the press says so) */
    var onPolestarSkip: ((prev: Boolean) -> Boolean)? = null
    /** Skip can be pressed now (a Polestar step is shown and the add-on can skip it) */
    fun polestarCanSkip(): Boolean = PolestarSkip.canSkip(psShown(), psStep)
    /** Previous can be pressed now (a skip is left to undo) */
    fun polestarCanPrev(): Boolean = PolestarSkip.canPrev(psShown(), psStep)
    /** Polestar's step as shown on the light blue row (its title, else its goal's words), or null when there is none */
    fun polestarTitle(): String? = if (psShown()) psStep?.cardTitle else if (psChoose()) Tr.t(PolestarTab.CHOOSE_PATH) else null
    /** the goal's words under it (null when the same as the title, or none); ps7: the step's terse line of what to do */
    fun polestarWords(): String? = if (psShown()) psStep?.cardLine else if (psChoose()) psGuide?.title else null
    /** one press: Skip, or Previous ([prev]); nothing when it cannot be pressed now. True = the tap went */
    fun polestarSkip(prev: Boolean): Boolean {
        if (if (prev) !polestarCanPrev() else !polestarCanSkip()) return false
        val why = polestarPress(prev)
        if (why != null) note(why)
        return why == null
    }
    /** pk3: one press from the pause wheel (any room): null = the tap went, else the line saying why not (the wheel shows it) */
    fun polestarPress(prev: Boolean): String? {
        if (if (prev) !polestarCanPrev() else !polestarCanSkip()) return PolestarSkip.cantLine(prev, polestarCanSkip())
        val sent = onPolestarSkip?.invoke(prev) ?: false
        return if (sent) null else PolestarSkip.NO_STEP_LINE
    }
    /**
     * the add-on's answer {"type":"pskip"}: pk3 - the undo count at once (its u, else +1 / -1 for an ok press: Previous is there right
     * after a Skip, no wait for the next step doc); a refused press says why on Home's map when [note] (the host: not a wheel press)
     */
    fun onPolestarSkipAnswer(d: org.json.JSONObject, note: Boolean = true) {
        val ok = d.optBoolean("ok")
        psStep?.let { st ->
            val u = if (d.has("u")) d.optInt("u", -1) else null
            val n = PolestarSkip.undoAfter(d.optString("op"), ok, u, st.undo)
            if (n != st.undo) { psStep = st.withUndo(n); postInvalidate() }
        }
        if (ok || !note) return
        PolestarSkip.refusedLine(d.optString("why", ""))?.let { note(it) }
    }
    /** ps3: an explicit focus pick outside the Map list (Home, the World map, the Quests room): the light blue row lets go */
    fun psRelease() { if (Settings.questTracking == "polestar") { psSetPicked(false); playerTracked(0) } }   // issue 650: a pick pauses the sync   // (another mode: the login's default kept)
    /** ps3: the player cleared quest [id]'s focus in another room (Remove Focus): the default push never takes it back */
    fun focusCleared(id: Int) = focusPush.cleared(id)
    private fun psChanged() {
        cards.clear()
        orderTracked(trackedIds())
        rebuildItems()                                   // the light blue row may stand for its quest now, or no longer (PolestarMerge)
        deriveFocusTarget(map)
        deriveQuestAreas(map)
        firedFocus = shownFocus()
        onShownFocusChanged?.let { cb -> post { cb() } }
        psSyncTick()
        invalidate()
    }
    // ps4 (ps-noloc-guide)'s "row picked" for the add-on is [polestarHolds] above (int/1429: one signal; Map.lua WC.pnav.psOn, which
    // PadMap's starter item on Y reads too)
    /** ps4: the item PadMap armed on Y (its padmap doc's qitem id, 0 none): the light blue row's Y glyph shows only when it is ours */
    var qitemArmed = 0
        set(v) {
            if (field == v) return
            field = v; cards.remove(MapList.POLESTAR)
            onShownFocusChanged?.let { cb -> post { cb() } }
            postInvalidate()
        }
    /** the quest the picked light blue row stands for ([PolestarMerge]; the user, 2026-11-11: "consolidate that into one"), 0 none */
    private fun psMerged(): Int = PolestarMerge.quest(psShown(), psPicked, psStep?.quest ?: 0) { questById.containsKey(it) }
    /** the QUEST the cursor's key stands for on the map: the merged light blue row is its quest ([PolestarMerge.key]), else the key */
    private fun selQuest(): Int = PolestarMerge.key(cursor.sel, psMerged())
    /** the light blue row's card: Polestar's step title, the goal's words under it; merged (the user, 2026-11-11: "show that quests
     *  objectives instead of 'complete that quest'"): the quest's own title and live objectives, in Polestar's light blue */
    private fun psCard(): UiKit.QuestCard? {
        cards[MapList.POLESTAR]?.let { return it }
        // pg1 / D4: a waiting path choice - "Choose your path", the finished guide's title under it
        if (psStep == null && psChoose()) {
            val card = UiKit.QuestCard(Tr.t(PolestarTab.CHOOSE_PATH), 0, psBlue, listOfNotNull(psGuide?.title?.let { it to false }), focused = false)
            cards[MapList.POLESTAR] = card
            return card
        }
        val st = psStep ?: return null
        val q = psMerged()
        val base = if (q > 0) (tracked.firstOrNull { it.optInt("id", 0) == q } ?: questById[q])?.let { cardFor(it) } else null
        // ps7 (the user, 2026-12-01: "minimized with no objective during something thats like "Accept this quest""): an unmerged step
        // reads its quest (an accept / turn-in) over its one terse line ("Accept from <NPC>"), never the step's words alone
        val ct = PolestarMerge.content(if (base != null) q else 0, st.cardTitle, st.cardLine, base?.title, base?.objectives ?: emptyList())
            ?: return null
        // ps4 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"): an item-started
        // quest with the item in the bags reads "Use <item>" with its icon, and Y's glyph once PadMap has armed it on Y (m132)
        // ps8 (the user's pick, 2026-12-01: "Home keeps showing the live step with a 'looking back' mark"): Polestar looks at a done
        // step - the live step's card, "Looking back" at its title row's end
        val tag = if (st.looking) PolestarStep.LOOKING_BACK else null
        val card = if (ct.merged && base != null)
            UiKit.QuestCard(ct.title, base.level, psBlue, ct.lines, turnIn = base.turnIn, number = base.number, focused = true,
                item = base.item, tag = tag)
        else if (st.useItem)
            UiKit.QuestCard(st.questTitle ?: st.title ?: st.useLine(), 0, psBlue, listOf(st.useLine() to false), focused = psHolds(),
                useIcon = st.itemIcon, useGlyph = if (psHolds() && qitemArmed == st.itemId) glyph("y") else null, tag = tag)
        else UiKit.QuestCard(ct.title, 0, psBlue, ct.lines, focused = psHolds(), tag = tag)
        cards[MapList.POLESTAR] = card
        return card
    }

    // ---- QUESTTRAIL'S STEP AS THE FOCUS (b-qtrail-focus; the user, test51: "Using quest trail, the focused quest should be overwritten
    // by the quest trail objective"). With "Quest tracking: QuestTrail" the SHOWN focus - Home's card, the list's top spot, the gold
    // look, the areas, the rim arrow, the line - is the quest QuestTrail's compass names (QuestTrailBridge.step, by its title in the
    // log), and the card's objective line is QuestTrail's words. QuestTrail does not super-track it, so the game's own focus is left
    // as it is (A / X and Unfocus still act on it). No step named (flying, a boat, a quest to take): the last one stays. Another mode:
    // the normal focus again.
    private var qtStep: QuestTrailBridge.Step? = null
    private var qtLabel: String? = null
    private var qtWasOn = false
    private var qtSaid: String? = null
    /** QuestTrail mode with a step of its own (a quest of the log or not): it is the focus */
    private fun qtHolds(): Boolean = Settings.questTracking == "questtrail" && qtStep != null
    private fun qtFocus(): Int {
        if (Settings.questTracking != "questtrail") return 0
        val id = qtStep?.questId ?: return 0
        return if (questById.containsKey(id)) id else 0
    }
    /** the quest the line and the rim arrow are for: QuestTrail's step, else the game's focus */
    private fun qtOrGameFocus(): Int = if (qtHolds()) qtFocus() else focusQid
    /** QuestTrail's step from its live label and the log; true = the shown focus or its words changed */
    private fun qtPick(force: Boolean): Boolean {
        val on = Settings.questTracking == "questtrail"
        val label = if (on) questTrailLive()?.optString("t", "")?.ifEmpty { null } else null
        if (!force && on == qtWasOn && (label == null || label == qtLabel)) return false
        val before = qtFocus(); val beforeWords = qtStep?.words; val beforeHolds = qtHolds()
        qtWasOn = on
        // QuestTrail 3.2.1's labels: on the way (the needle spinning, a flight, a boat) the step before stands; idle = no target
        val kind = label?.let { QuestTrailBridge.labelKind(it) }
        if (!on) { qtStep = null; qtLabel = null }
        else if (kind == QuestTrailBridge.Label.IDLE) { qtStep = null; qtLabel = null }
        else if (kind == QuestTrailBridge.Label.STEP || (force && qtLabel != null)) {
            if (kind == QuestTrailBridge.Label.STEP) qtLabel = label
            val titles = HashMap<Int, String>()
            for ((id, e) in questById) e.optString("title", "").takeIf { it.isNotEmpty() }?.let { titles[id] = it }
            // a label naming no quest of the log (a "Take" step, a flight) is QuestTrail's step all the same: its own words
            (QuestTrailBridge.step(qtLabel, titles) { id -> objTexts(questById[id]) } ?: QuestTrailBridge.loose(qtLabel))?.let { qtStep = it }
        }
        val st = qtStep
        val said = if (!on) null else if (st == null) "no target" else if (!st.loose) "${st.kind ?: "step"} '${questById[st.questId]?.optString("title", "") ?: ""}' matched quest ${st.questId}"
            else "${st.kind ?: "step"} '${st.title ?: ""}' not in log"
        if (said != qtSaid) { qtSaid = said; if (said != null) android.util.Log.i("WCMAP", "qtrail focus: $said") }
        return qtFocus() != before || qtHolds() != beforeHolds || (qtHolds() && qtStep?.words != beforeWords)
    }
    /** after a new label or mode: on a change, everything that shows the focus follows */
    private fun refreshQtStep(force: Boolean = false) {
        if (!qtPick(force)) return
        cards.clear()
        orderTracked(trackedIds())
        deriveFocusTarget(map)
        deriveQuestAreas(map)
        // Home's card redraws even when only the words changed (fireFocus says a new quest only)
        firedFocus = shownFocus()
        onShownFocusChanged?.let { cb -> post { cb() } }
        postInvalidate()
    }
    private fun objTexts(e: JSONObject?): List<String> {
        val a = e?.optJSONArray("obj") ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it)?.optString("t", "")?.ifEmpty { null } }
    }
    /** the quest shown as focused (the game's, else the default), 0 = none */
    fun shownFocusQuest(): Int = shownFocus()
    /** the GAME's focused quest (map.superTracked, else the quests document's flag), 0 = none: what the route's pin stands for, and
     *  what Home's focus check reads back */
    fun gameFocusQuest(): Int = focusQid

    /**
     * Called (on the UI thread) whenever the SHOWN focus changes -- the game's focus or the default. Home's quest card reads
     * focusedCard() when it draws, so it redraws on this (seen on the emulator: the quests document redrew Home before the map
     * document cleared the game's focus, and the card kept the old quest until something else redrew it).
     */
    var onShownFocusChanged: (() -> Unit)? = null
    /** the host's way to make a quest the game's focus (Home's one focus path); the default focus is pushed through it */
    var onPushFocus: ((questId: Int) -> Boolean)? = null
    private val focusPush = DefaultFocusPush().also { p -> p.onGiveUp = { q -> android.util.Log.i("WCMAP", "default focus $q: gave up after ${DefaultFocusPush.MAX_SENDS} pushes the game never took") } }
    private fun pushDefault() {
        // only while the game is live: a push refused as "Waiting for the game" would wait out RETRY_MS after the first document
        // (test18: refused every 30 s for 5 minutes, then pushed only by hand)
        if (!GameInput.live()) { psLiveAt = 0L; return }
        val now = System.currentTimeMillis()
        if (psLiveAt == 0L) psLiveAt = now
        // ps3 (the user, 2026-11-11: "the game really aggressivly did not want to stop trying to stay on my currently focused wow
        // quest"): no default push while the Polestar row is picked - before its first step, and through its none-gaps
        if (qtHolds() || Settings.questTracking == "vanilla" || psWaits(now)) return
        val cb = onPushFocus ?: return
        // (the game's own word: no push while the game still names the quest just untracked - the add-on clears it, then the push goes)
        val q = focusPush.tick(defaultQid, rawFocus, now)
        if (q > 0) post { cb(q) }
    }
    private fun psWaits(now: Long): Boolean = PolestarFocusSync.waits(Settings.questTracking == "polestar", psPicked, psStep != null,
        if (psStepAt == 0L) null else now - psStepAt, now - psLiveAt)

    // ---- THE GAME'S FOCUS FOLLOWS THE POLESTAR ROW (ps3; the user, 2026-11-11). Through the host's one focus path only (Home's checks,
    // QuestPad's cells): focus for a tracked step quest, unfocus for a step with no quest in the log (the user's ruling), nothing for a
    // logged but untracked one. [PolestarFocusSync] waits out the game's own auto-track and caps the re-sends.
    private val psSync by lazy { PolestarFocusSync(Settings.polestarSyncPaused) }   // issue 650: the player's pause outlives an app start
    /** the host's way to clear the game's focus (quest [questId] has it): true = the taps went out */
    var onPushUnfocus: ((questId: Int) -> Boolean)? = null
    /** the host's way to stop a focus check still retrying quest [questId] (the step moved on) */
    var onCancelFocus: ((questId: Int) -> Unit)? = null
    /** the sync's view of the step: its tracked quest, 0 = no quest in the log, LEAVE = in the log but not tracked */
    private fun psStepQ(): Int {
        val q = psStep?.quest ?: 0
        return if (q > 0 && trackedNo.containsKey(q)) q else if (q > 0 && questById.containsKey(q)) PolestarFocusSync.LEAVE else 0
    }
    private fun psSyncTick() {
        if (!GameInput.live() || !trackedKnown) return                   // (a current quests list: Home's checks need one)
        val now = System.currentTimeMillis()
        val a = psSync.tick(psHolds(), psStepQ(), rawFocus, now)
        if (psSync.paused && !Settings.polestarSyncPaused) {               // issue 650: a game choice that stood: kept across app starts
            Settings.polestarSyncPaused = true
            android.util.Log.i("WCMAP", "polestar focus sync: paused (the player's own pick in the game)")
        }
        psSync.takeCancel().takeIf { it > 0 }?.let { q -> onCancelFocus?.let { cb -> post { cb(q) } } }
        when (a) {
            is PolestarFocusSync.Act.Focus -> {
                val cb = onPushFocus ?: return
                android.util.Log.i("WCMAP", "polestar focus ${a.q} (game focus $focusQid)")
                askedQid = a.q; askedAt = android.os.SystemClock.elapsedRealtime()
                post { psSync.sent(a.q, cb(a.q), System.currentTimeMillis()) }
            }
            is PolestarFocusSync.Act.Unfocus -> {
                val cb = onPushUnfocus ?: return
                android.util.Log.i("WCMAP", "polestar unfocus ${a.q} (a step with no quest in the log)")
                post { psSync.sent(0, cb(a.q), System.currentTimeMillis()) }
            }
            PolestarFocusSync.Act.None -> {}
        }
    }
    /** where the Map list's cursor counts the focus: the light blue row while it holds */
    private fun cursorFocus(): Int = if (pinHolds()) MapList.PIN else if (psHolds()) MapList.POLESTAR else shownFocus()
    private var firedFocus = Int.MIN_VALUE
    private fun fireFocus() {
        val f = shownFocus()
        if (f == firedFocus) return
        firedFocus = f
        onShownFocusChanged?.let { cb -> post { cb() } }
    }

    /** the default focus from [m]'s quests and the player's place; on a change, everything that shows the focus follows */
    private fun refreshDefault(m: JSONObject?) {
        val before = shownFocus()
        val beforeIds = trackedIds()
        defaultQid = if (focusQid != 0 || m == null) 0 else FocusDefault.pick(defaultCands(m), defaultQid, trackedOrder())
        pushDefault()
        psSyncTick()                                // ps3: every map, position and quests document
        if (shownFocus() == before) return
        cards.clear()
        orderTracked(beforeIds)
        deriveFocusTarget(m)
        deriveQuestAreas(m)
        postInvalidate()
    }

    /** the tracked quests on [m]'s map with their distance from the player in yards (to the turn-in when ready) */
    /** the tracked quests in the list's own order (trackedNo's numbers): the default when none is on the player's map */
    private fun trackedOrder(): List<Int> = trackedNo.entries.sortedBy { it.value }.map { it.key }

    private fun defaultCands(m: JSONObject): List<FocusDefault.Cand> {
        val r = rect ?: return emptyList()
        if (!r.valid) return emptyList()
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        if (px.isNaN() || py.isNaN()) return emptyList()
        val qs = m.optJSONArray("quests") ?: return emptyList()
        val out = ArrayList<FocusDefault.Cand>()
        for (i in 0 until qs.length()) {
            val q = qs.optJSONObject(i) ?: continue
            val id = q.optInt("questID", 0)
            if (id == 0 || !trackedNo.containsKey(id)) continue
            val tx = q.optDouble("tx", Double.NaN); val ty = q.optDouble("ty", Double.NaN)
            val ready = q.optBoolean("done", false) && !tx.isNaN() && !ty.isNaN()
            val qx = if (ready) tx else q.optDouble("x", Double.NaN)
            val qy = if (ready) ty else q.optDouble("y", Double.NaN)
            if (qx.isNaN() || qy.isNaN()) continue
            out.add(FocusDefault.Cand(id, hypot((qx - px) * r.width, (qy - py) * r.height)))
        }
        return out
    }
    private var askedQid = 0                             // the quest a tap asked for, until the game answers
    private var askedAt = 0L
    private val ASK_MS = 8000L
    private val BUBBLE_ART = 76f                         // UI Art: the marker art at 76 = about 48 px visible
    private val BUBBLE_HIT = MIN_TOUCH_PX / 2f           // a 112 px (48 dp) reach around its centre
    private var bubbleXY = FloatArray(32)                 // this frame's bubbles: x, y
    private var bubbleQ = IntArray(16)                   //   and their quests
    private var bubbleN = 0
    private val pRing = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3.5f }

    /**
     * The host's one way to focus a quest (Home: its focus path with every check and the WCHOME log). Null: a tap on the
     * list only centres the map on the quest, as before.
     */
    var onFocusQuest: ((questId: Int) -> Unit)? = null

    private var noteText: String? = null
    private var noteSmall = false              // the note shows on Home's small map too (the custom pin's)
    private var noteAt = 0L
    private val NOTE_MS = 3500L
    /** A short line at the top of the Map room (why a focus tap was refused). */
    fun note(text: String, small: Boolean = false) {
        noteText = text; noteAt = android.os.SystemClock.elapsedRealtime(); noteSmall = small
        postInvalidate(); postInvalidateDelayed(NOTE_MS + 50)
    }

    private fun askFocus(qid: Int) {
        if (qid == 0) return
        psRelease()                                                // ps1: another quest picked: the normal focus again
        pinRelease()                                               // ... and the custom pin's focus goes (the pin stays)
        val cb = onFocusQuest ?: return
        // already the focused quest: nothing to send - unless a newer pick still waits (fix/untrack-unfocus: picking the game's focus
        // back before the newer pick landed was swallowed here, and the game ended on the newer one)
        if (qid == focusQid && (askedQid == 0 || askedQid == qid)) return
        askedQid = qid; askedAt = android.os.SystemClock.elapsedRealtime()
        cb(qid)
        postInvalidate()
    }

    // ---- THE CONTROLLER (LATER item 5, Home's spec, 2026-09-30). While the Map room shows it holds the controller as the
    // generic guest "map" ([GuestPad]; Quests.lua q6 takes interact's shared capture for it and relays every press as
    // {"type":"guestpad","id":"map"}). [MapCursor] turns a press into what a touch would do: the D-pad walks the tracked-quest
    // list and the numbered bubbles (or pans), A focuses (the one focus path, [onFocusQuest]), X / Y zoom, B closes the filter
    // or leaves with "B" (the capture's document then takes the app Home). MainActivity calls [onShown] / [onHidden] and
    // routes the id "map" documents to [onPad] / [onGuestAck]. The guest cells ride the quests document's pad.
    private val cursor = MapCursor()
    private var padDoc: JSONObject? = null
    private var held = false
    private var lastPadN = -1
    private var bSaid = "home"
    // the hold is asked again while it has no answer ([HoldAsk]: Home's consistency pass, b74's leak to Home's bar)
    private val holdAsk = HoldAsk()
    private val holdTick = Runnable { askHold() }
    private fun askHold() {
        removeCallbacks(holdTick)
        if (!holdAsk.due()) return
        if (holdAsk.asked(guestTap(GuestPad.cells(padDoc, "map", hold = true)))) postDelayed(holdTick, HoldAsk.EVERY_MS)
    }
    private var listFirst = 0                 // the first tracked quest the list draws (it scrolls)
    private var listFits = 1                  // how many the list fitted last frame
    private var listMaxFirst = 0              // the furthest it may scroll (its last quest in view)
    private fun trackedIds(): List<Int> = tracked.map { it.optInt("id", 0) }

    // ---- THE WHOLE LIST (the user, 2026-10-16; [MapList]): the portrait above the quests, the tracked quests, then the Untracked
    // section with one tab per quest-log header, every tab closed until the player opens it. [items] is what the list draws and the
    // cursor walks; it is rebuilt when the quests document, the tracked order or the zone changes, or a tab opens / closes.
    /** A on an untracked quest: the host's way to TRACK it (QuestPad's watch). Null: A only says so. */
    var onTrackQuest: ((questId: Int) -> Unit)? = null
    /** A on the portrait: the host's way to open the game's own player menu (Quests q38). Null: A only says so. */
    var onPlayerMenu: (() -> Unit)? = null
    private var items: List<MapList.Item> = emptyList()
    private val untrackedLog = ArrayList<JSONObject>()        // the log's untracked quests, in log order
    private var portrait: JSONObject? = null                      // the quests document's `me`: name, class file, class word
    private var ownHeaders: List<String> = emptyList()         // the log headers that are the player's class or professions
    private val openTabs = HashMap<String, Boolean>()
    private var revealRow = 0                                  // a row the next layout brings into view (its tab's header with it when that fits)
    private var revealTab = 0                                  // a tab just opened: the next layout brings its section into view          // the tabs the player opened (all closed until then)
    private var listWhere: String? = null                      // the zone and subzone the tabs were sorted for
    private fun listKeys(): List<Int> = MapList.stops(items)
    private fun groupZone(key: Int): String? = (items.firstOrNull { it.key == key } as? MapList.Item.Group)?.zone

    private fun rebuildItems() {
        val m = map
        val entries = untrackedLog.map { e ->
            MapList.Entry(e.optInt("id", 0), e.optString("zone", ""), if (e.has("lv")) e.optInt("lv") else null,
                here = e.has("x") && e.has("y"))
        }
        val current = listOfNotNull(m?.optString("subzone", "")?.ifEmpty { null }, m?.optString("zone", "")?.ifEmpty { null })
        val groups = MapList.groups(entries, questsPlv, current, ownHeaders)
        val merged = psMerged()
        // pk2 (the user, 2026-11-12: "Open stays reachable on the quest's own row"): the merged quest's own row stays (PolestarMerge.listMerged)
        items = MapList.items(portrait != null && trackedKnown, trackedIds(), groups, polestar = psRow(),
            merged = PolestarMerge.listMerged(merged), psHead = psHeadOnly(), pin = CustomPin.pin != null,
            recipes = recipeRows.map { it.entry.id }, guide = guideEntry != null, task = taskKey(), members = listedMembers) { z -> openTabs[z] == true }
        // the user, 2026-11-11 ("consolidate that into one"): a selection on the quest the light blue row now stands for moves onto it
        if (merged > 0) cursor.moved(merged, MapList.POLESTAR, listKeys())
        burn.onList(items.map { it.key to questById[it.key] }, fxClock())      // the abandoned quest's row burns ([QuestBurn])
    }

    private fun toggleTab(key: Int) {
        val z = groupZone(key) ?: return
        openTabs[z] = openTabs[z] != true
        rebuildItems()
        listShow(key)
        // an opened tab shifts up into view (the user, 2026-10-16: "that section of quests should shift up to be visible instead of
        // expanding down off screen"): the list's next layout makes room for it (drawTracker)
        if (openTabs[z] == true) revealTab = key
        invalidate()
    }

    /** a quest of the log the tracker does not hold (once the tracker is known) */
    private fun untrackedQuest(id: Int): Boolean = trackedKnown && id > 0 && !trackedNo.containsKey(id) && questById[id] != null

    /**
     * AN UNTRACKED QUEST'S DISC OPENS IT IN THE LIST (the user, 2026-11-17: "when clicking on one, it does not open to the quest in the
     * left menu so its confusing on that its not tracked"): its tab opens, the list's cursor goes onto its row (brought into view, its
     * tab's header with it when that fits), its panel opens, and the host shows the list ([onListWanted]: Home's Quests page). The
     * row wears the grey disc and "Untracked" ([cardFor]). Merged with the light blue row: that row.
     */
    private fun revealInList(id: Int) {
        selectRow(id)
        openPanel(id)
        onListWanted?.invoke()
        invalidate()
    }

    /** the list's cursor onto quest [id]'s row (its tab opened when it is untracked; merged with the light blue row: that row), in view */
    private fun selectRow(id: Int) {
        if (psMerged() == id) { cursor.touched(MapList.POLESTAR, listKeys()); revealRow = MapList.POLESTAR; return }
        val z = untrackedLog.firstOrNull { it.optInt("id", 0) == id }?.optString("zone", "")?.ifEmpty { MapQuestBook.OTHER }
        if (z != null && openTabs[z] != true) { openTabs[z] = true; rebuildItems() }
        cursor.touched(id, listKeys()); revealRow = id
    }

    /**
     * the cursor came onto [key]: the portrait brings the map to the player; a tracked quest with a mark on this map comes into view;
     * a quest with none here (another zone, or an untracked one) brings the map back to the player too (b-map-glide, the user:
     * "they are just keeping the map placement where ever it just was instead of transitioning to the player location")
     */
    private fun landOn(key: Int) {
        val q = PolestarMerge.key(key, psMerged())       // the merged light blue row lands as its quest
        when {
            key == MapList.ME -> centreOnPlayer()
            MapList.isMember(key) -> memberSpot(key)?.let { (id, s) -> focusOn(s[0], s[1], id) } ?: centreOnPlayer()
            q > 0 && q in trackedNo && selectedPoint() != null -> revealSelected()
            q > 0 -> centreOnPlayer()
        }
    }

    /**
     * THE MAP GLIDES TO THE PLAYER, at this zoom (the portrait: "it should center my current position on the map"; b-map-glide: "the
     * map snaps to the player location instead of gliding smoothly"): the glide home a pan already uses ([recentreFrom], eased over
     * RECENTRE_MS toward the LIVE position), from where the view is now; at its end the view follows the player.
     */
    private fun centreOnPlayer() {
        focusRestoreZoom = Float.NaN
        zoomEase = Float.NaN
        autoZoom = false; autoZoomCur = zoom
        camAncX = Float.NaN
        panX = lastViewCx; panY = lastViewCy
        followPlayer = false
        recentreFrom = floatArrayOf(lastViewCx, lastViewCy)
        recentreStart = System.currentTimeMillis()
        invalidate()
    }

    /** a touch on a row of the list: a quest as always; the portrait centres (again: its menu); a tab opens / closes */
    private fun touchItem(it: MapList.Item) {
        when (it) {
            is MapList.Item.Tracked -> touchQuest(it.id, tracked.firstOrNull { e -> e.optInt("id", 0) == it.id })
            is MapList.Item.Me -> {
                if (cursor.shown && cursor.sel == MapList.ME) onPlayerMenu?.invoke()
                cursor.touched(MapList.ME, listKeys()); centreOnPlayer()
            }
            is MapList.Item.Group -> { cursor.touched(it.key, listKeys()); toggleTab(it.key) }
            is MapList.Item.Untracked -> { cursor.touched(it.id, listKeys()); listShow(it.id) }
            is MapList.Item.Polestar -> { cursor.touched(MapList.POLESTAR, listKeys()); if (psChoose()) onPolestarChoose?.invoke() else psPick() }
            is MapList.Item.Pin -> { cursor.touched(MapList.PIN, listKeys()); pinToggle() }
            is MapList.Item.Member -> { cursor.touched(it.key, listKeys()); memberPin(it.key) }
            // a tracked recipe: selected, and a second touch opens it (as a quest's row: the first picks it)
            is MapList.Item.Recipe -> {
                val again = cursor.shown && cursor.sel == it.key
                cursor.touched(it.key, listKeys())
                if (again) recipeOpen(it.id)
            }
            is MapList.Item.Guide -> {                   // the tracked guide: as a recipe's row
                val again = cursor.shown && cursor.sel == it.key
                cursor.touched(it.key, listKeys())
                if (again) guideOpen()
            }
            is MapList.Item.Section, is MapList.Item.PsHead -> {}
        }
        invalidate()
    }

    // ---- THE PLAYER MENU ON THE BOTTOM SCREEN ([PlayerMenu]; the user, 2026-10-16: "a replication of the menu on the bottom screen
    // basically that the controller still drives"). A on the portrait asks the game for its own player menu (Quests q41 reads it) and
    // shows it beside the list; a chosen entry goes back as its id (two digit taps) and the game's own entry runs it.
    /** the host's way to run entry [id] of the game's player menu (Quests q41's digit cells) */
    var onPlayerMenuRun: ((id: Int) -> Unit)? = null
    /** the host's way to tap column [col] of the add-on's secure "pfocus" row (Set / Clear Focus, Quests q43) */
    var onPlayerMenuSecure: ((col: Int) -> Unit)? = null
    private val pmenu = PlayerMenu()
    private val pmenuHits = ArrayList<Pair<RectF, Int>>()
    private val pmenuBox = RectF()

    /** the context radial instead of the list (the user, 2026-11-07: "no more drop down menus"): the host opens its wheel (the name) */
    var onPortraitRadial: ((String) -> Unit)? = null
    /** the wheel is open over the map module: its keys are the wheel's (it reads the controller itself) */
    var radialOpen: () -> Boolean = { false }

    private fun openPlayerMenu() {
        val ask = onPlayerMenu ?: run { note("The player menu is not on the tap pad yet"); return }
        onPortraitRadial?.let { wheel -> wheel(portrait?.optString("n", "") ?: ""); ask(); return }
        pmenu.openReading()
        ask()
        syncB(); invalidate()
    }

    private fun pmenuDid(d: PlayerMenu.Do) {
        when (d) {
            is PlayerMenu.Do.Run -> onPlayerMenuRun?.invoke(d.id) ?: note("The player menu is not on the tap pad yet")
            is PlayerMenu.Do.Secure -> onPlayerMenuSecure?.invoke(d.col) ?: note("Focus is not on the tap pad yet")
            is PlayerMenu.Do.Refused -> note(d.why)
            PlayerMenu.Do.Close, PlayerMenu.Do.None -> {}
        }
        syncB(); invalidate()
    }

    /** {"type":"pmenu"} (Quests q41): the game's player menu, as it would show it now */
    fun onPlayerMenuDoc(d: JSONObject) {
        if (!pmenu.open) return
        pmenu.onDoc(d)
        postInvalidate()
    }

    /** the game's answer to a run (guestack op "pmenurun"): only a refusal is said; true = said here (the Map's own menu is up),
     *  else the host says it (fix/abandon-runs: a wheel's refusal was said on a Map nobody saw) */
    fun onPlayerMenuRan(msg: JSONObject): Boolean {
        if (msg.optBoolean("ok") || !pmenu.open) return false
        note(msg.optString("why", "").ifEmpty { "The game did not do it" })
        return true
    }

    /**
     * [v] kept in [lo]..[hi], and no crash when the range is empty: while the map module opens or closes its field can be squeezed to
     * nothing for a frame (hi < lo) - Kotlin's coerceIn throws then (the user on 1.0.18-test3: "the game just closed for no reason";
     * the log: "Cannot coerce value to an empty range: maximum 396.0 is less than minimum 399.2798" in onDraw, the whole app down)
     */
    private fun clampSafe(v: Float, lo: Float, hi: Float): Float = if (hi >= lo) v.coerceIn(lo, hi) else (lo + hi) / 2f

    private fun drawPlayerMenu(c: Canvas, x: Float, y0: Float, yMax: Float, maxW: Float) {
        pmenuHits.clear()
        val rows = pmenu.rows()
        val rowH = 80f; val head = 64f
        val lines = if (pmenu.loading || pmenu.empty) 1 else rows.count { !(it.title && it.text == pmenu.heading()) }.coerceAtLeast(1)
        val w = min(560f, maxW)
        if (w < 200f || yMax - y0 < head + rowH) return
        pmenuBox.set(x, y0, x + w, min(yMax, y0 + 20f + head + lines * rowH + 20f))
        val inner = UiKit.menu(c, pmenuBox, solid = true)
        val hp = UiKit.bodyPaint(28f, cGold)
        val heading = (if (pmenu.depth > 0) "< " else "") + (pmenu.heading() ?: portrait?.optString("n", "") ?: "")
        c.drawText(Tr.t(ellipsize(hp, heading, inner.width() - 32f)), inner.left + 16f, inner.top + 40f, hp)
        val top0 = inner.top + head
        if (pmenu.loading || pmenu.empty) {
            val dp = UiKit.bodyPaint(24f, cDim)
            c.drawText(Tr.t(if (pmenu.loading) "Asking the game..." else "The game's menu could not be read here"), inner.left + 16f, top0 + 46f, dp)
            return
        }
        // the game's own title row is the heading already: not twice
        val shown = rows.indices.filter { !(rows[it].title && rows[it].text == pmenu.heading()) }
        val fit = ((inner.bottom - top0) / rowH).toInt().coerceAtLeast(1)
        val first = (shown.indexOf(pmenu.sel) - fit + 1).coerceIn(0, max(0, shown.size - fit))
        for (k in first until min(shown.size, first + fit)) {
            val i = shown[k]
            val e = rows[i]
            val r = RectF(inner.left, top0 + (k - first) * rowH, inner.right, top0 + (k - first + 1) * rowH)
            if (e.title) {
                val tp = UiKit.bodyPaint(22f, cDim)
                c.drawText(Tr.t(ellipsize(tp, e.text, r.width() - 32f)), r.left + 16f, r.centerY() + 8f, tp)
                continue
            }
            UiKit.menuRow(c, r, e.text + (if (e.sub != null) "  >" else ""), i == pmenu.sel, enabled = e.enabled,
                mark = if (e.checked == true) "icon_check" else null, size = 28f, menuIcon = MenuIcons.keyOf(e.key, e.text))
            pmenuHits.add(RectF(r) to i)
        }
    }

    // ---- AN UNTRACKED QUEST'S PANEL (the user, 2026-10-16: Y "opens a panel kind of like a tool tip that does not take over the
    // full space, but it shows the right half panel of what it would show in the quest log, complete with two buttons at the bottom,
    // for Share and Abandon instead of track and more"). Beside the list: the quest as the Quests room's right half words it (title in
    // its difficulty colour, level and zone, its state, the next step, the objectives, the description), scrolled with the D-pad, and
    // Share (A) and Abandon (Y) through the Quests actions. Abandon asks first, as the game does (the add-on arms it and names the
    // quest; A drops it, B keeps it). B closes the panel.
    /** A on an untracked quest: the host tracks it AND focuses it (the user: "A to track and Focus") */
    var onTrackFocusQuest: ((questId: Int) -> Unit)? = null
    var onShareQuest: ((questId: Int) -> Unit)? = null
    var onAbandonArm: ((questId: Int) -> Unit)? = null
    var onAbandonConfirm: ((questId: Int) -> Unit)? = null
    // THE BURN (the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up and disappearing";
    // [QuestBurn]): the panel's confirm names the quest; the first list without it burns its row where it stood (the rows under it
    // held), then the gap closes. A refusal (the add-on's abandon answer, ok false) forgets it. Only drawing: nothing waits on it
    private val burn = QuestBurn.Watch<Pair<Int, JSONObject?>> { it.first }
    /** the burn's clock (System.currentTimeMillis on the device; the off-device renders set it) */
    var fxClock: () -> Long = { System.currentTimeMillis() }
    /** the panel's Abandon confirm went out for quest [id]: its row burns once the game's list drops it */
    fun abandonSent(id: Int) { burn.expect(id, fxClock()) }
    /** the confirm for quest [id] never went (refused before its taps, a failed send): nothing burns */
    fun abandonRefused(id: Int) { burn.refused(id) }
    // ---- THE QUEST PANEL: the shared QuestPanel (also the Map room's: b-maproom-quests); these delegate to it
    private val qp = QuestPanel(object : QuestPanel.Host {
        override fun quest(id: Int): JSONObject? = questById[id]
        override fun tracked(id: Int): Boolean = trackedNo.containsKey(id)
        override fun colour(q: JSONObject): Int = cardFor(q).colour
        override fun party(): Boolean = questsParty
        override fun note(text: String) = this@MapView.note(text)
        override fun share(id: Int) { onShareQuest?.invoke(id) ?: this@MapView.note("Share is not on the tap pad yet") }
        override fun abandonArm(id: Int) { onAbandonArm?.invoke(id) ?: this@MapView.note("Abandon is not on the tap pad yet") }
        override fun abandonConfirm(id: Int) { onAbandonConfirm?.let { abandonSent(id); it(id) } }
        override fun changed() { syncB(); invalidate() }
        override fun redrawIn(ms: Long) { postInvalidateDelayed(ms) }
        override fun track(id: Int, on: Boolean) = panelTrack(id, on)
        override fun glyphs(): Boolean = held || padHints
        // the list's cursor on this untracked quest's own row: a tracked row keeps A Focus / X Untrack / Y Open, the other rows their own
        override fun padOnQuest(id: Int): Boolean = cursor.shown && cursor.sel == id && !trackedNo.containsKey(id)
    })
    private var panelId: Int get() = qp.id; set(v) { qp.id = v }

    /**
     * THE PANEL'S TRACK / UNTRACK (A; the user, 2026-11-17: "A for track"): the game's tracker only (QuestPad's watch / unwatch, as the
     * list's X), shown at once ([trackNow]). The panel stays on its quest, so the list's cursor, when it was on it, goes with it to its
     * new place (up into the tracked quests, or down into its tab, opened) instead of holding the place as the list's own X does.
     */
    private fun panelTrack(id: Int, on: Boolean) {
        val send = if (on) onTrackQuest else onUntrackQuest
        if (send == null) { note(if (on) "Track is not on the tap pad yet" else "Untrack is not on the tap pad yet"); return }
        if (on) playerTracked(id)                       // issue 650: the player's own track: Polestar's sync stops re-pushing
        val onIt = cursor.shown && PolestarMerge.key(cursor.sel, psMerged()) == id
        val before = listKeys()
        val beforeAt = items.indexOfFirst { it.key == id && it !is MapList.Item.Section }
        send(id)
        trackNow(id, on, false, before, beforeAt)
        if (onIt) selectRow(id)
        invalidate()
    }
    private var armedId: Int get() = qp.armedId; set(v) { qp.armedId = v }
    private var panelScroll: Float get() = qp.scroll; set(v) { qp.scroll = v }
    private var panelContentH: Float get() = qp.contentH; set(v) { qp.contentH = v }
    private val panelBox: RectF get() = qp.box
    private val panelHits: ArrayList<Pair<RectF, String>> get() = qp.hits

    private fun openPanel(id: Int) = qp.open(id)
    private fun closePanel() = qp.close()

    /** the open quest panel, for the host: Home's buff / debuff pane leaves this box to it (the panel lies above the buffs) */
    fun panelOpen(): Boolean = panelId != 0
    /** the service filter is open (Select / View): its keys are its own (Home's map controls page routes them through [hostKey]) */
    fun filterShown(): Boolean = filterOpen
    fun panelCover(): RectF? = if (panelId != 0 && !panelBox.isEmpty) RectF(panelBox) else null

    // ---- THE CURSOR IN THE QUEST BOX (the user's correction, 2026-10-17: "Right d pad was not literally supposed to show quest areas, I
    // meant that the cursor would move over onto the quest box to scroll the text or press buttons or whatever"). With the panel open
    // the cursor is on the LIST ([panelFocus] -1: the list moves as always, the panel showing the quest under it) until Right takes it
    // INTO the box: 0 its text (Up / Down scroll it). Left or B steps back out to the list; B on the list closes the panel. The buttons
    // are pressed by their own glyphs (2026-11-17: Track A, Share X, Abandon Y; QuestPanel.key) from the text, or from the list with the
    // cursor on the panel's own untracked row (any other row keeps the list's A / X / Y); no longer walked to.
    private var panelFocus: Int get() = qp.focus; set(v) { qp.focus = v }
    private fun panelKey(k: String): Boolean = qp.key(k)
    private fun panelAct(act: String) = qp.act(act)
    private fun armedNow(): Boolean = qp.armedNow()
    /** {"type":"questack"}: Abandon's arm opens the question; a share / abandon answer is said */
    fun onQuestAck(msg: JSONObject) {
        if (msg.optString("op") == "abandon" && !msg.optBoolean("ok")) burn.refused()    // the game kept it: nothing burns
        qp.onAck(msg)
    }
    private fun drawPanel(c: Canvas, x: Float, y0: Float, yMax: Float, maxW: Float) = qp.draw(c, x, y0, yMax, maxW)

    // ---- THE CURSOR'S DOTTED LINE (the user, 2026-10-16: first "Opening the map module ... highlights a dotted line slowly moving
    // towards the quest marker if it is available", then on test13: "The dotted lines to quests is only showing when first opening the
    // Map module, instead of on what ever quest I am currently highlighting (if available)"). From the player to the HIGHLIGHTED quest's
    // mark, tracked or untracked, its dots marching toward the mark, for as long as the quest is highlighted (my pick: stays on; it
    // fades in on each new quest). No line on the portrait, a tab, or a quest with no mark on this map.
    private var pathFor = 0                       // the quest the line was drawn for (a new one fades in)
    private var pathAt = 0L
    private val pPath = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val pathTmp = Path()

    /**
     * THE LINE'S ROUTE for the highlighted quest ([CursorRoute]; the user's agreed design, 2026-10-16): the nearest still-needed goal on
     * this map, else the next step of the way there (a known, connected flight master; the game's next waypoint; the map's edge).
     * Worked out again when the quest, the map document or the quests document changes (not every frame).
     */
    private fun cursorRoute(): CursorRoute.Route? {
        val q = selQuest()                              // the merged light blue row: its quest's line
        if (!cursor.shown || q <= 0) return null
        return routeFor(q)
    }

    /**
     * ONE ROUTE PER QUEST, for the cursor's line AND the focused quest's rim arrow (the user on test29: "The quest arrow is still pointing
     * way up to iron forge instead of at the tram. The dotted lines do go to the tram tho"). Worked out again when a document changes,
     * a way is learned, or every ROUTE_EVERY_MS while the player walks (the map object is updated in place by the position ticks).
     */
    private val routeCache = HashMap<Int, Pair<Any, CursorRoute.Route?>>()
    private var routeEpoch = 0
    private val ROUTE_EVERY_MS = 2000L
    // ---- QUESTTRAIL AS THE ROUTER (b-route-questtrail; Settings' "Quest tracking: QuestTrail"): the focused quest's line and rim
    // arrow follow QuestTrail's own arrow (QuestTrailBridge) while it shows one - QuestTrail's plan, its words; else the app's own
    private var qtrail: JSONObject? = null
    private var qtrailAt = Long.MIN_VALUE / 2
    private fun questTrailLive(): JSONObject? =
        qtrail?.takeIf { android.os.SystemClock.elapsedRealtime() - qtrailAt <= QuestTrailBridge.STALE_MS }

    private fun questTrailRoute(q: Int): CursorRoute.Route? {
        if (Settings.questTracking != "questtrail") return null
        // the quest of QuestTrail's step (b-qtrail-focus), else the one the game focuses, or any while nothing is
        val f = qtOrGameFocus()
        if (f > 0 && q != f) return null
        val m = map ?: return null
        val r = rect ?: return null
        if (!r.valid) return null
        val t = QuestTrailBridge.target(questTrailLive(), m.optInt("mapID", 0), m.optDouble("x", Double.NaN), m.optDouble("y", Double.NaN),
            r.width, r.height) ?: return null
        return CursorRoute.Route(CursorRoute.Kind.WAYPOINT, t.x, t.y, t.label?.let { "QuestTrail: $it" } ?: "QuestTrail")
    }

    /** QuestTrail's golden path on this map (its minimap drawing read back: Map.lua's qtrail.gp), empty when none */
    private fun qtGolden(): List<QuestTrailBridge.Piece> {
        if (Settings.questTracking != "questtrail") return emptyList()
        val o = questTrailLive()?.optJSONObject("gp") ?: return emptyList()
        val m = map ?: return emptyList(); val r = rect ?: return emptyList()
        if (!r.valid) return emptyList()
        return QuestTrailBridge.trail(o, m.optDouble("wx", Double.NaN), m.optDouble("wy", Double.NaN), r.top, r.left, r.width, r.height)
    }
    private var goldenShown = false
    /** QuestTrail's target line alone (its golden path not readable now): a plain gold stroke with dark edges, no dots, no words */
    private fun drawQtTarget(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float) {
        if (hypot(x1 - x0, y1 - y0) < 12f) return
        pGolden.pathEffect = null
        pGolden.strokeWidth = 7f; pGolden.color = Color.argb(170, 0, 0, 0); c.drawLine(x0, y0, x1, y1, pGolden)
        pGolden.strokeWidth = 4f; pGolden.color = Color.argb(220, 255, 209, 0); c.drawLine(x0, y0, x1, y1, pGolden)
    }
    private var gpWhyLogged: String? = null
    private val pGolden = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val GOLD_WALKED = Color.rgb(255, 209, 0)          // QuestTrail's gpColor default (1, 0.82, 0)
    private val GOLD_SHARED = Color.rgb(255, 227, 102)        // 40 % of the way to white (its SHARED_PALE)
    private val GOLD_LINE = Color.rgb(255, 241, 178)          // 70 % (its LINE_PALE), and thinner (its LINE_THIN)

    /**
     * QuestTrail's trail in its own look: each stretch a gold stroke with dark edges (its line_arrow texture's), paler where only others
     * walked, palest and thinner over ground nobody walked; then, past what its minimap shows, on to its [target] in faint dashes so it
     * always ends there. True = drawn.
     */
    private fun drawGolden(c: Canvas, target: CursorRoute.Route?, small: Boolean, sx: (Double) -> Float, sy: (Double) -> Float): Boolean {
        val ps = qtGolden()
        if (ps.isEmpty()) return false
        val w = if (small) 7f else 9f
        for (pass in 0..1) for (p in ps) {
            val k = if (p.kind == 2) 0.6f else 1f
            pGolden.pathEffect = null
            if (pass == 0) { pGolden.strokeWidth = w * k + 4f; pGolden.color = Color.argb(190, 0, 0, 0) }
            else { pGolden.strokeWidth = w * k; pGolden.color = when (p.kind) { 0 -> GOLD_WALKED; 1 -> GOLD_SHARED; else -> GOLD_LINE } }
            c.drawLine(sx(p.x0), sy(p.y0), sx(p.x1), sy(p.y1), pGolden)
        }
        target?.let { t ->
            val last = ps.last()
            val x0 = sx(last.x1); val y0 = sy(last.y1); val x1 = sx(t.x); val y1 = sy(t.y)
            if (hypot(x1 - x0, y1 - y0) > 12f) {
                pGolden.pathEffect = DashPathEffect(floatArrayOf(10f, 12f), 0f)
                pGolden.strokeWidth = 6f; pGolden.color = Color.argb(120, 0, 0, 0); c.drawLine(x0, y0, x1, y1, pGolden)
                pGolden.strokeWidth = 3.5f; pGolden.color = Color.argb(150, 255, 209, 0); c.drawLine(x0, y0, x1, y1, pGolden)
                pGolden.pathEffect = null
            }
        }
        return true
    }

    /** the API's planned path (should QuestTrail offer one), drawn as the line's dots; true = drawn */
    private fun drawQuestTrailPath(c: Canvas, x0: Float, y0: Float, sx: (Double) -> Float, sy: (Double) -> Float): Boolean {
        val m = map ?: return false
        if (questTrailLive()?.optJSONObject("api") == null) return false
        val p = QuestTrailBridge.path(m, m.optInt("mapID", 0)) ?: return false
        pathTmp.reset(); pathTmp.moveTo(x0, y0)
        var i = 0
        while (i + 1 < p.size) { pathTmp.lineTo(sx(p[i]), sy(p[i + 1])); i += 2 }
        drawRouteDots(c, pathTmp, 1f, android.os.SystemClock.elapsedRealtime())
        postInvalidateOnAnimation()
        return true
    }

    private fun routeFor(q: Int): CursorRoute.Route? {
        questTrailRoute(q)?.let { return it }               // QuestTrail's arrow, live: never cached
        val m = map ?: return null
        val key = listOf(System.identityHashCode(m), System.identityHashCode(questById[q]), routeEpoch,
            android.os.SystemClock.elapsedRealtime() / ROUTE_EVERY_MS)
        routeCache[q]?.let { if (it.first == key) return it.second }
        if (routeCache.size > 32) routeCache.clear()
        val route = planRoute(q, m)
        routeCache[q] = key to route
        return route
    }

    /**
     * WHERE THE GAME'S PIN GOES (b-route-waypoint): the game-focused quest's route's next way on the player's map while the route goes
     * through one; null when the route is direct, there is no game focus (a default focus is the app's own), or the player is in flight
     */
    fun routePin(): DoubleArray? = routePin0()?.let { p -> map?.let { m -> doubleArrayOf(p[0], p[1], flagDz(m, p[0], p[1])) } ?: p }
    /** [routePin]'s place on the map (0..1); routePin adds its ground height against the player's (cp20: the main marker grounded) */
    private fun routePin0(): DoubleArray? {
        fun none(why: String): DoubleArray? { pinWhy = "none: $why"; return null }
        pinMore = emptyList()
        pinRouting = false
        val m = map ?: return none("no map yet")
        if (Settings.questTracking == "polestar") return none("Quest tracking is Polestar")      // Polestar draws its own arrow (b-route-polestar)
        if (Settings.questTracking == "questtrail") return none("Quest tracking is QuestTrail")  // QuestTrail super-tracks its own pick (b-route-questtrail)
        if (Settings.questTracking == "vanilla") return none("Quest tracking is the game's own") // the game's own way: its super-track left alone (test49)
        // THE CORPSE RUN (CorpseRoute): while a ghost with the corpse on this map, the pin / compass / world marker follow the corpse
        // leg's next checkpoint (the corpse itself when the leg is straight)
        if (m.optInt("onTaxi", 0) != 1 && corpseOnMap() && !m.optDouble("x", Double.NaN).isNaN() && !m.optDouble("y", Double.NaN).isNaN()) {
            val leg = corpseLeg()
            pinWhy = if (corpseRun.bent && leg != null) "corpse: checkpoint 1 of ${leg.size - 2} on the way to your corpse (danger off)"
                else "corpse: straight to your corpse"
            pinRouting = true
            return corpseRun.next(corpseX, corpseY)
        }
        if (focusQid <= 0) return none(if (focusIsDefault()) "no game focus (the app's default focus only)" else "no focused quest")
        if (m.optInt("onTaxi", 0) == 1) return none("in flight")
        // test60: inside the quest's own area the player has arrived - no pin (the game's own objective marks show it)
        if (arrivedInFocusArea()) return none("arrived: inside quest $focusQid's area")
        val r = routeFor(focusQid) ?: return none("no route for quest $focusQid")
        pinRouting = Settings.questTracking == "safepath"          // ag5: the app routes this quest, pin or no pin
        // test48 (the user: "The tracker wants me to go off the safe path straight into mobs"): the game's pin stands on the NEXT
        // CHECKPOINT - the first bend round danger or a slope - so the top screen's arrow follows the safe way; on to the next as
        // each is passed (DangerGrid.passed). No bend: the step's own way, as before.
        dangerLeg(focusQid, r)?.let { leg ->
            val sl = shipPinLeg
            // test65: each pin's choice logged with how far ahead it stands (the closest checkpoint, never the route's end mid-route)
            val here = rect?.takeIf { it.valid }?.let { rr -> doubleArrayOf(rr.top - m.optDouble("y", Double.NaN) * rr.height, rr.left - m.optDouble("x", Double.NaN) * rr.width) }
            pinWhy = if (shipShown && sl != null && !(SafePathV2.enabled && v2Shown)) ShippedPins.pinWhy(sl, r.label ?: "the quest", shipStale, here)
                else "checkpoint: bend 1 of ${leg.size - 2} on the way to ${r.label ?: "the quest"}" + (if (SafePathV2.enabled && v2Shown) " (SafePath v2)" else "")
            // cp19: the flags after it (as the map draws them: every bend, and the step's point unless it is the goal) for the world marker
            // cp27 (Interact): the objective joins one step early on a GOAL route (the end's own point among the further two)
            // test70 (the add-on refused a flag 617 yd from the point before it): the flags stop at the map's edge (an off-map point is
            // clamped to the edge in the row's digits) and at a jump over RouteWaypoint.MORE_JUMP_YD (logged) - never one the add-on refuses
            if (leg[1][0] !in 0.0..1.0 || leg[1][1] !in 0.0..1.0) return none("the next checkpoint is off this map")
            val rr = rect?.takeIf { it.valid }
            var prev = leg[1]
            pinMore = leg.drop(2).take(RouteWaypoint.MORE_MAX).takeWhile { p ->
                val on = p[0] in 0.0..1.0 && p[1] in 0.0..1.0
                val jump = rr?.let { hypot((p[0] - prev[0]) * it.width, (p[1] - prev[1]) * it.height) } ?: 0.0
                if (on && jump > RouteWaypoint.MORE_JUMP_YD) android.util.Log.w("WCMAP", "route pin: a further flag ${jump.toInt()} yd from the point " +
                    "before it, dropped (%.4f,%.4f after %.4f,%.4f)".format(p[0], p[1], prev[0], prev[1]))
                (on && jump <= RouteWaypoint.MORE_JUMP_YD).also { prev = p }
            }.map { p -> doubleArrayOf(p[0], p[1], flagDz(m, p[0], p[1])) }
            return leg[1]
        }
        if (r.kind == CursorRoute.Kind.GOAL) return none("the route is direct (no checkpoint, no way)")
        if (r.x !in 0.0..1.0 || r.y !in 0.0..1.0) return none("the route's way is off this map")
        pinWhy = "the step: ${r.label ?: r.kind.name.lowercase()}"
        return doubleArrayOf(r.x, r.y)
    }
    /** why the pin stands where [routePin] said last (the host logs it with each tap) */
    var pinWhy = ""; private set
    /**
     * a further flag's ground height against the player's (yards; NaN unknown), for the world marker ("Try to ground them all"): the
     * terrain step's cell MEAN height there (Terrain.heightsOf: about 25 yd cells - a few yards off on a steep slope, the ground under
     * a bridge or deck) less the player's own UnitPosition z (the map doc's wz). The shipped network carries no heights (the ruling).
     */
    private fun flagDz(m: JSONObject, x: Double, y: Double): Double {
        val r = rect ?: return Double.NaN
        val hg = Terrain.heightsOf(m.optInt("mapID", 0)) ?: return Double.NaN
        val h = hg.at(r.top - y * r.height, r.left - x * r.width).toDouble()
        // cp29 (Interact: the second world marker lifted off screen, its height tens of yards off): the flag's terrain cell against the
        // PLAYER'S OWN terrain cell - not the player's z: on a deck, a floor, a bridge, in a cave the player stands yards off the
        // terrain's 25 yd cell mean under them, and that offset went into every flag. Terrain to terrain cancels it (both cell means);
        // an implausible step ([FLAG_DZ_MAX]) is "unknown"
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        val h0 = if (px.isNaN() || py.isNaN()) Double.NaN else hg.at(r.top - py * r.height, r.left - px * r.width).toDouble()
        if (h.isNaN() || h0.isNaN()) return Double.NaN
        val dz = h - h0
        return if (kotlin.math.abs(dz) > FLAG_DZ_MAX) Double.NaN else dz
    }
    /** a flag more than this above or below the player's own ground: unknown (a cell mean across a cliff, a void) */
    private val FLAG_DZ_MAX = 60.0
    /** cp19: the checkpoints after the pin's, as [routePin] found them last (this map's 0..1, and [flagDz] third; the world marker's flags) */
    var pinMore: List<DoubleArray> = emptyList(); private set
    /** ag5: [routePin] found the app ROUTING the game-focused quest (SafePath, or the corpse run), whether or not a pin goes up */
    var pinRouting = false; private set

    // ---- POLESTAR AS THE ROUTER (b-route-polestar; Settings' "Quest tracking: Polestar"): the host taps the goal to Polestar
    // (PolestarNav, Map.lua's row "pnav") and hands its route back here; the line follows Polestar's walking route for the focused
    // quest while one is live, else the app's own (and the map says why)
    val polestar = PolestarNav()
    /** the zone spots of a quest ([map, x, y, continent, wx, wy] each): the Map room's kept mapquests */
    var zoneSpots: ((Int) -> List<DoubleArray>)? = null

    /** ps2: the goal [polestarGoal] picked last (map, x, y, quest) and how much nearer another must be to take over */
    private var psGoalLast: DoubleArray? = null
    private val PS_GOAL_STICK = 1.25
    /** Polestar's goal: the focused quest's nearest still-needed goal here, else its nearest zone spot - (uiMapID, x, y), or null */
    fun polestarGoal(): DoubleArray? {
        if (Settings.questTracking != "polestar") return null
        // r1557 (the user, 2026-12-02: "I want the path back to my body to show with the polestar pathing"): while a ghost with the
        // corpse on this map, the corpse is Polestar's goal - the body first, ahead of any quest or Polestar step (CorpsePath.goal)
        map?.let { m -> CorpsePath.goal(Settings.questTracking, corpseOnMap(), m.optInt("mapID", 0), corpseX, corpseY)?.let { return it } }
        // cd1: a ghost whose corpse is off this map (another zone, a dungeon) with Polestar running the corpse run: no quest's GO
        if (ghostRun()) return null
        // the user, 2026-12-12 ("My custom pin isnt following polestar pathing"): the focused custom pin is Polestar's goal - ahead of
        // the light blue row's step and the focused quest, as on the compass (Trail.lua cp45: the player's own pick of the moment);
        // a pin Polestar cannot be given (another continent, no map spot) sends no goal, and the straight line stays
        if (pinHolds()) return pinGoal()
        // ps3: a held step with no spot of its own sends no goal (no GO, no route): Polestar guides it itself, the quest's goals are not it
        // ps4 (the user, 2026-11-11: "My current polestar objective does not give any direction on where to go"; the approved fallback):
        // ... unless its quest is in the log - then that quest's objective areas, exactly as a focused quest's; Polestar's point wins
        var q = focusQid
        if (psHolds()) when (val g = PolestarStep.guide(psStep) { questById.containsKey(it) }) {
            is PolestarStep.Guide.Point -> return doubleArrayOf(g.map.toDouble(), g.x, g.y)
            is PolestarStep.Guide.Quest -> q = g.q
            PolestarStep.Guide.None -> return null
        }
        val m = map ?: return null
        if (q <= 0 || m.optInt("onTaxi", 0) == 1) return null
        val mapId = m.optInt("mapID", 0)
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        var mq: JSONObject? = null
        m.optJSONArray("quests")?.let { qs -> for (i in 0 until qs.length()) qs.optJSONObject(i)?.let { if (it.optInt("questID", 0) == q) mq = it } }
        val goals = CursorRoute.goals(mq, questById[q], mapId)
        val r = rect
        if (goals.isNotEmpty() && mapId != 0 && !px.isNaN()) {
            val ax = r?.width ?: 1.0; val ay = r?.height ?: 1.0
            fun d(g: DoubleArray) = hypot((g[0] - px) * ax, (g[1] - py) * ay)
            val g = goals.minByOrNull { d(it) }!!
            // ps2: the goal sent last is kept while it is still one of the quest's goals and none is clearly nearer, so walking between
            // two goals does not make Polestar plan again and again (each new goal = a new plan from where the player stands)
            val last = psGoalLast?.takeIf { it[0] == mapId.toDouble() && it[3] == q.toDouble() }
            val kept = last?.let { l -> goals.firstOrNull { abs(it[0] - l[1]) < 1e-6 && abs(it[1] - l[2]) < 1e-6 } }
            val pick = if (kept != null && d(g) * PS_GOAL_STICK >= d(kept)) kept else g
            psGoalLast = doubleArrayOf(mapId.toDouble(), pick[0], pick[1], q.toDouble())
            return doubleArrayOf(mapId.toDouble(), pick[0], pick[1])
        }
        val spots = zoneSpots?.invoke(q)?.filter { it.size >= 6 } ?: return null
        if (spots.isEmpty()) return null
        val wx = m.optDouble("wx", Double.NaN); val wy = m.optDouble("wy", Double.NaN)
        val cont = r?.continent ?: -1
        val here = spots.filter { it[3].toInt() == cont }
        val best = if (here.isNotEmpty() && !wx.isNaN()) here.minByOrNull { hypot(it[4] - wx, it[5] - wy) }!! else (here.firstOrNull() ?: spots.first())
        return doubleArrayOf(best[0], best[1], best[2])
    }

    // ---- THE DANGER LAYER (b-danger-layer; the user: "map out the safe paths on maps to navigate around those, to keep me from
    // navigating into ... hostile mobs"; their picks: neutrals ignored, High by default, the tint only with the "Danger areas" filter,
    // elites x3). QuestieDB's hostile spawns on this map (DangerStore) as a DangerGrid for this character (level, faction); in
    // Vanilla the leg to the route's next point bends round it (A* + string-pull, kept while it costs at most [DANGER_STICK] more than
    // a new one, worked out again after [DANGER_MOVE_YD] of walking); under QuestTrail its route is kept and its dangerous stretches
    // are drawn red with a note (Polestar's path: none since ps2, the user's "I dont like the red dots").
    private var dGrid: DangerGrid? = null
    private var dGridMap = 0
    private var dGridKey = ""                              // the key of the grid built, or being built on the route thread
    private val legPending = HashSet<Int>()                // quests whose leg is being planned on the route thread
    private class DangerLeg(val pts: List<DoubleArray>, val tx: Double, val ty: Double, val atX: Double, val atY: Double, val k: Double)
    private val dangerLegs = HashMap<Int, DangerLeg>()
    private val DANGER_MOVE_YD = 30.0
    private val DANGER_STICK = 1.10
    private val DANGER_WARN = 1.0f                         // a stretch of another router's route this dangerous is drawn red
    private var dangerNote: String? = null

    private fun dangerGrid(): DangerGrid? {
        val m = map ?: return null
        val r = rect ?: return null
        if (!r.valid) return null
        DangerStore.check(context) { dGridKey = ""; dangerLegs.clear(); invalidate() }
        val plv = questsPlv ?: return null
        val mapId = m.optInt("mapID", 0)
        val mine = TransportRoutes.factionOf(m.optString("fac", null))
        // the ground (b-route-terrain): the zone's slope grid from the harvest, and the cells this player has walked. NEVER read or built
        // here (test56's ANRs): the files load and the grid builds on the route thread (RouteWork); this draws the last one finished
        val tg = Terrain.of(mapId)                                  // in memory, or null (asked for on the route thread)
        // the roads this device learned from the walking (b-route-roads), learned again as the walked cells grow
        Roads.relearn(200) { dGridKey = ""; invalidate() }
        // SafePath's network (b-safepath-net): the zone's first draft, made again when the learned roads change (the route thread)
        SafePath.refresh(mapId, r.continent, r.top, r.bottom, r.left, r.right, mine,
            worldOf?.let { f -> { m: Int, x: Double, y: Double -> f(m)?.let { w -> x <= w.top && x >= w.bottom && y <= w.left && y >= w.right } ?: true } })
        // the buildings (test54: "Sometimes checkpoints are going through buildings"): the interiors' placed buildings on this map, their
        // storeys' outlines in the world (b-route-buildings)
        ensurePlaces(r.continent)
        val bl = if (placesFor == r.continent) places else null
        Roads.of(mapId)                                             // asked for on the route thread when not in memory
        val key = "$mapId:$plv:$mine:${DangerStore.version}:${r.width.toInt()}:${r.height.toInt()}:${tg != null}:${Terrain.Walked.count() / 40}:" +
            "${Roads.version}:${Roads.files.version}:${Terrain.files.version}:${Terrain.buildings.version}:${bl?.size}:${SafePath.waters.version}:" +
            "${Terrain.heights.version}"
        if (key != dGridKey) {
            dGridKey = key
            val filesDir = context.filesDir
            RouteWork.run({ buildDangerGrid(mapId, plv, mine, r, bl, filesDir) }) { built ->
                if (dGridKey != key) return@run                     // a newer grid was asked for meanwhile
                dGrid = built.grid; dGridMap = mapId; dGridSnap = built.snap
                dangerLegs.clear()
                android.util.Log.i("WCMAP", built.log)
                invalidate()
            }
        }
        return dGrid?.takeIf { dGridMap == mapId }
    }

    /** [snap]: the same ground read FINE for the shipped network's attach snap (ShippedSnap.Ground: the leg's cost without the 25 yd
     *  cell's water, the WTR2 depths per vertex, the placed buildings' own room outlines), in world yards */
    /** the last grid's ground read fine for the shipped network's snap ([BuiltGrid.snap]) */
    private var dGridSnap: ShippedSnap.Ground? = null
    private class BuiltGrid(val grid: DangerGrid?, val log: String, val snap: ShippedSnap.Ground? = null)

    /** the route's grid for [mapId], on the route thread (the zone's files read here, never on the UI thread) */
    private fun buildDangerGrid(mapId: Int, plv: Int, mine: Int, r: PoiStore.Rect, bl: List<Place>?, filesDir: java.io.File): BuiltGrid {
        run {
            Terrain.Walked.init(java.io.File(filesDir, "walked.bin"))
            val tg = Terrain.of(mapId)
            val bg = Terrain.buildingsOf(mapId)
            // the water (b-safepath-water: "Pathing shouldn't be in water"): deep water a wall to the leg too, a ford dear
            val wg = SafePath.waters.get(mapId)
            Roads.of(mapId)
            val sp = DangerStore.spawns(mapId)
            val cont = r.continent
            val foot = Buildings.onMap((bl ?: emptyList()).map { p ->
                Buildings.Foot(p.ox, p.oy, p.cs, p.sn, p.levels.minOf { it.lxmin }, p.levels.maxOf { it.lxmax },
                    p.levels.minOf { it.lymin }, p.levels.maxOf { it.lymax })
            }, r)
            val cellX = DangerGrid.CELL_YD / r.width; val cellY = DangerGrid.CELL_YD / r.height
            // the leg's cost at the map's (x, y) = world (wx, wy); [wet]: with the water (the danger grid's ground) - without it, the
            // shipped network's snap reads the water itself, per vertex
            val legAt: (Double, Double, Double, Double, Boolean) -> Float = { x, y, wx, wy, wet ->
                val slope = tg?.at(wx, wy) ?: Terrain.NO_DATA
                val f0 = Terrain.legCost(tg, wx, wy, slope)   // rock fields dearer, a cell off a cliff (test12, test13)
                // the zone's border band (test54: "that Westfall quest is sending me along the mountains"): dear unless level
                val edgeYd = minOf(x * r.width, (1 - x) * r.width, y * r.height, (1 - y) * r.height)
                val f = if (edgeYd < BORDER_YD && (slope == Terrain.NO_DATA || f0 > 1f)) f0 * BORDER_COST else f0
                // every placed building's rooms (b-route-data-all: the harvest's cover grid, from the game files), and the baked interiors
                val built = maxOf(Buildings.cover(foot, x, y, cellX, cellY, r),
                    bg?.at(wx, wy)?.takeIf { it != Terrain.NO_DATA }?.let { it / 9f } ?: 0f)
                val depth = if (wet) wg?.at(wx, wy) ?: Float.NaN else Float.NaN
                when {
                    !depth.isNaN() && depth != SafePath.Water.BRIDGE && depth > SafePath.FORD_DEPTH -> Terrain.WALL
                    !depth.isNaN() && depth != SafePath.Water.BRIDGE -> maxOf(f, 1f) * SafePath.FORD_COST.toFloat()
                    built >= Buildings.WALL_COVER -> Terrain.WALL                 // a building: a wall (its doors: the start's / goal's ends)
                    f >= 3f -> f
                    built >= Buildings.PART_COVER -> f * Buildings.PART_COST
                    Roads.isRoad(mapId, wx, wy) -> f * Roads.ROAD                // a learned road: cheaper still than walked ground
                    Terrain.Walked.walked(cont, wx, wy) -> f * Terrain.Walked.WALKED
                    else -> f
                }
            }
            // world (wx north, wy west) of the map's (x, y): wx from the top, wy from the left (Terrain.at's own order). 37c02b4 passed
            // them swapped, so the grid's walls, buildings and water were read at transposed spots (found reviewing the ghost route)
            val ground: ((Double, Double) -> Float)? = { x, y -> legAt(x, y, r.top - y * r.height, r.left - x * r.width, true) }
            // the shipped network's snap: the same dry ground at the spot itself, the water per vertex, the rooms' own outlines
            val snap = ShippedSnap.Ground({ wx, wy -> legAt((r.left - wy) / r.width, (r.top - wx) / r.height, wx, wy, false) }, wg,
                if (foot.isEmpty()) null else { wx, wy -> foot.any { it.holds(wx, wy) } })
            // THE GHOST'S GROUND (CorpseRoute: walk on water, drops): read per cell only when a ghost's leg asks (DangerGrid.GhostSrc)
            val hg = Terrain.heightsOf(mapId)
            val ghostSrc = DangerGrid.GhostSrc({ x, y ->
                // world X north (top - y), world Y west (left - x): ShippedRoute's / the snap's own convention
                val wx = r.top - y * r.height; val wy = r.left - x * r.width
                val depth = wg?.at(wx, wy) ?: Float.NaN
                val slope = tg?.at(wx, wy) ?: Terrain.NO_DATA
                val built = maxOf(Buildings.cover(foot, x, y, cellX, cellY, r), bg?.at(wx, wy)?.takeIf { it != Terrain.NO_DATA }?.let { it / 9f } ?: 0f)
                when {
                    !depth.isNaN() && depth != SafePath.Water.BRIDGE && depth >= ShippedSnap.DEEP_LAVA -> Terrain.WALL     // lava (or a lake's deepest)
                    built >= Buildings.WALL_COVER -> Terrain.WALL                                                            // a building
                    !depth.isNaN() && depth != SafePath.Water.BRIDGE -> 1f                                                   // walked on
                    Terrain.legFactor(slope) >= Terrain.WALL -> DangerGrid.CLIFF                                             // dropped down
                    else -> legAt(x, y, wx, wy, false)
                }
            }, hg?.let { h -> { x, y -> h.at(r.top - y * r.height, r.left - x * r.width) } },
                wg?.let { w -> { x, y -> val d = w.at(r.top - y * r.height, r.left - x * r.width); !d.isNaN() && d != SafePath.Water.BRIDGE } })
            val g = if (sp.isEmpty() && tg == null && foot.isEmpty()) null else DangerGrid.build(sp, mine, plv, r.width, r.height, ground).withGhost(ghostSrc)
            val log = "terrain: grid for map $mapId ${if (tg != null) "present" else "missing"}; " +
                "${foot.size} buildings as walls; ${Terrain.Walked.count()} walked cells kept" +
                (Roads.of(mapId)?.let { "; roads: ${Roads.roadCells(mapId)} road cells" } ?: "")
            return BuiltGrid(g, log, snap)
        }
    }

    /** a zone's border band (yd) and its cost unless the ground there is level (Terrain.factor 1; unknown ground counts as not level) */
    private val BORDER_YD = 75.0
    private val BORDER_COST = 2.5f

    /** quest [q]'s leg to [route]'s point, bent round danger (Vanilla, "Avoid dangerous areas" not Off): the player first, the
     *  route's point last; null = straight */
    private fun dangerLeg(q: Int, route: CursorRoute.Route): List<DoubleArray>? {
        if (Settings.questTracking != "safepath") return null
        // SAFEPATH V2 (the on-device lattice): dormant, no setting (test20); only an internal flag (SafePathV2.enabled) runs it
        if (SafePathV2.enabled) safeLeg(q, route)?.let { return it.takeIf { l -> l.size > 2 } }
        // THE SHIPPED NETWORK (the user: "Ship our path network"): where the APK has this zone's network it is the route, always
        shippedLeg(q, route)?.let { return it.leg }
        // the internal fallback (no shipped network here, or its attach legs too long; the why logged): the device's own draft, the grid's
        netLeg(q, route)?.let { return it }
        return gridLeg(q, route)
    }

    /** quest [q]'s leg on the danger grid itself (no shipped network, no draft); [ghost]: the corpse run's (CorpseRoute: the ground's
     *  walls only, danger never counted) */
    private fun gridLeg(q: Int, route: CursorRoute.Route, ghost: Boolean = false): List<DoubleArray>? {
        val k = if (ghost) CorpseRoute.K else DangerGrid.strength(Settings.avoidDanger)
        if (k <= 0.0 && !ghost) return null
        val g = dangerGrid() ?: return null
        val m = map ?: return null
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        if (px.isNaN() || py.isNaN()) return null
        val ax = g.ax; val ay = g.ay
        val here = doubleArrayOf(px, py); val to = doubleArrayOf(route.x, route.y)
        val old = dangerLegs[q]
        val sameGoal = old != null && hypot((route.x - old.tx) * ax, (route.y - old.ty) * ay) <= 20.0 && old.k == k
        if (old != null && sameGoal && hypot((px - old.atX) * ax, (py - old.atY) * ay) <= DANGER_MOVE_YD) {
            if (old.pts.size <= 2) return null
            // a passed bend is gone for good (test54: "it makes me go all the way back even if I'm going the right way")
            val left = passed(listOf(here) + old.pts.drop(1), ax, ay)
            val keep = if (left == null) listOf(old.pts[0], to) else listOf(old.pts[0]) + left.drop(1)
            if (keep.size != old.pts.size) dangerLegs[q] = DangerLeg(keep, old.tx, old.ty, old.atX, old.atY, old.k)
            return left
        }
        // walked on: planned again from here, ON THE ROUTE THREAD (A* never runs in onDraw: test56's ANRs); until it is done the old way
        // still ahead is shown (or the straight line)
        if (legPending.add(q)) {
            val strength = Settings.avoidDanger
            val mapId = map?.optInt("mapID", 0) ?: 0
            RouteWork.run({ planLeg(q, g, here, to, k, if (sameGoal) old else null, strength, if (ghost) mapId else null) }) { leg ->
                legPending.remove(q)
                if (dGrid !== g) return@run                           // the grid changed meanwhile: planned again on the next frame
                if (corpseStale(q)) return@run                        // alive again meanwhile
                dangerLegs[q] = leg.first
                leg.second?.let { android.util.Log.i("WCMAP", it) }
                invalidate()
            }
        }
        return if (old != null && sameGoal && old.pts.size > 2) passed(listOf(here) + old.pts.drop(1), ax, ay) else null
    }

    // ---- SAFEPATH V2 (Settings > Map > "SafePath v2 routing"; SafePathV2): the quest's way in the player's zone on the zone's own
    // ground lattice (ClimbStep's CLB3), planned on the route thread (cancelled when a newer plan is asked for), kept while the player is
    // within SafePathV2.OFF_ROUTE_YD of the way still ahead (its passed checkpoints dropped, as the danger leg's), planned again when the
    // player strays farther, the goal moves or the zone's files change - a new way taken then only when SafePathV2.HYSTERESIS shorter
    // than the rest of the kept one - and never more than once every SafePathV2.REPLAN_MS a quest. No v2 way (no lattice yet, the goal
    // off this map, a way the final check refuses): null, the old routing's
    private class V2Leg(val world: List<DoubleArray>, val gx: Double, val gy: Double, val stamp: String, val map: Int, val reached: Boolean)
    private val v2Legs = HashMap<Int, V2Leg>()
    private val v2Gen = java.util.concurrent.ConcurrentHashMap<Int, Int>()
    private val v2At = HashMap<Int, Long>()
    private val v2None = HashMap<Int, String>()            // quest -> the stamp and goal no v2 way was found for (not asked again until they change)
    private val v2Pending = HashSet<Int>()
    /** the focused quest's way came from SafePath v2 (the pin's word) */
    private var v2Shown = false
    /** quest [q]'s v2 way to [route]'s point (the map's 0..1, the player first; two points = straight there), null = none (the old way) */
    // why v2 gave no way, logged once per change (test18: SafePath v2 left no line at all, so "off", "no level yet" and "no lattice"
    // could not be told apart)
    private var v2WhyLast = ""
    private fun v2Off(why: String): List<DoubleArray>? { if (why != v2WhyLast) { v2WhyLast = why; android.util.Log.i("WCMAP", "safepath v2: the old way ($why)") }; return null }
    private fun safeLeg(q: Int, route: CursorRoute.Route): List<DoubleArray>? {
        val m = map ?: return v2Off("no map yet")
        val r = rect ?: return v2Off("no map rect yet")
        if (!r.valid) return v2Off("the map's rect is not valid")
        if (m.optInt("onTaxi", 0) == 1) return v2Off("in flight")
        if (route.x !in 0.0..1.0 || route.y !in 0.0..1.0) return v2Off("the goal is off this map")   // outside the zone: the old routing
        val mapId = m.optInt("mapID", 0)
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        if (px.isNaN() || py.isNaN() || mapId == 0) return v2Off("no position yet")
        val plv = questsPlv ?: return v2Off("no character level yet (the quests document)")
        val mine = TransportRoutes.factionOf(m.optString("fac", null))
        SafePathV2.init(context)
        val ax = r.width; val ay = r.height
        fun world(x: Double, y: Double) = doubleArrayOf(r.top - y * ay, r.left - x * ax)
        fun onMap(w: DoubleArray) = doubleArrayOf((r.left - w[1]) / ax, (r.top - w[0]) / ay)
        val here = world(px, py); val goal = world(route.x, route.y)
        val stamp = SafePathV2.stamp(mapId, mine, plv)
        val old = v2Legs[q]?.takeIf { it.map == mapId && hypot(it.gx - goal[0], it.gy - goal[1]) <= SafePathV2.GOAL_MOVED_YD }
        // the kept way less its passed checkpoints (the player first, as the danger leg's), in the map's 0..1 and in the world
        val shown = old?.let { o -> DangerGrid.passed(listOf(doubleArrayOf(px, py)) + o.world.drop(1).map { onMap(it) }, ax, ay) ?: listOf(doubleArrayOf(px, py), onMap(o.world.last())) }
        val rest = shown?.map { world(it[0], it[1]) }
        val off = old?.let { SafePathV2.offWay(here, it.world) } ?: Double.MAX_VALUE
        val now = android.os.SystemClock.elapsedRealtime()
        val due = old == null || off > SafePathV2.OFF_ROUTE_YD || old.stamp != stamp
        val noneKey = "$stamp:${(goal[0] / SafePathV2.GOAL_MOVED_YD).toInt()}:${(goal[1] / SafePathV2.GOAL_MOVED_YD).toInt()}"
        if (due && v2None[q] != noneKey && now - (v2At[q] ?: Long.MIN_VALUE / 2) >= SafePathV2.REPLAN_MS && v2Pending.add(q)) {
            v2At[q] = now
            val gen = (v2Gen[q] ?: 0) + 1; v2Gen[q] = gen
            val toExit = route.kind == CursorRoute.Kind.EXIT
            val rect0 = MapHarvest.Rect(r.continent, r.top, r.bottom, r.left, r.right)
            val keptYd = rest?.let { SafeRoute.length(it) }
            val strayed = off > SafePathV2.OFF_ROUTE_YD
            val ctx = context.applicationContext
            android.util.Log.i("WCMAP", "safepath v2: quest $q planning on map $mapId${if (strayed) " (strayed)" else ""}")
            RouteWork.run({
                val way = try { SafePathV2.plan(ctx, mapId, rect0, mine, plv, here, goal, toExit) { v2Gen[q] != gen } } catch (e: Climb.Cancelled) { null }
                way to SafePathV2.lastWhy
            }) { (way, why) ->
                v2Pending.remove(q)
                if (v2Gen[q] != gen) return@run                                            // a newer plan was asked for meanwhile
                if (way == null) { v2None[q] = noneKey; v2Legs.remove(q) }
                else {
                    v2None.remove(q)
                    // hysteresis: on the kept way, a new one only when it is that much shorter than the kept one's rest
                    val keep = old != null && !strayed && keptYd != null && !SafePathV2.takeNew(keptYd, way.yd)
                    v2Legs[q] = if (keep) V2Leg(old!!.world, old.gx, old.gy, way.stamp, mapId, old.reached)
                                else V2Leg(way.pts, goal[0], goal[1], way.stamp, mapId, way.reached)
                }
                android.util.Log.i("WCMAP", "safepath v2: quest $q $why")
                invalidate()
            }
        }
        if (old == null) { if (q == focusQid) v2Shown = false; return null }
        if (q == focusQid) v2Shown = true
        return shown                                          // two points: straight on to the goal
    }

    // ---- THE SHIPPED NETWORK (the user, 2026-10-19: "Ship our path network"; ShippedNets, ShippedRoute): with Quest tracking SafePath,
    // the zone's shipped network is the route wherever the APK has one - the player and the goal attached by a walk over the danger
    // grid's ground (its walls, buildings, deep water; ShippedRoute.ATTACH_MAX_YD at most), the network's ways between, the detour cap.
    // Planned on the route thread; kept while the player is within SafePathV2.OFF_ROUTE_YD of the way still ahead (its passed
    // checkpoints dropped), planned again when the player strays, the goal moves or the network / grid / danger change, at most once
    // every SafePathV2.REPLAN_MS a quest. No shipped network here, or no attach within the limit: null, the older route (its why logged)
    /** [leg]: the way's checkpoints (ShippedPins: its bends and the named checkpoints on it, the passed ones dropped), world yards;
     *  [atX] / [atY] where it was planned (planned again [ShippedPins.REPLAN_YD] on), [stale] the file's "may be out of date" words */
    private class ShipLeg(val leg: ShippedPins.Leg, val gx: Double, val gy: Double, val stamp: String, val map: Int,
                          val atX: Double, val atY: Double, val stale: String?) {
        val world get() = leg.pts
        fun with(l: ShippedPins.Leg) = ShipLeg(l, gx, gy, stamp, map, atX, atY, stale)
    }
    /** [leg]: the way in the map's 0..1, the player first (null: straight on to the goal while the first plan is made) */
    private class Shipped(val leg: List<DoubleArray>?)
    private val shipLegs = HashMap<Int, ShipLeg>()
    /** a quest's kept way's UNCHECKED ENDS (ShippedRoute.Result.uncheckedFrom / uncheckedTo; the user's "Point straight at it"): its
     *  first / last stretch a plain pointer no check passed, drawn thin and dashed */
    private val shipUnchecked = HashMap<Int, Pair<Boolean, Boolean>>()
    private fun uncheckedOf(q: Int): Pair<Boolean, Boolean> = if (shipLegs[q] != null) shipUnchecked[q] ?: (false to false) else (false to false)
    private val shipPending = HashSet<Int>()
    private val shipAt = HashMap<Int, Long>()
    private val shipNone = HashMap<Int, String>()          // quest -> the stamp and goal the network gave no way for (the older route's)
    private val shipSaid = HashMap<Int, String>()
    private var shipWhyLast = ""
    /** the focused quest's way came from the shipped network (the pin's word); [shipPinLeg] its checkpoints (their names), [shipStale]
     *  its file's "may be out of date" words (the pin's log, the map's note) */
    private var shipShown = false
    private var shipPinLeg: ShippedPins.Leg? = null
    private var shipStale: String? = null
    private var shipListen = false
    private fun shipOff(q: Int, why: String): Shipped? {
        if (q == focusQid) { shipShown = false; shipPinLeg = null }
        if (why != shipWhyLast) { shipWhyLast = why; android.util.Log.i("WCMAP", "safepath net: ${if (q == CorpseRoute.KEY) "corpse" else "quest $q"} none: $why - the older route") }
        return null
    }
    // ---- LIVE AGGRO (the user, 2026-10-19: "the mobs that are randomly between me and where I am going"; LiveMobs, LiveDanger):
    // this map's QuestieDB spawns handed to the live store in world yards (once a map / danger read), its snapshot for the route
    private val shipLive = HashMap<Int, Set<Long>>()          // quest -> the point discs its kept way was planned with
    private val shipAnswered = HashMap<Int, MutableList<LiveDanger.Answered>>()   // quest -> the mobs whose forced replan found the same way
    private var liveSpawnKey = ""
    private fun liveSnap(mapId: Int, r: PoiStore.Rect, mine: Int): LiveDanger.Snapshot? {
        liveSpawns(mapId, r, mine)
        // always the snapshot, empty or not: the route's line then says "live 0 (0 mobs)" and shows the live pass runs (test45: no
        // live words at all, so an empty layer and a missing one looked the same)
        // the user's "Only if sure" (test71): the route takes the confirmed mobs only (a sure spawn snap, a fix)
        return LiveMobs.shared.snapshot(mapId, questsPlv).confirmed()
    }
    /** this map's QuestieDB spawns handed to the live store (once a map / danger read): the route's live pass (test52: a plate snaps
     *  to its spawn only once they are in) */
    private fun liveSpawns(mapId: Int, r: PoiStore.Rect, mine: Int) {
        val key = "$mapId:${DangerStore.version}:$mine:${r.width}:${r.height}:${r.top}:${r.left}"
        if (key != liveSpawnKey) {
            liveSpawnKey = key
            val ax = r.width; val ay = r.height
            LiveMobs.shared.setSpawns(mapId, DangerStore.spawns(mapId).mapIndexedNotNull { i, s -> if (s.npc == 0) null else
                LivePlace.SpawnPt(i, s.npc, r.top - s.y * ay, r.left - s.x * ax, s.minLv, s.maxLv, s.elite, mine == 0 || s.hostile and mine != 0) })
        }
    }
    /** an aggro record arrived (CompanionHost): draw, so a new mob on the way is seen within the record's second */
    fun onAggro() = invalidate()

    /** where quest [q]'s goal comes from on this map (CursorRoute.goalSource), for the route's log line */
    private fun goalWordsOf(q: Int): String {
        var mq: JSONObject? = null
        map?.optJSONArray("quests")?.let { qs -> for (i in 0 until qs.length()) qs.optJSONObject(i)?.let { if (it.optInt("questID", 0) == q) mq = it } }
        return "goal: " + CursorRoute.goalSource(mq, questById[q])
    }

    /** [ghost]: the corpse run's leg (CorpseRoute: no danger, no live aggro, no detour cap, no transports) */
    private fun shippedLeg(q: Int, route: CursorRoute.Route, ghost: Boolean = false): Shipped? {
        val m = map ?: return null
        val r = rect ?: return null
        if (!r.valid || m.optInt("onTaxi", 0) == 1) return null
        val mapId = m.optInt("mapID", 0)
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        if (px.isNaN() || py.isNaN() || mapId == 0) return null
        ShippedNets.init(context)
        if (!shipListen) { shipListen = true; context.atHostEnd(ShippedNets.files.onLoaded { invalidate() }) }   // a zone's network read: plan on it
        val mine = TransportRoutes.factionOf(m.optString("fac", null))
        val got = ShippedNets.section(mapId, mine)
            ?: return if (ShippedNets.none(mapId)) shipOff(q, "no shipped network for map $mapId") else Shipped(null)   // loading: straight meanwhile
        if (route.x !in 0.0..1.0 || route.y !in 0.0..1.0) return shipOff(q, "the goal is off map $mapId")
        val sec = got.first
        val ax = r.width; val ay = r.height
        fun world(x: Double, y: Double) = doubleArrayOf(r.top - y * ay, r.left - x * ax)
        fun onMap(w: DoubleArray) = doubleArrayOf((r.left - w[1]) / ax, (r.top - w[0]) / ay)
        val here = world(px, py); val goal = world(route.x, route.y)
        val g = dangerGrid()
        val k = if (ghost) CorpseRoute.K else DangerGrid.strength(Settings.avoidDanger)
        val stamp = "$mapId:${System.identityHashCode(sec)}:${System.identityHashCode(g)}:$k:$mine" + (if (ghost) ":ghost" else "")
        // the kept way, its passed checkpoints dropped for good (test54: never sent back to one already walked past)
        val old = shipLegs[q]?.takeIf { it.map == mapId && hypot(it.gx - goal[0], it.gy - goal[1]) <= SafePathV2.GOAL_MOVED_YD }
            ?.let { o -> val l = ShippedPins.dropPassed(o.leg, here, ::onMap, ax, ay); if (l === o.leg) o else o.with(l).also { shipLegs[q] = it } }
        val shown = old?.let { o -> listOf(doubleArrayOf(px, py)) + o.world.drop(1).map { onMap(it) } }
        val off = old?.let { SafePathV2.offWay(here, it.world) } ?: Double.MAX_VALUE
        val now = android.os.SystemClock.elapsedRealtime()
        // planned again: none yet, the network / grid / danger changed, strayed 30 yd off it, or walked 30 yd on since (kept then
        // unless the new way is SafePathV2.HYSTERESIS shorter than the kept one's rest)
        val walkedOn = old != null && hypot(here[0] - old.atX, here[1] - old.atY) >= ShippedPins.REPLAN_YD
        val strayed = off > SafePathV2.OFF_ROUTE_YD
        // LIVE AGGRO (hook): the plates' discs; a NEW mob whose disc touches the way ahead forces a replan (no 30 yd / 10% rule)
        val live = if (ghost) null else liveSnap(mapId, r, mine)      // a ghost: no live aggro either
        val forcedBy = if (old != null && live != null) LiveDanger.newOnRoute(listOf(here) + old.world.drop(1), live, shipLive[q] ?: emptySet(), goal,
            answered = shipAnswered[q] ?: emptyList()) else null
        val due = old == null || strayed || old.stamp != stamp || walkedOn || forcedBy != null
        val noneKey = "$stamp:${(goal[0] / SafePathV2.GOAL_MOVED_YD).toInt()}:${(goal[1] / SafePathV2.GOAL_MOVED_YD).toInt()}:" +
            "${(here[0] / ShippedRoute.ATTACH_STEP_YD / 6).toInt()}:${(here[1] / ShippedRoute.ATTACH_STEP_YD / 6).toInt()}"
        if (shipNone[q] == noneKey) return shipOff(q, shipSaid[q] ?: "no way on the shipped network")
        if (due && now - (shipAt[q] ?: Long.MIN_VALUE / 2) >= (if (forcedBy != null) LiveDanger.FORCE_MS else SafePathV2.REPLAN_MS) && shipPending.add(q)) {
            shipAt[q] = now
            shipLive[q] = live?.pointIds ?: emptySet()                 // LIVE AGGRO: the discs this plan knows
            val forced = forcedBy != null
            if (forced) android.util.Log.i("WCMAP", "safepath net: quest $q live: a new lv ${forcedBy!!.lv ?: "?"} mob (npc ${forcedBy.npc ?: "?"}, " +
                "${forcedBy.how.name.lowercase()}) ${forcedBy.reach.toInt()} yd round (${forcedBy.x.toInt()},${forcedBy.y.toInt()}) - the fit's " +
                "${"%.1f".format(forcedBy.r)} yd + ${forcedBy.u.toInt()} yd placement - touches the way: planned again")
            val toExit = route.kind == CursorRoute.Kind.EXIT
            val fine = dGridSnap.takeIf { g != null }
            val stale = got.second.stale
            val keptYd = old?.let { ShippedPins.restYd(it.leg, here) }
            val sameStamp = old?.stamp == stamp
            RouteWork.run({
                // the danger grid's ground (its walls: cliffs, buildings, deep water) and the character's danger, in world yards; the
                // attach snap over the same ground read fine (ShippedSnap: the water per vertex, the rooms' outlines, straight lines
                // every yard), the router's other walks over it as one cost
                val coarse: (Double, Double) -> Float = if (g == null) { _, _ -> 1f } else { x, y -> g.ground((r.left - y) / ax, (r.top - x) / ay) }
                val ground = fine?.asCost ?: coarse
                val danger: ((Double, Double) -> Float)? = if (g == null) null else { x, y -> g.at((r.left - y) / ax, (r.top - x) / ay) }
                val snapLog = java.util.Collections.synchronizedList(ArrayList<String>())
                val roadmap = ShippedRoute.roadmapOf(got.second.pack.roadmap, sec)
                val attacher = ShippedSnap.attacher(fine) { snapLog.add(it) }
                val ghostCoarse: (Double, Double) -> Float = if (g == null) { _, _ -> 1f } else { x, y -> g.ghostGround((r.left - y) / ax, (r.top - x) / ay) }
                val res = if (ghost) CorpseRoute.plan(sec, ghostCoarse, here, goal, roadmap, fine) { snapLog.add(it) }
                    else ShippedRoute.plan(sec, ground, danger, here, goal, k, toExit, roadmap = roadmap, attacher = attacher, stitchGround = fine, live = live)
                Triple(res, if (res.reached) ShippedPins.waymarks(ShippedPins.checkpoints(res.pts, ShippedPins.named(sec))) else null, snapLog.toList())
            }) { (res, leg, snapLog) ->
                shipPending.remove(q)
                if (corpseStale(q)) return@run                                  // alive again meanwhile: thrown away
                val who = if (ghost) "corpse" else "quest $q"
                for (l in snapLog.distinct()) android.util.Log.i("WCMAP", "safepath net: $who $l")
                val mark = stale?.let { "; may be out of date ($it)" } ?: ""
                // test70: the plan reproducible from this one line - the player's and the goal's map spots, and where the goal came from
                val repro = "from %.4f,%.4f to %.4f,%.4f (%s)".format(px, py, route.x, route.y, if (ghost) "the corpse" else goalWordsOf(q))
                val said = if (res.reached) "$who on map $mapId: ${res.yd.toInt()} yd, ${res.bends} bends, $repro (${res.why})$mark" else "${res.why}; $repro"
                if (res.reached && leg != null) {
                    shipNone.remove(q)
                    // the hysteresis: a replan while on the kept way takes the new one only when it is that much shorter
                    val cur = shipLegs[q]
                    // test71: a forced replan that found the same way - its mob answered (no forcing again by it); the way changed: the list goes
                    val same = forced && cur != null && sameStamp && keptYd != null && abs(res.yd - keptYd) <= LiveDanger.SAME_WAY_YD
                    if (same) {
                        shipAnswered.getOrPut(q) { ArrayList() }.add(LiveDanger.Answered(forcedBy!!.npc, forcedBy.x, forcedBy.y))
                        android.util.Log.i("WCMAP", "safepath net: $who live: the same way (${res.yd.toInt()} yd) - npc ${forcedBy.npc ?: "?"} " +
                            "at (${forcedBy.x.toInt()},${forcedBy.y.toInt()}) answered, it forces no replan again")
                    }
                    val keep = cur != null && sameStamp && (same || !ShippedPins.takeNew(keptYd, res.yd, strayed || forced))   // forced: the new way
                    if (!keep) shipAnswered.remove(q)
                    shipLegs[q] = if (keep) ShipLeg(cur!!.leg, cur.gx, cur.gy, stamp, mapId, here[0], here[1], stale)
                                  else ShipLeg(leg, goal[0], goal[1], stamp, mapId, here[0], here[1], stale)
                    if (!keep) {
                        val was = shipUnchecked[q]
                        shipUnchecked[q] = res.uncheckedFrom to res.uncheckedTo
                        if (res.unchecked && was != (res.uncheckedFrom to res.uncheckedTo)) android.util.Log.i("WCMAP", "safepath net: $who UNCHECKED " +
                            listOfNotNull(if (res.uncheckedFrom) "start (the first ${res.attachFromYd.toInt()} yd)" else null,
                                if (res.uncheckedTo) "end (the last ${res.attachToYd.toInt()} yd)" else null).joinToString(" and ") +
                            ": pointed straight, no walk on the shipped lattice from there - drawn dashed, the pin's last leg direct")
                    }
                    if (keep) android.util.Log.i("WCMAP", "safepath net: $who kept its way (${keptYd?.toInt()} yd left; the new " +
                        "${res.yd.toInt()} yd is not ${((SafePathV2.HYSTERESIS - 1) * 100).toInt()}% shorter)")
                }
                else if (shipLegs[q] != null && sameStamp && !strayed) {
                    // a walked-on replan found none from here: the kept way stays (the player is still on it)
                    shipLegs[q]?.let { c -> shipLegs[q] = ShipLeg(c.leg, c.gx, c.gy, stamp, mapId, here[0], here[1], stale) }
                }
                else { shipNone[q] = noneKey; shipLegs.remove(q); shipUnchecked.remove(q) }
                if (ghost) android.util.Log.i("WCMAP", if (res.reached) CorpseRoute.said(mapId, res.yd, "shipped network, ${res.bends} bends$mark")
                    else "safepath ghost: corpse on map $mapId: none on the shipped network ($said) - the older route")
                else if (shipSaid[q] != said) android.util.Log.i("WCMAP", if (res.reached) "safepath net: $said" else "safepath net: quest $q none: $said - the older route")
                shipSaid[q] = said
                invalidate()
            }
        }
        if (old == null) { if (q == focusQid) { shipShown = false; shipPinLeg = null }; return Shipped(null) }
        if (q == focusQid) { shipShown = true; shipPinLeg = old.leg; shipStale = old.stale }
        return Shipped(shown?.takeIf { it.size > 2 })
    }

    // ---- THE LEG ON SAFEPATH'S NETWORK (b-safepath-route): the zone's reviewed network (else its draft), from the player onto its
    // nearest way, along it, off at the way nearest the route's point (a crossing out: the network's exit there); planned on the route
    // thread, kept until the player walks [DANGER_MOVE_YD] or the goal moves, its passed bends dropped as the danger leg's are
    private val netLegs = HashMap<Int, DangerLeg>()
    private val netPending = HashSet<Int>()
    private var netSaid = HashMap<Int, String>()
    /** [ghost]: the corpse run's leg (CorpseRoute: the ways' danger shares not counted, no detour cap, the grid's ground only off it) */
    private fun netLeg(q: Int, route: CursorRoute.Route, ghost: Boolean = false): List<DoubleArray>? {
        val m = map ?: return null
        val r = rect ?: return null
        if (!r.valid) return null
        val mapId = m.optInt("mapID", 0)
        val net = SafePath.nets.get(mapId) ?: return null                // in memory, or asked for on the route thread
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        if (px.isNaN() || py.isNaN()) return null
        val ax = r.width; val ay = r.height
        val here = doubleArrayOf(px, py); val to = doubleArrayOf(route.x, route.y)
        val old = netLegs[q]
        val sameGoal = old != null && hypot((route.x - old.tx) * ax, (route.y - old.ty) * ay) <= 20.0 && old.k == net.edges.size.toDouble()
        if (old != null && sameGoal && hypot((px - old.atX) * ax, (py - old.atY) * ay) <= DANGER_MOVE_YD) {
            if (old.pts.size <= 2) return null
            return passed(listOf(here) + old.pts.drop(1), ax, ay)
        }
        if (netPending.add(q)) {
            val toExit = route.kind == CursorRoute.Kind.EXIT
            // the danger grid's leg for a goal off the network (SafePath.deviceLeg: the way taken as near as it goes, the grid's leg on)
            val dg = dangerGrid(); val dk = if (ghost) CorpseRoute.K else DangerGrid.strength(Settings.avoidDanger)
            RouteWork.run({
                // a hooked end walked straight only over level ground (the zone's slopes, when the terrain step made them)
                val clear = Terrain.of(mapId)?.let { tg -> SafePath.clearOf { x, y -> Terrain.factor(tg.at(x, y)) } }
                val offNet: ((DoubleArray, DoubleArray) -> List<DoubleArray>?)? = if (dg == null || (dk <= 0.0 && !ghost)) null else { a, b ->
                    dg.route(doubleArrayOf((r.left - a[1]) / ax, (r.top - a[0]) / ay), doubleArrayOf((r.left - b[1]) / ax, (r.top - b[0]) / ay), dk, groundOnly = ghost)
                        .map { doubleArrayOf(r.top - it[1] * ay, r.left - it[0] * ax) } }
                val w = SafePath.deviceLeg(net, r.top - py * ay, r.left - px * ax, r.top - route.y * ay, r.left - route.x * ax, toExit, clear,
                    ghost = ghost, offNet = offNet)
                w?.map { doubleArrayOf((r.left - it[1]) / ax, (r.top - it[0]) / ay) }
            }) { pts ->
                netPending.remove(q)
                if (corpseStale(q)) return@run                                  // alive again meanwhile: thrown away
                val leg = if (pts == null) listOf(here, to) else listOf(here) + pts.drop(1).dropLast(1) + listOf(pts.last())
                netLegs[q] = DangerLeg(leg, route.x, route.y, px, py, net.edges.size.toDouble())
                val said = if (pts == null) "off the network (the grid's way)" else "on the network: ${leg.size - 2} bends, " +
                    "${DangerGrid.yards(leg, ax, ay).toInt()} yd" + (if (toExit) " to its exit" else "")
                if (ghost) android.util.Log.i("WCMAP", if (pts == null) "safepath ghost: corpse on map $mapId: off the draft network (the grid's way)"
                    else CorpseRoute.said(mapId, DangerGrid.yards(leg, ax, ay), "draft network, ${leg.size - 2} bends"))
                else if (netSaid[q] != said) { netSaid[q] = said; android.util.Log.i("WCMAP", "safepath: quest $q $said (map $mapId)") }
                invalidate()
            }
            // the route thread answers soon; NO DATA meanwhile, so the grid's leg does not flash first
            if (old == null) return null
        }
        return if (old != null && old.pts.size > 2) passed(listOf(here) + old.pts.drop(1), ax, ay) else null
    }

    /** quest [q]'s leg planned from [here] to [to] on [g] (the route thread): the leg kept, and the log line when it changed */
    private fun planLeg(q: Int, g: DangerGrid, here: DoubleArray, to: DoubleArray, k: Double, old: DangerLeg?, strength: String,
                        ghostMap: Int? = null): Pair<DangerLeg, String?> {
        val ax = g.ax; val ay = g.ay
        var log: String? = null
        // the old way kept only as far as it still lies AHEAD (its passed bends dropped, never a way back to them)
        var pts = if (ghostMap != null) CorpseRoute.gridLeg(g, here, to) else g.route(here, to, k)
        if (old != null && old.pts.size > 2) {
            val kept = passed(listOf(here) + old.pts.drop(1), ax, ay) ?: listOf(here, to)
            if (ghostMap != null) { if (DangerGrid.yards(kept, ax, ay) <= DangerGrid.yards(pts, ax, ay) * DANGER_STICK) pts = kept }
            else if (g.cost(kept, k, to) <= g.cost(pts, k, to) * DANGER_STICK) pts = kept
        }
        val wasBent = old != null && old.pts.size > 2
        // the corpse run: one line a plan, its own words (no danger to speak of)
        if (ghostMap != null) return DangerLeg(pts, to[0], to[1], here[0], here[1], k) to
            CorpseRoute.said(ghostMap, DangerGrid.yards(pts, ax, ay), "the grid's ground, ${pts.size - 2} bends")
        if (pts.size > 2 || wasBent) {
            val firstMoved = !wasBent || pts.size <= 2 || hypot((pts[1][0] - old!!.pts[1][0]) * ax, (pts[1][1] - old.pts[1][1]) * ay) > 40.0
            if (firstMoved) {
                val straight = listOf(here, to)
                log = (if (pts.size > 2) "danger: quest $q bent round hostile ground: ${pts.size - 2} bends, " +
                    "detour +${(DangerGrid.yards(pts, ax, ay) - DangerGrid.yards(straight, ax, ay)).toInt()} yd, danger avoided " +
                    "${(g.cost(straight, k, to) - g.cost(pts, k, to)).toInt()} (strength $strength, radius ${DangerGrid.AGGRO_YD.toInt()} yd); " +
                    "cost: ground ${g.cost(pts, 0.0, to).toInt()} + danger ${(g.cost(pts, k, to) - g.cost(pts, 0.0, to)).toInt()} " +
                    "(straight: ground ${g.cost(straight, 0.0, to).toInt()} + danger ${(g.cost(straight, k, to) - g.cost(straight, 0.0, to)).toInt()})"
                    else "danger: quest $q straight again")
            }
        }
        return DangerLeg(pts, to[0], to[1], here[0], here[1], k) to log
    }

    /** where the way from ([x0], [y0]) to ([x1], [y1]) meets the box l..r x t..b (the start clamped into it first), or null */
    private fun rimPoint(x0: Float, y0: Float, x1: Float, y1: Float, l: Float, t: Float, r: Float, b: Float): FloatArray? {
        val ox = clampSafe(x0, l, r); val oy = clampSafe(y0, t, b)
        val dx = x1 - ox; val dy = y1 - oy
        var k = Float.MAX_VALUE
        if (dx > 0f) k = min(k, (r - ox) / dx) else if (dx < 0f) k = min(k, (l - ox) / dx)
        if (dy > 0f) k = min(k, (b - oy) / dy) else if (dy < 0f) k = min(k, (t - oy) / dy)
        return if (k == Float.MAX_VALUE || k >= 1f) null else floatArrayOf(ox + dx * k, oy + dy * k)
    }
    /** a pinned flag's distance in from the small map's edge (its pole and pennant inside, clear of the rim arrow) */
    private val RIM_FLAG_IN = 40f

    /** CHECKPOINTS REACHED (the user on test45: "At every bend I want a checkpoint flag which the arrow leads to"): a bend within
     *  [CHECKPOINT_PASS_YD] of the player is passed, the next one leads; null = no bend left */
    private fun passed(leg: List<DoubleArray>, ax: Double, ay: Double): List<DoubleArray>? = DangerGrid.passed(leg, ax, ay)
    /** the stretches' strength: to the next checkpoint, to the one after it, after that (then none; the step's own words stay) */
    private val CHECKPOINT_DIM = floatArrayOf(1f, 0.35f, 0.18f)

    /** a route of another router's ([pts], this map's 0..1) over dangerous ground: its red stretches on top, and [dangerNote] */
    private fun dangerWarn(c: Canvas, pts: List<DoubleArray>, who: String, sx: (Double) -> Float, sy: (Double) -> Float) {
        val g = dangerGrid() ?: return
        if (pts.size < 2) return
        val goal = pts.last()
        var worst = 0f; var at: DoubleArray? = null
        pathTmp.reset()
        for (i in 1 until pts.size) {
            // in pieces about a cell long, so only the dangerous stretches turn red
            val a0 = pts[i - 1]; val b0 = pts[i]
            val n = max(1, (hypot((b0[0] - a0[0]) * g.ax, (b0[1] - a0[1]) * g.ay) / DangerGrid.CELL_YD).toInt())
            for (s in 0 until n) {
                val p0 = doubleArrayOf(a0[0] + (b0[0] - a0[0]) * s / n, a0[1] + (b0[1] - a0[1]) * s / n)
                val p1 = doubleArrayOf(a0[0] + (b0[0] - a0[0]) * (s + 1) / n, a0[1] + (b0[1] - a0[1]) * (s + 1) / n)
                val pk = g.peak(p0, p1, goal)
                if (pk >= DANGER_WARN) {
                    pathTmp.moveTo(sx(p0[0]), sy(p0[1])); pathTmp.lineTo(sx(p1[0]), sy(p1[1]))
                    if (pk > worst) { worst = pk; at = doubleArrayOf((p0[0] + p1[0]) / 2, (p0[1] + p1[1]) / 2) }
                }
            }
        }
        if (at == null) return
        pPath.pathEffect = DashPathEffect(floatArrayOf(0.1f, 16f), 0f)
        pPath.strokeWidth = 7f; pPath.color = Color.rgb(230, 50, 40); c.drawPath(pathTmp, pPath)
        pPath.pathEffect = null
        // the note names the strongest hostile creature near the worst stretch
        val mapId = map?.optInt("mapID", 0) ?: 0
        val plv = questsPlv ?: 0
        val s = DangerStore.spawns(mapId).filter { DangerGrid.weight(it.minLv, it.maxLv, it.elite, plv) > 0f }
            .minByOrNull { hypot((it.x - at[0]) * g.ax, (it.y - at[1]) * g.ay) }
        dangerNote = "$who's route crosses hostile ground" + (s?.let { ": ${it.name} (Lv ${it.minLv}${if (it.maxLv != it.minLv) "-${it.maxLv}" else ""}${if (it.elite) ", elite" else ""})" } ?: "")
    }

    /** the "Danger areas" filter: the grid's dangerous cells, tinted faintly red under the markers */
    private fun drawDangerTint(c: Canvas, sx: (Double) -> Float, sy: (Double) -> Float) {
        val g = dangerGrid() ?: return
        // each dangerous cell a soft round patch, a little wider than the cell, so the camps read as areas, not squares
        val rad = abs(sx(g.cx) - sx(0.0)) * 0.8f
        for (j in 0 until g.ny) for (i in 0 until g.nx) {
            val v = g.cell(i, j)
            if (v < 0.15f) continue
            pFill.color = Color.argb((min(1f, v / 2f) * 70).toInt(), 210, 40, 30)
            c.drawCircle(sx((i + 0.5) * g.cx), sy((j + 0.5) * g.cy), rad, pFill)
        }
    }

    /** one stretch of the route's dots, at [dim] of their strength (1 = the stretch to the next checkpoint, less beyond it) */
    private fun drawStretch(c: Canvas, x0: Float, y0: Float, x1: Float, y1: Float, dim: Float, unchecked: Boolean = false) {
        pathTmp.reset(); pathTmp.moveTo(x0, y0); pathTmp.lineTo(x1, y1)
        if (unchecked) { drawUnchecked(c, dim); return }
        drawRouteDots(c, pathTmp, dim, android.os.SystemClock.elapsedRealtime())
    }

    // ---- THE ROUTE'S DOTS AND ARROWS (feat/route-arrows; the user, 2026-11-17: "on the mini map every 5 dots I want a blue arrow so
    // that its consistent"): every route's gold dots ([RouteArrows]: 16 px apart, 24 px a second toward the goal), every 5th one the
    // compass's light blue chevron (Trail.lua cp43) turned along the route at that point, moving with the dots
    private val pArrow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val arrowMeasure = PathMeasure()
    private val arrowPos = FloatArray(2)
    private val arrowTan = FloatArray(2)
    private val arrowPath = Path()

    /** [path]'s dots and arrows at [a] of their strength (0..1), the pattern where it stands at [tMs] */
    private fun drawRouteDots(c: Canvas, path: Path, a: Float, tMs: Long) = drawRouteDots(c, path, a, tMs, psBlue)
    /** r1557: [arrow] the chevrons' colour (Polestar's light blue, or the corpse path's red: CorpsePath.arrowColor) */
    private fun drawRouteDots(c: Canvas, path: Path, a: Float, tMs: Long, arrow: Int) {
        pPath.pathEffect = DashPathEffect(RouteArrows.DASH, RouteArrows.phase(tMs))
        pPath.strokeWidth = 9f; pPath.color = Color.argb((160 * a).toInt(), 0, 0, 0); c.drawPath(path, pPath)
        pPath.strokeWidth = 6f; pPath.color = Color.argb((255 * a).toInt(), Color.red(cGold), Color.green(cGold), Color.blue(cGold))
        c.drawPath(path, pPath)
        pPath.pathEffect = null
        arrowMeasure.setPath(path, false)
        val first = RouteArrows.firstArrow(tMs)
        do {
            val len = arrowMeasure.length
            var s = first - RouteArrows.PERIOD                             // (walked in place: no array per contour per frame)
            while (true) {
                s += RouteArrows.PERIOD
                if (s > len) break
                if (!arrowMeasure.getPosTan(s, arrowPos, arrowTan)) continue
                val fx = arrowTan[0]; val fy = arrowTan[1]                 // along the route (toward the goal)
                val nx = -fy; val ny = fx
                val x = arrowPos[0]; val y = arrowPos[1]
                arrowPath.reset()
                arrowPath.moveTo(x - fx * RouteArrows.BEHIND + nx * RouteArrows.HALF_W, y - fy * RouteArrows.BEHIND + ny * RouteArrows.HALF_W)
                arrowPath.lineTo(x + fx * RouteArrows.AHEAD, y + fy * RouteArrows.AHEAD)
                arrowPath.lineTo(x - fx * RouteArrows.BEHIND - nx * RouteArrows.HALF_W, y - fy * RouteArrows.BEHIND - ny * RouteArrows.HALF_W)
                pArrow.strokeWidth = RouteArrows.RIM; pArrow.color = Color.argb((217 * a).toInt(), 0, 0, 0); c.drawPath(arrowPath, pArrow)
                pArrow.strokeWidth = RouteArrows.W
                pArrow.color = Color.argb((255 * a).toInt(), Color.red(arrow), Color.green(arrow), Color.blue(arrow))
                c.drawPath(arrowPath, pArrow)
            }
        } while (arrowMeasure.nextContour())
    }

    /** an UNCHECKED stretch ([pathTmp]; the user's "Point straight at it"): thin long dashes, pale - never the safe way's moving dots */
    private fun drawUnchecked(c: Canvas, dim: Float) {
        pPath.pathEffect = DashPathEffect(floatArrayOf(14f, 12f), 0f)
        pPath.strokeWidth = 6f; pPath.color = Color.argb((140 * dim).toInt(), 0, 0, 0); c.drawPath(pathTmp, pPath)
        pPath.strokeWidth = 3f; pPath.color = Color.argb((200 * dim).toInt(), 255, 241, 178); c.drawPath(pathTmp, pPath)
        pPath.pathEffect = null
    }

    /**
     * A CHECKPOINT FLAG (the user on test45): a pole and a gold pennant standing at ([x], [y]) (the flag's foot on the point); the
     * [next] one (the arrow leads to it) full size, the later ones smaller and fainter
     */
    /**
     * A ROUTE CHECKPOINT (cp27, the user on test65: "can we make the checkpoint markers consistent on all areas?"): the world's and the
     * compass's own gold pin (MarkerArt: marker_pin.tga tinted #FFD14D over a black rim), its tip on the point; the [next] one full size,
     * the second at MarkerArt.SECOND_SIZE / SECOND_ALPHA; [alpha] the nearer one's fade (25 yd full, 0 as it is reached: test68). The
     * old pennant only while the art cannot be read
     */
    private fun drawFlag(c: Canvas, x: Float, y: Float, rank: Int, alpha: Float = 1f) {
        if (alpha <= 0f) return
        // test72 (the user: "the current checkpoint should be the old diamond, the next checkpoint should be the current icon, the rest
        // of the checkpoints on the minimap should be the flags"; "Everywhere"): rank 0 the DIAMOND centred on its point, rank 1 the
        // gold pin, every further one the pennant below. cp32's spec (Interact's art, the compass's and the world's): gold #FFD14D over
        // a black rim copy 3-4 px larger at 85 %, the diamond's bottom tip on the point
        if (rank == 0) MarkerArt.diamond(context)?.let { dm ->
            val a = (255 * alpha).toInt().coerceIn(0, 255)
            val h = DIAMOND_PX; val w = h * dm.width / dm.height
            pPin.colorFilter = rimFilter; pPin.alpha = a * 217 / 255
            c.drawBitmap(dm, null, RectF(x - w / 2f - 2f, y - h - 2f, x + w / 2f + 2f, y + 1.5f), pPin)
            pPin.colorFilter = goldFilter; pPin.alpha = a
            c.drawBitmap(dm, null, RectF(x - w / 2f, y - h, x + w / 2f, y), pPin)
            return
        }
        val next = rank <= 1
        if (next) MarkerArt.pin(context)?.let { pin ->
            val k = MarkerArt.SECOND_SIZE
            val a = (255 * alpha).toInt().coerceIn(0, 255)
            val h = PIN_PX * k; val w = h
            // the rim: a black copy 3-4 px larger at 85 %, then the gold pin
            pPin.colorFilter = rimFilter; pPin.alpha = a * 217 / 255
            c.drawBitmap(pin, null, RectF(x - w / 2f - 2f, y - h - 2f, x + w / 2f + 2f, y + 1.5f), pPin)
            pPin.colorFilter = goldFilter; pPin.alpha = a
            c.drawBitmap(pin, null, RectF(x - w / 2f, y - h, x + w / 2f, y), pPin)
            return
        }
        val k = if (next) 1f else FLAG_SIZE
        val a = ((if (next) 255 else 200) * alpha).toInt()
        val h = 38f * k
        // its shadow on the ground, the pole, the pennant (dark edge, gold fill)
        pFill.color = Color.argb(a * 90 / 255, 0, 0, 0); c.drawOval(x - 9f * k, y - 3.5f * k, x + 9f * k, y + 3.5f * k, pFill)
        pPath.pathEffect = null
        pPath.strokeWidth = 5f * k; pPath.color = Color.argb(a, 20, 14, 8); c.drawLine(x, y, x, y - h, pPath)
        pPath.strokeWidth = 2.6f * k; pPath.color = Color.argb(a, 200, 190, 170); c.drawLine(x, y, x, y - h, pPath)
        flagPath.reset()
        flagPath.moveTo(x + 1f, y - h); flagPath.lineTo(x + 24f * k, y - h + 8f * k); flagPath.lineTo(x + 1f, y - h + 16f * k); flagPath.close()
        pArrowFill.color = Color.argb(a, Color.red(cGold), Color.green(cGold), Color.blue(cGold)); c.drawPath(flagPath, pArrowFill)
        pArrowEdge.color = Color.argb(a * 220 / 255, 0, 0, 0); c.drawPath(flagPath, pArrowEdge)
    }
    private val flagPath = Path()
    private val PIN_PX = 40f
    private val DIAMOND_PX = 36f
    private val FLAG_SIZE = 0.7f                       // the further checkpoints' pennants
    private val pPin = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val goldFilter = PorterDuffColorFilter(MarkerArt.PIN_GOLD, PorterDuff.Mode.MULTIPLY)
    private val rimFilter = PorterDuffColorFilter(Color.BLACK, PorterDuff.Mode.SRC_IN)
    /** the nearer checkpoint's fade by the player's yards to it (MarkerArt.nearAlpha), 1 when the map's scale is not known */
    private fun nearFade(cp: DoubleArray, px: Double, py: Double): Float {
        val r = rect?.takeIf { it.valid } ?: return 1f
        return MarkerArt.nearAlpha(hypot((cp[0] - px) * r.width, (cp[1] - py) * r.height))
    }

    /** Polestar's live route on this continent, drawn as the line's dots (true = drawn); [arrow] the chevrons' colour (r1557: the
     *  corpse path's red, CorpsePath.ARROW_RED) */
    private fun drawPolestarRoute(c: Canvas, x0: Float, y0: Float, sx: (Double) -> Float, sy: (Double) -> Float, arrow: Int = psBlue): Boolean {
        val r = rect ?: return false
        // ps2: the walk being walked starts at the player (PolestarNav.liveRouteFrom), never back at where Polestar planned it
        val legs = polestar.liveRouteFrom(android.os.SystemClock.elapsedRealtime(), map?.optDouble("wx", Double.NaN) ?: Double.NaN,
            map?.optDouble("wy", Double.NaN) ?: Double.NaN, r.continent) ?: return false
        pathTmp.reset()
        var any = false
        for (leg in legs) {
            if (leg.cont != null && leg.cont != r.continent) continue
            var i = 0
            while (i + 1 < leg.pts.size) {
                val x = sx(r.nx(leg.pts[i + 1])); val y = sy(r.ny(leg.pts[i]))
                if (!any) { pathTmp.moveTo(x0, y0); any = true }
                pathTmp.lineTo(x, y)
                i += 2
            }
        }
        if (!any) return false
        drawRouteDots(c, pathTmp, 1f, android.os.SystemClock.elapsedRealtime(), arrow)
        // ps2 (the user, 2026-11-11: "I dont like the red dots"): no red danger dots and no "crosses hostile ground" note on Polestar's
        // path any more; the Map room's opt-in "Danger areas" filter still shows hostile ground
        postInvalidateOnAnimation()
        return true
    }

    // ---- WHERE THE PLAYER CAME FROM (b-route-no-backtrack; the user on test40: Stormwind -> Elwynn -> Stormwind ... toward Westfall):
    // the map before this one, so a route never sends them back into it toward a target elsewhere; and the way each quest's route
    // chose last ([routeKeep]: CityExits' hysteresis), logged when it changes
    private var mapNow = 0
    private var cameFrom = 0
    private val routeKeep = HashMap<Int, String>()
    private val farKeep = HashMap<Int, DoubleArray>()
    private var groupAt = 0L                                             // when [group] came (uptimeMillis; issue #30: aged out)
    /** the group's members (b-group-map) */
    private var group: List<GroupMembers.Member> = emptyList()          // each quest's spot chosen last (its hysteresis)
    private val SPOT_STICK = 1.25
    private fun noteMapChange(id: Int) {
        if (id == 0 || id == mapNow || !isZoneMap(id)) return       // test42: never a continent as "came from"
        if (mapNow != 0) cameFrom = mapNow
        mapNow = id
        routeKeep.clear()
    }

    private fun planRoute(q: Int, m: JSONObject): CursorRoute.Route? {
        val r = rect ?: return null
        if (!r.valid) return null
        val mapId = m.optInt("mapID", Int.MIN_VALUE)
        var mq: JSONObject? = null
        m.optJSONArray("quests")?.let { qs -> for (i in 0 until qs.length()) qs.optJSONObject(i)?.let { if (it.optInt("questID", 0) == q) mq = it } }
        val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
        val goals = ArrayList(CursorRoute.goals(mq, questById[q], mapId))
        // where the game's zone maps show it (the Map room's kept mapquests), carried onto this map: a goal when it falls on this map
        var far: DoubleArray? = null
        var farW: DoubleArray? = null
        val allSpots = offMapSpots?.invoke(q) ?: emptyList()
        allSpots.let { spots ->
            val pwx = m.optDouble("wx", Double.NaN); val pwy = m.optDouble("wy", Double.NaN)
            // test48 (the pin flipping every few seconds between a spot north and one south of the player): the spot chosen before
            // stays while it is no more than [SPOT_STICK] farther than the nearest
            val nearest = WorldMapModel.nearestWorld(spots, r.continent, pwx, pwy)
            val kept = farKeep[q]?.let { k -> spots.firstOrNull { it.size >= 3 && it[0] == k[0] && abs(it[1] - k[1]) < 1.0 && abs(it[2] - k[2]) < 1.0 } }
            val pick = if (nearest != null && kept != null && !pwx.isNaN() &&
                hypot(kept[1] - pwx, kept[2] - pwy) <= hypot(nearest[1] - pwx, nearest[2] - pwy) * SPOT_STICK) kept else nearest
            pick?.let { farKeep[q] = it }
            pick?.let { best ->
                val fx = r.nx(best[2]); val fy = r.ny(best[1])
                if (fx in 0.0..1.0 && fy in 0.0..1.0) { if (goals.isEmpty()) goals.add(doubleArrayOf(fx, fy)) } else { far = doubleArrayOf(fx, fy); farW = best }
            }
        }
        // the game's next waypoint is given for its focused quest only (Map.lua's stWay)
        val way = if (q == focusQid) m.optJSONObject("stWay")?.let { w ->
            val wx = w.optDouble("x", Double.NaN); val wy = w.optDouble("y", Double.NaN)
            if (wx.isNaN() || wy.isNaN()) null else doubleArrayOf(wx, wy)
        } else null
        val nodes = ArrayList<CursorRoute.Node>()
        m.optJSONArray("fly")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.let { o ->
            val x = o.optDouble("x", Double.NaN); val y = o.optDouble("y", Double.NaN)
            if (!x.isNaN() && !y.isNaN()) nodes.add(CursorRoute.Node(x, y, o.optInt("id", 0), o.optString("name", "")))
        } }
        // the map's real ways out (b-route-city-exits), from every source in turn (learned first, then measured; Track B's walking
        // paths will slot in as one more [waySources] entry)
        val ways = ArrayList<CityExits.Way>()
        // VANILLA (the user, test49: "make the old vanilla quest tracker the vanilla option"): straight at the quest - its goals
        // here, else the edge toward it; no ways, rides, flights or waypoint (SafePath has those)
        if (Settings.questTracking == "vanilla") return CursorRoute.plan(px, py, r.width, r.height, goals, far, null, null, emptyList()) { _, _ -> false }
        for (src in waySources) ways.addAll(src(mapId, r))
        // the quest only on ANOTHER continent: the rides there (b-route-rides), each with the yards on from where it lands
        if (far == null && goals.isEmpty() && allSpots.isNotEmpty() && allSpots.none { it.size >= 3 && it[0].toInt() == r.continent })
            ways.addAll(rideWays(mapId, r, allSpots))
        // back where the player came from is ruled out, unless the quest itself lies in that map
        val fw = farW
        // (#578: under the ground every way on goes up first - the Undercity's elevators are never ruled out as "back")
        val backRule = CityExits.backRule(mapId, cameFrom, fw != null && worldOf?.invoke(cameFrom)?.let { w -> w.valid && w.continent == r.continent &&
                fw[1] in w.bottom..w.top && fw[2] in w.right..w.left } == true)
        val planned = CursorRoute.plan(px, py, r.width, r.height, goals, far, way, questById[q]?.optString("wp", ""), nodes,
            ways = ways, inCity = mapId in CityExits.CITIES,
            wayName = { e ->
                if (!e.learned) e.name
                else mapName?.invoke(e.toMap)?.takeIf { it.isNotEmpty() }?.let { if (e.transport) "Ride to $it" else "To $it" }
            }, cameFrom = backRule, keep = routeKeep[q]) { i, j -> TaxiNet.connected(i, j) }
        // MORE THAN ONE WAY OUT (b-route-multihop, test51: from Elwynn to an Ironforge quest the line went north over the mountains
        // instead of Stormwind's gate, then the tram): the continent's known ways chained, when the quest is no walk from here
        // (first the chain over the shipped network, where every zone on it is shipped: shippedChainRoute; for a quest on another
        // continent too)
        val farOff = if (fw == null && goals.isEmpty()) allSpots.firstOrNull { it.size >= 3 && it[0].toInt() != r.continent } else null
        val chained = if (planned != null && planned.kind != CursorRoute.Kind.FLIGHT && planned.kind != CursorRoute.Kind.GOAL && (fw ?: farOff) != null)
            shippedChainRoute(q, mapId, r, m, (fw ?: farOff)!!) ?: fw?.let { chainRoute(q, mapId, r, m, it) } ?: planned else planned
        // the edge toward the quest only where the ground lets anyone walk out (b-route-multihop: never over a mountain border)
        // ACROSS THE ZONES (b-route-cross-zone, test58: "it still has it sending me up a mountain"): instead of the edge toward the quest,
        // the crossing a plan over the stitched zones' ground finds (both sides walkable: the road, the bridge); the edge only meanwhile
        val planned2 = if (chained?.key == "edge") (fw?.let { crossZoneRoute(q, mapId, r, m, it) } ?: walkableEdge(q, mapId, r, chained)) else chained
        // a step on the way (a gate, a tram, a flight, the edge): where the way goes on from it, for its faint continuation
        val route = planned2?.let { p -> if (p.kind != CursorRoute.Kind.GOAL && far != null) p.copy(then = far) else p }
        // the choice, logged when it changes (for the next log read: "route: chose <way> (cost) over <runner-up>")
        val k = route?.key
        if (k != null && routeKeep[q] != k) {
            android.util.Log.i("WCMAP", "route: quest $q on map $mapId (came from $cameFrom): chose ${route.why}")
            routeKeep[q] = k
        }
        return route
    }

    /**
     * The line from the player ([x0], [y0]) to the route's point ([x1], [y1]), inside the field [fl]..[fb]. A point off the field: the
     * dots run to its edge, where a small gold arrow points on and the yards stand; a step of the way (flight, waypoint, exit) wears its
     * words at the line's end.
     */
    private fun drawCursorPath(c: Canvas, qid: Int, route: CursorRoute.Route, yards: Int, x0: Float, y0: Float, x1: Float, y1: Float,
                               fl: Float, ft: Float, fr: Float, fb: Float, dim: Float = 1f) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (qid != pathFor) { pathFor = qid; pathAt = now }
        val inset = 26f
        val l = fl + inset; val t = ft + inset; val r = fr - inset; val b = fb - inset
        val inside = x1 in l..r && y1 in t..b
        var ex = x1; var ey = y1
        if (!inside) {
            // where the line leaves the field (the player clamped in first: a panned map may have the player off it too)
            val ox = clampSafe(x0, l, r); val oy = clampSafe(y0, t, b)
            val dx = x1 - ox; val dy = y1 - oy
            var k = 1f
            if (dx > 0f) k = min(k, (r - ox) / dx) else if (dx < 0f) k = min(k, (l - ox) / dx)
            if (dy > 0f) k = min(k, (b - oy) / dy) else if (dy < 0f) k = min(k, (t - oy) / dy)
            ex = ox + dx * k; ey = oy + dy * k
        }
        val len = hypot(ex - x0, ey - y0)
        val age = now - pathAt
        val a = min(1f, age / 300f)
        if (len >= 40f) {
            // the dots: 16 px apart, moving 24 px a second toward the goal, every 5th a blue arrow ([drawRouteDots])
            pathTmp.reset(); pathTmp.moveTo(x0, y0); pathTmp.lineTo(ex, ey)
            drawRouteDots(c, pathTmp, a * dim, age)
        }
        // at the edge: an arrow on along the way (not for the focused quest: the game's own rim arrow already points there)
        if (!inside && qid != shownFocus()) {
            val ang = atan2((y1 - ey).toDouble(), (x1 - ex).toDouble()).toFloat()
            c.save(); c.rotate(Math.toDegrees(ang.toDouble()).toFloat(), ex, ey)
            pathTmp.reset(); pathTmp.moveTo(ex + 14f, ey); pathTmp.lineTo(ex - 8f, ey - 11f); pathTmp.lineTo(ex - 8f, ey + 11f); pathTmp.close()
            pArrowFill.color = Color.argb((255 * a).toInt(), Color.red(cGold), Color.green(cGold), Color.blue(cGold)); c.drawPath(pathTmp, pArrowFill)
            pArrowEdge.color = Color.argb((200 * a).toInt(), 0, 0, 0); c.drawPath(pathTmp, pArrowEdge)
            c.restore()
        }
        // the words: the step's (flight / waypoint / exit) and the yards; a goal on the field needs none
        val words = listOfNotNull(route.label, if (!inside || route.kind != CursorRoute.Kind.GOAL) "$yards yd" else null).joinToString("  ·  ")
        if (words.isNotEmpty()) {
            val tp = UiKit.bodyPaint(22f, Color.argb((255 * a).toInt(), 240, 228, 200))
            val tw = tp.measureText(words)
            // set back from the end toward the player, kept inside the field
            val ux = if (len > 1f) (ex - x0) / len else 0f; val uy = if (len > 1f) (ey - y0) / len else 0f
            val back = if (inside) 46f else 96f                        // clear of the edge arrow
            val cx = clampSafe(ex - ux * back, fl + tw / 2f + 12f, fr - tw / 2f - 12f)
            val cy = clampSafe(ey - uy * back + 8f, ft + 30f, fb - 12f)
            labelBox.set(cx - tw / 2f - 10f, cy - 22f, cx + tw / 2f + 10f, cy + 8f)
            pLabelBack.color = Color.argb((190 * a).toInt(), 10, 8, 6); c.drawRoundRect(labelBox, 8f, 8f, pLabelBack)
            c.drawText(Tr.t(words), cx - tw / 2f, cy, tp)
        }
        // the dots keep moving while the map shows: about 30 frames a second is plenty for 24 px a second
        if (isShown) postInvalidateDelayed(33)
    }
    private val pArrowFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val pArrowEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 2f }
    private val pLabelBack = Paint(Paint.ANTI_ALIAS_FLAG)
    private val labelBox = RectF()

    // ---- HOME'S MAP CONTROLS (the user, 2026-11-17: "when opening the map, pressing to the right should open some map controls ...
    // tapping in the map area should also change it to the map controls. when using map controls it should function just like the map
    // room with the sticks. we need to change the map to show a High fidelity version of the whole map in that home map, so that we can
    // zoom out to see everything and zoom back in"). Home's open module has three pages (HomeMapPages); on the middle one, [controls],
    // this map takes the Map room's sticks through the room's own driver (MapStickDriver): the left stick moves the game's cursor
    // (MapReticle: the golden lines and the reticle) and the view follows it at the edges, the right stick zooms (in toward the cursor),
    // LB / RB step the zoom; A on a quest's bubble under the cursor focuses it, as its touch does. Zoomed out past the zone the Map
    // room's art takes over from the minimap tiles ([worldArt]: the world map, the continents' stitched pictures), down to the whole
    // world; every mark stays on this zone's 0..1 through the one projection, so the player's arrow, the focused quest, Polestar's
    // marks and the pins stay where they are at every zoom. Without the art (not built yet) the zoom stops at the zone, as before.

    /** the Map room's art under this map when zoomed out (the host: WorldMapRoomView's paintBackdrop / backdropRoot / backdropDone) */
    interface WorldArt {
        /** paint the art with map [zone]'s 0..1 at [zr] inside [clip]; false = nothing painted (this map keeps its own ground) */
        fun paint(c: Canvas, zone: Int, zr: RectF, clip: RectF, client: View): Boolean
        /** [paint], calling [under] with the painting's own frame on the screen (its canvas: the world's or a continent's, cut to [clip])
         *  just before it is drawn - what lies under the painting there and nowhere else ([drawPaintedStandIn]) */
        fun paintUnder(c: Canvas, zone: Int, zr: RectF, clip: RectF, client: View, under: (RectF) -> Unit): Boolean = paint(c, zone, zr, clip, client)
        /** map [zone]'s place on its root (the world, else its continent) as left, top, right, bottom of that root, or null */
        fun root(zone: Int): FloatArray?
        /** the map stopped asking (Home's module closed): the art's memory rules take over */
        fun done()
        /** the map zoomed back in to its zone (the user's pick, 2026-11-17: "Free on zoom-in"): the pictures go now; a zoom-out reads them again */
        fun release()
        /** Terrain style: each continent on map [zone]'s root as [game continent, au, bu, av, bv] (u = au + bu * worldY, v = av + bv *
         *  worldX in [zone]'s 0..1), or null (no art set read) */
        fun places(zone: Int): List<DoubleArray>? = null
        /** Terrain style: picture [key] from the room's one cache, else made by [make] off the UI thread ([client] redrawn); null meanwhile */
        fun picture(key: String, client: View, make: () -> Bitmap?): Bitmap? = null
        /** picture [key] if the cache holds it (nothing asked) */
        fun peek(key: String): Bitmap? = null
        /** the game continent whose box on map [zone]'s root (the world) holds the first of [at] (points in [zone]'s 0..1) that lies in
         *  one (the smallest box wins: an island in a continent's), [SEA] (on the world, but in no box: the sea between), or null (no art
         *  set, a root with no continents) */
        fun aim(zone: Int, at: List<FloatArray>): Int? = null
        companion object { const val SEA = -1 }
    }
    var worldArt: WorldArt? = null
    /** a touch on the open map's field (not the list, a button or a pop-out): Home's map controls page */
    var onFieldTouch: (() -> Unit)? = null
    /** a touch went down on an untracked quest's disc: the field's touch (the controls page) waits for a pan */
    private var fieldTouchHeld = false
    /** the bubble nearest ([x], [y]) within its touch is an untracked quest's (the tap test's own rule) */
    private fun untrackedUnder(x: Float, y: Float): Boolean {
        if (compact || onFocusQuest == null) return false
        var best = -1; var bestD = BUBBLE_HIT * BUBBLE_HIT
        for (i in 0 until bubbleN) {
            val dx = bubbleXY[2 * i] - x; val dy = bubbleXY[2 * i + 1] - y
            val d = dx * dx + dy * dy
            if (d <= bestD) { bestD = d; best = i }
        }
        return best >= 0 && untrackedQuest(bubbleQ[best])
    }
    /** an untracked quest's disc was picked: it is shown in the list (Home's module goes to its Quests page) */
    var onListWanted: (() -> Unit)? = null
    /** the tests: the list's first drawn row and how many fit */
    fun listWindow(): IntArray = intArrayOf(listFirst, listFits)
    /** the tests: the list's rows (their keys, in order) and the selection */
    fun listItemKeys(): List<Int> = items.map { it.key }
    fun listSel(): Int = if (cursor.shown) cursor.sel else 0
    /**
     * Home's buffs page is on (HomeMapPages.BUFFS; the user, 2026-11-17: "when toggling over to buffs the cursor reappears on polestar
     * which is misleading"): the list's cursor, its bubble's ring and its hints are not drawn, as on the controls page; the selection is
     * kept, so the quests page shows it again where it was. The controls line says only B (back to the quests).
     */
    var buffsPage = false
        set(v) { if (field != v) { field = v; invalidate() } }
    /** the tests: the list's selected row was drawn with its cursor this frame; which controls line was drawn ("list", "controls",
     *  "buffs", or "" before any) */
    var listSelDrawn = false
        private set
    /** the tests: untracked quests' discs drawn this frame */
    var untrackedDrawn = 0
        private set
    /** the tests: each quest's disc drawn this frame, its solid part across in px (UiKit.lastDiscPx), and how many discs it had */
    val discDrawn = HashMap<Int, Float>()
    val discCount = HashMap<Int, Int>()
    private fun discSeen(qid: Int) { discDrawn[qid] = UiKit.lastDiscPx; discCount[qid] = (discCount[qid] ?: 0) + 1 }
    var hintsDrawn = ""
        private set
    /** the list is not the page (the controls or the buffs): its cursor is not drawn */
    private fun listAway() = controls || buffsPage

    /** the controls line names Right's buffs page (the aura pane has a stop) */
    var controlsBuffs = false
        set(v) { if (field != v) { field = v; invalidate() } }

    /** the map controls page is on: the sticks are the map's, the list's cursor is not drawn */
    var controls = false
        set(v) {
            if (field == v) return
            field = v
            if (v) {
                // the cursor starts on the player's arrow while it is in view, else in the view's middle (the room's placeCursorStart)
                val m = map
                val px = m?.optDouble("x", Double.NaN) ?: Double.NaN
                val py = m?.optDouble("y", Double.NaN) ?: Double.NaN
                val inView = !px.isNaN() && !py.isNaN() && lastHalfX > 0f &&
                    abs(px.toFloat() - lastViewCx) <= lastHalfX && abs(py.toFloat() - lastViewCy) <= lastHalfY
                curU = if (inView) px.toFloat() else lastViewCx
                curV = if (inView) py.toFloat() else lastViewCy
                cursorShownAt = System.currentTimeMillis()
                sticks.start()
            } else {
                sticks.stop()
                // what the sticks left is a pan: walking recentres, as after a drag (the 10-07 ruling for this module)
                if (!followPlayer) map?.let {
                    panAnchorX = it.optDouble("x", panX.toDouble()).toFloat()
                    panAnchorY = it.optDouble("y", panY.toDouble()).toFloat()
                    lastDragAt = System.currentTimeMillis()
                }
            }
            invalidate()
        }
    /** the cursor in this zone's 0..1 (past it when zoomed out) */
    private var curU = 0.5f
    private var curV = 0.5f
    private var cursorShownAt = 0L
    /** the zoom this frame may go down to: the whole root (world) with the art, else the zone (1) */
    private var zoomFloor = 1f
    /** the root's bounds in this zone's 0..1 (left, top, right, bottom): the pan's and the cursor's room */
    private val rootBounds = RectF(0f, 0f, 1f, 1f)
    /** the art painted this frame (the tiles then fade over it) */
    private var worldDrew = false
    /** the art was asked for since the module opened ([worldDone] tells the art when it closes) */
    private var worldAsked = false
    private val worldZr = RectF()
    private val worldClip = RectF()

    /**
     * #584: the map module holds the controller and the game's stick catch is up (HomeView's MapHoldClaim): else the stick is the
     * game's (the character walks) and the cursor stays. True for a MapView without Home (the tests' bare map)
     */
    var sticksClaim: () -> Boolean = { true }
    /** the claim came back: the sticks' frame loops start from the stick as it is pushed now */
    fun sticksResume() = sticks.resume()
    /** the right stick may zoom now: Home says no while its Bags widget's tooltip is cut (the stick scrolls that tooltip instead) */
    var zoomClaim: () -> Boolean = { true }
    private val sticks = MapStickDriver(this, WorldMapRoomView.CURSOR_PX_S, object : MapStickDriver.Host {
        override fun sticksLive() = controls && isShown && !compact && !morphOn && !filterOpen && panelId == 0 && !pmenu.open && sticksClaim()
        override fun zoomLive() = zoomClaim()
        override fun overMarker() = bubbleUnderCursor() >= 0
        override fun moveCursor(dx: Float, dy: Float) = controlsMove(dx, dy)
        override fun zoomBy(f: Float, dtS: Float) = controlsZoom(f, min(1f, dtS * 3f))
    })

    /** the view as it shows now becomes the pan: the sticks took the wheel (as a drag / a pinch does; double-tap gives it back) */
    private fun takeWheel() {
        if (followPlayer || autoZoom || recentreFrom != null) {
            panX = lastViewCx; panY = lastViewCy
            followPlayer = false; recentreFrom = null
        }
        autoZoom = false; zoomEase = Float.NaN; focusRestoreZoom = Float.NaN; autoZoomCur = zoom
        camAncX = Float.NaN
    }

    /** one frame's cursor move ([dx], [dy] screen px): the cursor across the map, the view following it near the edges (the room's follow) */
    internal fun controlsMove(dx: Float, dy: Float) {
        if (lastFieldW <= 0f || lastFieldH <= 0f || lastHalfX <= 0f || lastHalfY <= 0f) return
        takeWheel()
        curU = (curU + dx * 2f * lastHalfX / lastFieldW).coerceIn(rootBounds.left, rootBounds.right)
        curV = (curV + dy * 2f * lastHalfY / lastFieldH).coerceIn(rootBounds.top, rootBounds.bottom)
        keepCursorInView()
        invalidate()
    }

    /** the view follows the cursor: it stays inside the part of the field the list and the controls line leave, 7.5% in (the room's 85%) */
    private fun keepCursorInView() {
        val fw = lastFieldW; val fh = lastFieldH
        if (fw <= 0f || fh <= 0f || lastHalfX <= 0f || lastHalfY <= 0f) return
        val ppuX = fw / (2f * lastHalfX); val ppuY = fh / (2f * lastHalfY)
        val visL = lastTrackPx; val visR = fw
        val visT = 0f; val visB = fh - (if (hintsOn()) HINT_BAND else 0f)
        val mx = (visR - visL) * 0.075f; val my = (visB - visT) * 0.075f
        // the cursor's spot on the field: the view's middle sits half the list's strip right of the field's (onDraw's cxView)
        val cx = fw / 2f + lastTrackPx / 2f + (curU - panX) * ppuX
        val cy = fh / 2f + (curV - panY) * ppuY
        if (cx < visL + mx) panX -= (visL + mx - cx) / ppuX else if (cx > visR - mx) panX += (cx - (visR - mx)) / ppuX
        if (cy < visT + my) panY -= (visT + my - cy) / ppuY else if (cy > visB - my) panY += (cy - (visB - my)) / ppuY
        panX = panX.coerceIn(rootBounds.left, rootBounds.right); panY = panY.coerceIn(rootBounds.top, rootBounds.bottom)
    }

    /** one frame's zoom by [f] (> 1 = in), [k] of the way toward the cursor when zooming in (the room's stick zoom) */
    internal fun controlsZoom(f: Float, k: Float) {
        takeWheel()
        zoom = (zoom * f).coerceIn(zoomFloor, ZOOM_MAX); autoZoomCur = zoom
        if (f > 1f) { panX += (curU - panX) * k; panY += (curV - panY) * k }
        keepCursorInView()
        invalidate()
    }

    /** a key on the controls page (Home routes the page's moves; Select / View and the filter's keys go through [hostKey]) */
    fun controlsKey(k: String) {
        when (k) {
            "PADLSHOULDER", "PADRSHOULDER" -> {
                takeWheel()
                zoom = (if (k == "PADRSHOULDER") zoom * 1.6f else zoom / 1.6f).coerceIn(zoomFloor, ZOOM_MAX); autoZoomCur = zoom
                keepCursorInView()
            }
            // A: the quest's bubble under the cursor, as its touch (select + focus); on an empty spot the custom pin (CustomPin), on the
            // pin itself its clearing; a flight point under it: nothing, as before
            "PAD1" -> {
                val b = bubbleUnderCursor()
                if (b >= 0) touchQuest(bubbleQ[b], null)
                else if (controls && !cursorX.isNaN()) pinPress(cursorX, cursorY, curU, curV, thing = travelUnder(cursorX, cursorY))
            }
        }
        invalidate()
    }

    /** the bubble under the cursor (an index into this frame's bubbles), -1 = none */
    private fun bubbleUnderCursor(): Int {
        if (!controls || onFocusQuest == null || cursorX.isNaN()) return -1
        var best = -1; var bestD = BUBBLE_HIT * BUBBLE_HIT
        for (i in 0 until bubbleN) {
            val dx = bubbleXY[2 * i] - cursorX; val dy = bubbleXY[2 * i + 1] - cursorY
            val d = dx * dx + dy * dy
            if (d <= bestD) { bestD = d; best = i }
        }
        return best
    }
    /** the cursor on the screen, this frame (onDraw) */
    private var cursorX = Float.NaN
    private var cursorY = Float.NaN

    /** the tests: the cursor (zone 0..1), the zoom and its floor, the art painted this frame (1 / 0), the sticks read (1 / 0) */
    fun controlsState(): FloatArray = floatArrayOf(curU, curV, zoom, zoomFloor, if (worldDrew) 1f else 0f, if (sticks.running) 1f else 0f,
        if (terrainDrew) 1f else 0f)

    /** Home's module closed: the art is told (its memory rules), the sticks stop */
    fun worldDone() {
        controls = false
        worldAsked = false; worldArt?.done()               // always: a zoom-in already let the pictures go, but a low-memory pause ends here
        // the next opening starts on the module's own framing, not out on the world (its art is let go now)
        if (zoom < 0.999f) {
            zoom = 1f; autoZoomCur = 1f; autoZoom = true; followPlayer = true; recentreFrom = null; camAncX = Float.NaN
            zoomEase = Float.NaN; focusRestoreZoom = Float.NaN
        }
    }

    /** Settings > Performance > Home map: full detail (by the Thor model unless set): off = no art, no zoom past the zone */
    var worldFull: () -> Boolean = { runCatching { Settings.homeMapFull }.getOrDefault(false) }
    /**
     * Settings > Performance > Map style when zoomed out (the user, 2026-11-17: "on the high fidelity map, I dont think that I want the
     * transition to the map overlay, it would be really great if we just kept it as high fidelity there or made it an option toggle"):
     * true = Terrain (the default): past the zone the minimap's own terrain goes on all the way out, at lower levels (TerrainOverview);
     * false = Painted (the Map room's art fades in, as 1.0.34's test build). Terrain needs the minimap step's index for this zone's
     * continent; without it the painted art stands in. Home's map only: the Map room's parchment is the game's world map (its identity).
     */
    var worldTerrain: () -> Boolean = { runCatching { Settings.homeMapTerrain }.getOrDefault(true) }
    /** the terrain was drawn this frame (the tests) */
    private var terrainDrew = false
    /** the setting turned off while the art was in use: it is let go at once, as on a close */
    private var worldWasFull = false
    private fun worldFull(): Boolean {
        val on = worldFull.invoke()
        if (worldWasFull && !on && worldAsked) { worldAsked = false; worldArt?.done() }
        worldWasFull = on
        return on
    }

    private val pTerrain = Paint(Paint.FILTER_BITMAP_FLAG)
    private val terrainDst = RectF()
    private val terrainSrc = Rect()

    /**
     * Terrain style zoomed out past the zone: the deep sea, then each continent of the root's terrain (TerrainOverview's levels, through
     * the Map room's one cache) at its place - this zone's continent through this map's own rect (as the close tiles: no seam), the others
     * through their world assignments ([WorldArt.places]). A level not made yet shows the coarser one the cache holds, cut to its part.
     * The close tiles draw over it as before. False = nothing could be placed (the painted art stands in).
     */
    private fun drawTerrainOut(c: Canvas, wa: WorldArt, mapId: Int, rT: PoiStore.Rect, left: Float, top: Float, fw: Float, fh: Float,
                               cxView: Float, cyView: Float, halfX: Float, halfY: Float): Boolean {
        val conts = contsOut(wa, mapId, rT) ?: return false
        c.save()
        c.clipRect(left, top, left + fw, top + fh)
        pFill.color = WaterDepth.DEEP
        c.drawRect(left, top, left + fw, top + fh, pFill)
        val u0 = cxView - halfX; val v0 = cyView - halfY
        val pxU = fw / (2f * halfX); val pxV = fh / (2f * halfY)
        fun sxU(u: Double) = (left + (u - u0) * pxU).toFloat()
        fun syV(v: Double) = (top + (v - v0) * pxV).toFloat()
        val adt = MinimapTiles.ADT
        // the sea round each continent's ADTs by depth first (WaterDepth's field: a coast's gradient runs on past the last picture into
        // the deep colour), NOT cut to its box: a box can end a few hundred yards off a coast, and the shallows' glow stopped there in a
        // straight line (the world zoom-out); the pictures of every land then go over all the seas
        drawSeaPictures(c, conts, left, top, u0.toDouble(), v0.toDouble(), pxU, pxV) { cont -> WaterDepth.field(cont, this) }
        for (p in conts) {
            val cont = p[0].toInt()
            if (!TerrainOverview.has(cont)) {
                // 2026-11-17 ("zooming in on the other continent the screen goes black"): the continent under the view, or the player's,
                // with no terrain built on the phone yet is its own painted picture (the Map room's art, cut to its box), never the bare
                // sea. Only those two (review: every land with no terrain - Zephras Isle has no minimap at all - put the painted pictures
                // on every world zoom-out, +11 MB in the room's shared cache, and the island as a framed sheet on the terrain)
                if (p.size >= 9 && (cont == terrainAim || cont == rT.continent)) {
                    otherClip.set(maxOf(left, sxU(p[5])), maxOf(top, syV(p[6])), minOf(left + fw, sxU(p[7])), minOf(top + fh, syV(p[8])))
                    if (otherClip.width() > 0f && otherClip.height() > 0f && wa.paint(c, mapId, worldZr, otherClip, this)) paintedConts++
                }
                continue
            }
            val au = p[1]; val bu = p[2]; val av = p[3]; val bv = p[4]
            c.save()
            if (p.size >= 9) c.clipRect(sxU(p[5]), syV(p[6]), sxU(p[7]), syV(p[8]))     // its box on the world
            // an ADT's size on the screen, the level that is sharp enough for it
            val adtPx = (adt * kotlin.math.abs(bu) * pxU).toFloat()
            val level = TerrainOverview.level(adtPx)
            val n = TerrainOverview.span(level)
            // the view in this continent's world yards (wy from u, wx from v), then the ADT columns / rows, then the level's pictures
            val wyA = (u0 - au) / bu; val wyB = (u0 + 2.0 * halfX - au) / bu
            val wxA = (v0 - av) / bv; val wxB = (v0 + 2.0 * halfY - av) / bv
            val colA = 32 - maxOf(wyA, wyB) / adt; val colB = 32 - minOf(wyA, wyB) / adt
            val rowA = 32 - maxOf(wxA, wxB) / adt; val rowB = 32 - minOf(wxA, wxB) / adt
            val oc0 = maxOf(0, floor(colA / n).toInt()); val oc1 = minOf(64 / n - 1, floor(colB / n).toInt())
            val or0 = maxOf(0, floor(rowA / n).toInt()); val or1 = minOf(64 / n - 1, floor(rowB / n).toInt())
            if (oc1 < oc0 || or1 < or0 || (oc1 - oc0 + 1) * (or1 - or0 + 1) > TERRAIN_TILES_MAX) { c.restore(); continue }
            for (oc in oc0..oc1) for (or in or0..or1) {
                if (!TerrainOverview.has(cont, level, oc, or)) continue
                // the picture's world edges: west wy = (32 - oc*n) * adt, north wx = (32 - or*n) * adt
                val wyW = (32 - oc * n) * adt; val wyE = (32 - (oc + 1) * n) * adt
                val wxN = (32 - or * n) * adt; val wxS = (32 - (or + 1) * n) * adt
                terrainDst.set(sxU(au + bu * wyW) - 0.5f, syV(av + bv * wxN) - 0.5f, sxU(au + bu * wyE) + 0.5f, syV(av + bv * wxS) + 0.5f)
                terrainDst.sort()
                val b = wa.picture(TerrainOverview.key(cont, level, oc, or), this) { TerrainOverview.make(cont, level, oc, or) }
                if (b != null) { c.drawBitmap(b, null, terrainDst, pTerrain); terrainPictures++; continue }
                // THE ZOOM-OUT GLITCH (the user, 2026-11-17: "When zoomed out all of the way on the map the land masses glitch and disappear
                // and all I see is teal in the shape of the land"): zooming OUT, each coarser level is still being made (or was let go on
                // the last zoom-in) when it is first wanted, and the fallback looked only for a COARSER one - none in the cache on the way
                // out - so only the depth field's sea picture showed, its land cells the shallows' teal. Now: the same picture made
                // before / after the field (its other key), the nearest coarser level, then the finer level's four (what the way out
                // has in the cache); under all of them the sea picture is the continent itself (its land the art's: WaterDepth.sea)
                if (terrainFallback(c, wa, cont, level, oc, or)) terrainFallbacks++

            }
            // ANOTHER continent seen close (past level 1's own px an ADT): its own minimap tiles over its levels, as the player's
            // continent's close tiles (which go through this map's own rect: the loop in onDraw); from its own folder only
            if (cont != rT.continent && adtPx > TerrainOverview.TILE / 2f && MinimapTiles.has(cont)) {
                val tc0 = maxOf(0, floor(colA).toInt()); val tc1 = minOf(63, floor(colB).toInt())
                val tr0 = maxOf(0, floor(rowA).toInt()); val tr1 = minOf(63, floor(rowB).toInt())
                val nT = (tc1 - tc0 + 1) * (tr1 - tr0 + 1)
                if (tc1 >= tc0 && tr1 >= tr0 && nT in 1..SMALL_TILES_MAX) {
                    val sample = if (nT <= QUARTER_TILES_MAX) 4 else 8
                    val full = 2.0 * halfX / kotlin.math.abs(bu) <= TILE_MAX_YD
                    for (row in tr0..tr1) for (col in tc0..tc1) {
                        terrainDst.set(sxU(au + bu * (32 - col) * adt) - 0.5f, syV(av + bv * (32 - row) * adt) - 0.5f,
                            sxU(au + bu * (31 - col) * adt) + 0.5f, syV(av + bv * (31 - row) * adt) + 0.5f)
                        terrainDst.sort()
                        MinimapTiles.get(cont, col, row, sample) { invalidate() }?.let { c.drawBitmap(it, null, terrainDst, pTerrain); otherTiles++ }
                        if (full) MinimapTiles.get(cont, col, row) { invalidate() }?.let { c.drawBitmap(it, null, terrainDst, pTerrain); otherTiles++ }
                    }
                }
            }
            c.restore()
        }
        c.restore()
        return true
    }
    /** the continents to draw zoomed out ([drawTerrainOut], [drawPaintedStandIn]): [continent, au, bu, av, bv, (box l, t, r, b)] - u = au +
     *  bu * world Y, v = av + bv * world X on this map - the largest land first; null = no places (the art set not read) */
    private fun contsOut(wa: WorldArt, mapId: Int, rT: PoiStore.Rect): List<DoubleArray>? {
        val places = wa.places(mapId) ?: return null
        // (review 2, 2026-11-17: zoomed in just off the other continent's coast the minimap's own water - near-black, (0, 4, 8) - and the
        // deep sea filled 92% of the field: the black screen again. Now every picture's water is repainted by depth when it is made, and
        // the sea is WaterDepth's navy-teal, never black)
        if (TerrainOverview.dir == null) TerrainOverview.dir = context.cacheDir
        val conts = ArrayList<DoubleArray>(places.size + 1)
        // this zone's continent by its own rect: u = (left - wy) / width, v = (top - wx) / height; its box (the world's) from its place
        val own = places.firstOrNull { it.size >= 9 && it[0].toInt() == rT.continent }
        conts.add(doubleArrayOf(rT.continent.toDouble(), rT.left / rT.width, -1.0 / rT.width, rT.top / rT.height, -1.0 / rT.height) +
            (own?.copyOfRange(5, 9) ?: DoubleArray(0)))
        for (p in places) if (p.size >= 5 && p[0].toInt() != rT.continent && p[2] != 0.0 && p[4] != 0.0) conts.add(p)
        // the largest land first, the smallest over it (an island inside a continent's frame: feat/map-skyborn's "smallest box wins"); a
        // land's size by its yards (|1 / bu| x |1 / bv| of its map's ADT grid is the same scale for all: the world's yards)
        val size = HashMap<Int, Int>()
        for (p in conts) size[p[0].toInt()] = TerrainOverview.index()?.get(p[0].toInt())?.size ?: 0
        conts.sortByDescending { size[it[0].toInt()] ?: 0 }
        return conts
    }

    /** each continent's depth-field picture (WaterDepth: the continent itself at 8 px an ADT, its ocean by depth) at its place on the
     *  field, not cut to its box; [fieldOf] = the field to use for a continent (null = none) */
    private fun drawSeaPictures(c: Canvas, conts: List<DoubleArray>, left: Float, top: Float, u0: Double, v0: Double, pxU: Float, pxV: Float,
                                fieldOf: (Int) -> WaterDepth.Field?) {
        val adt = MinimapTiles.ADT
        fun sxU(u: Double) = (left + (u - u0) * pxU).toFloat()
        fun syV(v: Double) = (top + (v - v0) * pxV).toFloat()
        for (p in conts) {
            val cont = p[0].toInt()
            if (!TerrainOverview.has(cont)) continue
            val f = fieldOf(cont) ?: continue
            val sb = f.sea ?: continue
            val au = p[1]; val bu = p[2]; val av = p[3]; val bv = p[4]
            seaDst.set(sxU(au + bu * (32 - f.c0) * adt), syV(av + bv * (32 - f.r0) * adt),
                sxU(au + bu * (32 - f.c0 - f.w / WaterDepth.FIELD_PX) * adt), syV(av + bv * (32 - f.r0 - f.h / WaterDepth.FIELD_PX) * adt))
            seaDst.sort()
            c.drawBitmap(sb, null, seaDst, pTerrain); seaPictures++
        }
    }

    /**
     * PAINTED, ITS PICTURES STILL BEING DECODED (review of 5f9835a1; the user, 2026-11-17: "When zoomed out all of the way on the map the
     * land masses glitch and disappear"): the Map room's art decodes each picture on first use - the world's painting when the view first
     * reaches the world, a continent's on the first frame past the zone, all again after a zoom-in let them go - and until it landed the
     * room drew a plain parchment square (the world: no continents, up to 16 frames of the zoom-sequence test), black (Eastern Kingdoms'
     * first frame out: a patch of close tiles) or a stepped patchwork (Kalimdor: zones' art over parchment). Under the painting now: the
     * continents' depth-field pictures (the land in its true shape and the minimap's colours, its ocean by depth: the player's continent's
     * is in memory for the tiles' repaint anyway; another continent's only if its field is already built - none is made for this); the
     * painting covers them wherever it has landed (the room leaves out its parchment square while it paints Home's backdrop). Drawn by the
     * room ([WorldArt.paintUnder]) inside the painting's frame only.
     */
    private fun drawPaintedStandIn(c: Canvas, wa: WorldArt, mapId: Int, rT: PoiStore.Rect, frame: RectF, cxView: Float, cyView: Float,
                                   halfX: Float, halfY: Float, left: Float, top: Float, fw: Float, fh: Float) {
        if (frame.width() <= 0f || frame.height() <= 0f) return
        val conts = contsOut(wa, mapId, rT) ?: return
        c.save()
        // (only inside the painting's own frame: past it the field stays as the painting leaves it - the depth pictures' ocean showed
        // there as navy strips along a continent's painted edge)
        c.clipRect(frame)
        drawSeaPictures(c, conts, left, top, (cxView - halfX).toDouble(), (cyView - halfY).toDouble(), fw / (2f * halfX), fh / (2f * halfY)) { cont ->
            if (cont == rT.continent) WaterDepth.field(cont, this) else WaterDepth.peek(cont)
        }
        c.restore()
    }

    /** a terrain picture not made yet: the nearest the cache holds instead ([drawTerrainOut]); true = something drawn */
    private fun terrainFallback(c: Canvas, wa: WorldArt, cont: Int, level: Int, oc: Int, or: Int): Boolean {
        fun peek(l: Int, x: Int, y: Int): Bitmap? = wa.peek(TerrainOverview.key(cont, l, x, y)) ?: wa.peek(TerrainOverview.keyOther(cont, l, x, y))
        peek(level, oc, or)?.let { c.drawBitmap(it, null, terrainDst, pTerrain); return true }
        var up = level + 1
        while (up <= TerrainOverview.LEVEL_MAX) {
            val k = 1 shl (up - level)
            val cb = peek(up, oc / k, or / k)
            if (cb != null) {
                val part = TerrainOverview.TILE / k
                terrainSrc.set((oc % k) * part, (or % k) * part, (oc % k) * part + part, (or % k) * part + part)
                c.drawBitmap(cb, terrainSrc, terrainDst, pTerrain); return true
            }
            up++
        }
        if (level <= TerrainOverview.LEVEL_MIN) return false
        // the finer level's four quarters (half a pixel of overlap as the pictures have)
        var any = false
        val l = terrainDst.left; val t = terrainDst.top; val hw = terrainDst.width() / 2f; val hh = terrainDst.height() / 2f
        for (dc in 0..1) for (dr in 0..1) {
            val fb = peek(level - 1, oc * 2 + dc, or * 2 + dr) ?: continue
            terrainQuarter.set(l + dc * hw, t + dr * hh, l + (dc + 1) * hw, t + (dr + 1) * hh)
            c.drawBitmap(fb, null, terrainQuarter, pTerrain); any = true
        }
        return any
    }
    private val terrainQuarter = RectF()
    /** the tests: this frame's terrain pictures drawn as wanted, and those drawn from another level / key while it is made */
    var terrainPictures = 0
        private set
    var terrainFallbacks = 0
        private set
    private val otherClip = RectF()
    /** this frame's continent under the view (WorldArt.aim; [WorldArt.SEA], or MIN_VALUE = not known) */
    private var terrainAim = Int.MIN_VALUE
    /** the tests: this frame's continents painted for want of terrain, and another continent's close minimap tiles drawn */
    var paintedConts = 0
        private set
    var otherTiles = 0
        private set
    /** the tests: this frame's depth-field sea pictures drawn (WaterDepth: the gradient past the last tile, no edge at the boxes) */
    var seaPictures = 0
        private set
    /** the tests: the continent under the view is not the player's this frame (its art, not the player's close tiles) */
    var otherContDrawn = false
        private set

    /** the art's share over the minimap tiles at zoom [z]: none at the whole zone and closer, all of it from half the zone out */
    private fun worldShare(z: Float): Float { val t = ((1f - z) / 0.5f).coerceIn(0f, 1f); return t * t * (3f - 2f * t) }

    /** this frame's zoom floor and root bounds (the full map): the whole world with the art, else the zone */
    private fun worldFrame(mapId: Int, fw: Float, fh: Float) {
        val r = if (mapId != 0 && worldFull()) worldArt?.root(mapId) else null
        val rc = rect
        if (r == null || r[2] - r[0] <= 0f || r[3] - r[1] <= 0f || fw <= 0f || fh <= 0f) { zoomFloor = 1f; rootBounds.set(0f, 0f, 1f, 1f); return }
        val pw = r[2] - r[0]; val ph = r[3] - r[1]
        rootBounds.set(-r[0] / pw, -r[1] / ph, (1f - r[0]) / pw, (1f - r[1]) / ph)
        // the zone's share of the root's width / height, in this view's own x / y extents (onDraw's halfY rule)
        val ky = if (rc != null && rc.valid) rc.width.toFloat() / rc.height.toFloat() * (fh / fw) else (1002f / 668f) * (fh / fw)
        zoomFloor = min(1f, min(pw, ph * ky))
    }

    // ---- THE CONTROLS LINE (the user, 2026-09-30: "we still need to add the one line to the bottom with the focus controlls and
    // stuff for that screen"): the kit's hints (UiKit.hints: glyph + word, as the bar's "A Open  B Back"), on a slim band along the
    // field's bottom, while the map holds the controller (the Map room's guest, or a host that says so with [padHints]). The
    // buttons and the scale label stand above the band while it shows.
    /** a host that holds the controller itself (Home's full map) shows the controls line with this */
    var padHints = false
        set(v) { if (field != v) { field = v; invalidate() } }
    private val HINT_BAND = 62f
    // during Home's close the line keeps showing (fading with the rest) if it showed when the close began; Home lets go of
    // the controller as it starts closing
    private fun hintsOn(): Boolean =
        if (morphOn && !morphOpening) morphHints else (!compact || morphOn) && (held || padHints)
    private fun glyph(k: String): String = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> when (k) {
            "a" -> "ltr_a"; "b" -> "ltr_b"; "x" -> "ltr_x"; "y" -> "ltr_y"; "lb" -> "ltr_lshoulder"; "rb" -> "ltr_rshoulder"
            "right" -> "ltr_right"; "left" -> "ltr_left"; else -> "ltr_up" }
        CastSettings.ButtonLayout.PLAYSTATION -> when (k) {
            "a" -> "shp_cross"; "b" -> "shp_circle"; "x" -> "shp_square"; "y" -> "shp_triangle"; "lb" -> "shp_lshoulder"
            "rb" -> "shp_rshoulder"; "right" -> "shp_right"; "left" -> "shp_left"; else -> "shp_up" }
        else -> when (k) {
            "a" -> "rev_a"; "b" -> "rev_b"; "x" -> "rev_x"; "y" -> "rev_y"; "lb" -> "rev_lshoulder"; "rb" -> "rev_rshoulder"
            "right" -> "gen_right"; "left" -> "gen_left"; else -> "gen_up" }
    }

    private fun drawPadHints(c: Canvas, left: Float, top: Float, fw: Float, fh: Float) {
        hintsDrawn = "list"
        val band = RectF(left, top + fh - HINT_BAND, left + fw, top + fh)
        pFill.color = Color.argb(175, 8, 6, 4)
        c.drawRect(band, pFill)
        pFill.color = Color.argb(200, 120, 96, 52)
        c.drawRect(band.left, band.top, band.right, band.top + 1.5f, pFill)
        val cy = band.centerY()
        if (filterOpen) { UiKit.hints(c, band.right - 24f, cy, glyph("lb") to "", glyph("rb") to "Tabs", glyph("b") to "Close"); return }
        if (pmenu.open) { UiKit.hints(c, band.right - 24f, cy, glyph("up") to "Select", glyph("a") to "Choose", glyph("b") to "Back"); return }
        if (stepChoice.open) { UiKit.hints(c, band.right - 24f, cy, glyph("a") to "Select", glyph("b") to "Close"); return }
        if (panelId != 0) {
            // the panel's buttons carry A / X / Y (the user, 2026-11-17): the line says only the moves and B
            val hp = when {
                armedNow() -> arrayOf(glyph("b") to "Cancel")
                panelFocus < 0 -> arrayOf(glyph("up") to "Select", glyph("right") to "Quest box", glyph("b") to "Close")
                else -> arrayOf(glyph("up") to "Scroll", glyph("left") to "List", glyph("b") to "Back")
            }
            UiKit.hints(c, band.right - 24f, cy, *hp); return
        }
        // the map controls page (HomeMapPages): the sticks, A on a bubble under the cursor, the pages either side, B back to the list
        if (controls) {
            hintsDrawn = "controls"
            val under = bubbleUnderCursor()
            val act = if (under < 0) (if (cursorX.isNaN()) null else CustomPin.pressWord(travelUnder(cursorX, cursorY), pinUnder(cursorX, cursorY), pinCan()))
                else if (trackedKnown && !trackedNo.containsKey(bubbleQ[under])) "Open" else HomeMapPages.FOCUS_WORD
            val hp = HomeMapPages.hints(controlsBuffs, act).map { (b, w) ->
                (when (b) { "lstick" -> "gen_lstick"; "rstick" -> MapRoomKeys.ZOOM_GLYPH; else -> glyph(b) }) to w }
            UiKit.hints(c, band.right - 24f, cy, *hp.toTypedArray()); return
        }
        // the buffs page: the list's keys are not live (its row hints would point at the Polestar row): B back to the quests only
        if (buffsPage) { hintsDrawn = "buffs"; UiKit.hints(c, band.right - 24f, cy, glyph("b") to HomeMapPages.BACK_WORD); return }
        // only what does something on the map right now (UI Art / the user's clutter rule)
        val ids = trackedIds()
        val sel = if (cursor.shown && cursor.sel != 0 && ids.contains(cursor.sel)) cursor.sel else 0
        val q = if (sel != 0) tracked.firstOrNull { it.optInt("id", 0) == sel } else null
        val pairs = ArrayList<Pair<String, String>>()
        val stops = listKeys()
        val at = if (cursor.shown && stops.contains(cursor.sel)) cursor.sel else 0
        if (stops.size > 1) pairs.add(glyph("up") to "Select")
        when {
            at == MapList.ME -> if (onPlayerMenu != null) pairs.add(glyph("a") to "Menu")
            at == MapList.POLESTAR -> {
                // pm3 (the user's pick, 2026-11-16: "Yes, match the Map room"): A Choose (pg1 / D4) or Focus / Unfocus, X Polestar
                // (the menu), Y Skip (the Next / Previous step choice), each only while it opens; merged or not
                for ((b, w) in PolestarSkip.rowHints(psHolds() && !pinHolds(), psChoose(), psMenuCan(), stepChoice.can(),
                        back = psHolds() && psStep?.looking == true && psMenu?.canStep() == true)) pairs.add(glyph(b) to w)
            }
            // the custom pin's row: A Focus / Unfocus, X Clear pin (X removes a row, as Untrack on a quest)
            at == MapList.PIN -> { pairs.add(glyph("a") to (if (pinHolds()) "Unfocus" else "Focus")); pairs.add(glyph("x") to CustomPin.CLEAR_WORD) }
            // a party member's row: A puts the custom pin on them (on them already: A clears it)
            MapList.isMember(at) -> pairs.add(glyph("a") to (if (memberPinned(at)) CustomPin.CLEAR_WORD else CustomPin.SET_WORD))
            // a tracked recipe's row: A opens it in the Professions room, X untracks it (as on a quest)
            MapList.isRecipe(at) -> { if (onRecipeOpen != null) pairs.add(glyph("a") to "Open"); pairs.add(glyph("x") to "Untrack") }
            at == MapList.GUIDE -> { if (onGuideOpen != null) pairs.add(glyph("a") to "Open"); pairs.add(glyph("x") to "Untrack") }
            MapList.isGroup(at) -> pairs.add(glyph("a") to (if (openTabs[groupZone(at)] == true) "Close" else "Open"))
            at > 0 && at in MapList.untracked(items) -> {
                if (onTrackFocusQuest != null) pairs.add(glyph("a") to "Track & focus")
                if (onTrackQuest != null) pairs.add(glyph("x") to "Track")
                pairs.add(glyph("y") to "Open")
            }
        }
        if (sel != 0) {
            if (sel != (if (pinHolds()) MapList.PIN else if (psHolds()) MapList.POLESTAR else focusQid)) pairs.add(glyph("a") to "Focus")
            else if (onUnfocusQuest != null) pairs.add(glyph("a") to "Unfocus")
            if (onUntrackQuest != null) pairs.add(glyph("x") to "Untrack")
            pairs.add(glyph("y") to "Open")                       // the quest's panel, as on an untracked quest
        }
        pairs.add(glyph("b") to "Back")
        UiKit.hints(c, band.right - 24f, cy, *pairs.toTypedArray())
    }

    // ---- ONLY TRACKED QUESTS ON THE MAP (the user, 2026-09-30: "Untracked quests should not appear in the map module at all"):
    // a quest of the map document's `quests` (the whole log on this map) is drawn -- its bubble or dot, its "?", its area, its
    // pull on the framing, the rim arrow -- only while it is in the game's tracker. Until the quests document has arrived the
    // tracker is unknown and every quest shows, so the map is never blank for want of it.
    private var trackedKnown = false
    private fun shownQuest(qid: Int): Boolean = !trackedKnown || trackedNo.containsKey(qid)

    /** the host's way to UNTRACK a quest (X; QuestPad's unwatch). Null: X only says so. */
    var onUntrackQuest: ((questId: Int) -> Unit)? = null
    /** the host's way to UNFOCUS (A on the focused quest; needs a pad column from Quests). Null: A only says so. */
    var onUnfocusQuest: ((questId: Int) -> Unit)? = null

    /** where the selected quest is on this map (its objective, or its turn-in when ready), or null */
    private fun selectedPoint(): Marker? {
        val sq = selQuest()                              // the merged light blue row: its quest's point
        if (!cursor.shown || sq <= 0) return null
        for (mk in mkMid) if (mk.qid == sq && mk.shape == SH_OBJECTIVE) return mk
        for (mk in mkTurnIn) if (mk.qid == sq) return mk
        for (q in qdbSpots) if (q.lead && q.qid == sq) return Marker(q.x, q.y, if (q.turnIn) SH_TURNIN else SH_OBJECTIVE, q.qid)
        return null
    }

    /**
     * THE SELECTED QUEST COMES INTO VIEW (the user, 2026-09-30: "whatever quest is currently selected, the dynamic map should
     * shift the map around to try to include that quest in the map view. If for some reason the quest is on the left half of
     * the screen then it should shift over to center that quest so its not under the quest list"). While the map frames
     * itself, computeFrame includes the selected quest; after a manual pan / zoom a selection hands the map back to that
     * dynamic framing (below).
     */
    private fun revealSelected() {
        if (selectedPoint() == null) return
        // Selecting a quest HANDS THE MAP BACK TO THE DYNAMIC FRAMING, also after a manual pan or zoom (the user, 2026-09-30:
        // "After manually moving the map and then selecting a quest its snapping the screen to the quest, I want it to
        // instead return to the dynamic map movement"): the state a double-tap restores. computeFrame then frames the player
        // and the selected quest, clear of the list, gliding from what is on screen (camAncX = NaN re-seeds the camera).
        followPlayer = true
        recentreFrom = null
        focusRestoreZoom = Float.NaN
        zoomEase = Float.NaN
        if (!autoZoom) { autoZoom = true; autoZoomCur = zoom }
        camAncX = Float.NaN
        invalidate()
    }

    /**
     * THE TOP SPOT HOLDS THE FOCUSED QUEST (the user, 2026-10-01; Home's card flies into it and back out of it), the rest in
     * the game tracker's order (their numbers, which the bubbles wear, are kept). A new focus slides up there (the rows glide,
     * drawTracker); the selection stays on its quest and the list keeps it in view.
     */
    private var orderingDoc = false          // onQuests is rebuilding the list: it orders once, at its end
    private fun orderTracked(before: List<Int>) {
        if (tracked.size < 2) return
        val f = shownFocus()                     // the game's focus, else the default focus
        tracked.sortBy { e -> val id = e.optInt("id", 0); if (id == f && f != 0) 0 else trackedNo[id] ?: Int.MAX_VALUE }
        if (!orderingDoc) rebuildItems()
        if (trackedIds() != before) {          // against the order that was SHOWN, so an unchanged list never scrolls
            if (cursor.shown && cursor.sel != 0) listShow(cursor.sel) else listFirst = 0
            postInvalidate()
        }
    }

    /** keep [id] in the list's window */
    private fun listShow(id: Int) {
        val i = items.indexOfFirst { it.key == id && it !is MapList.Item.Section }
        if (i < 0) return
        if (i < listFirst) listFirst = i
        else if (i >= listFirst + listFits) listFirst = i - listFits + 1
    }

    /** a touch picked quest [id]: select it (highlighted at once) and focus it, as the list always did */
    private fun touchQuest(id: Int, q: JSONObject?) {
        // an untracked quest's disc (2026-11-17): its panel, as Y on its row (focus needs it tracked: A there tracks and focuses), AND its
        // row in the list (the user, 2026-11-17 again: "when clicking on one, it does not open to the quest in the left menu so its
        // confusing on that its not tracked")
        if (untrackedQuest(id)) { revealInList(id); return }
        cursor.touched(id, listKeys())
        listShow(id)
        revealSelected()
        if (onFocusQuest != null) askFocus(id)
        else if (q != null) {
            val qx = q.optDouble("x", Double.NaN); val qy = q.optDouble("y", Double.NaN)
            if (!qx.isNaN() && !qy.isNaN()) focusOn(qx, qy, trackedMap)
        }
        invalidate()
    }

    /** only when the leave-with-B cell cannot be tapped: the host's own way Home */
    var onLeave: (() -> Unit)? = null

    private fun guestTap(cells: List<Pair<String, Int>>?): Boolean = cells != null && TapBridge.taps(context, padDoc, cells)

    /** the Map room came on screen: hold the controller */
    fun onShown() {
        lastPadN = -1; bSaid = "home"
        cursor.reset()
        openTabs.clear(); rebuildItems()          // every opening starts with the Untracked tabs closed (the user, 2026-10-16)
        holdAsk.shown()
        askHold()
    }

    /** the Map room left the screen: let the controller go */
    fun onHidden() {
        held = false
        holdAsk.hidden(); removeCallbacks(holdTick)
        cursor.reset()
        pmenu.close(); closePanel()
        guestTap(GuestPad.cells(padDoc, "map", hold = false))
        invalidate()
    }

    /** {"type":"guestack","id":"map"} */
    fun onGuestAck(msg: JSONObject) {
        when (msg.optString("op")) {
            "hold" -> {
                holdAsk.answered()                          // either way: the add-on has answered, no more asking
                if (msg.optBoolean("ok")) {
                    held = true; bSaid = "home"; syncB()
                    // the room just took the controller: the selection is shown at once, on the focused quest, else the first
                    if (cursor.startAt(listKeys(), cursorFocus())) { listShow(cursor.sel); revealSelected() }
                }
            }
            "free", "leave" -> held = false
        }
        invalidate()
    }

    /** {"type":"guestpad","id":"map"}: one press, only while the room shows (MainActivity checks) */
    fun onPad(msg: JSONObject) {
        holdAsk.answered()                                  // a press (or "lost"): the capture is talking to this room
        if (msg.has("lost")) { held = false; cursor.reset(); invalidate(); return }
        val n = msg.optInt("n", -1)
        if (n == lastPadN) return                           // the same press seen twice
        lastPadN = n
        held = true
        if (applyKey(msg.optString("k")) == MapCursor.Do.Leave && !guestTap(GuestPad.leaveB(padDoc))) onLeave?.invoke()
        syncB()
        invalidate()
    }

    /**
     * For a host that holds the controller ITSELF (Home's full-screen map, its "home" guest): one key [k], the same as the
     * Map room's. False when the key is not the map's: B with no filter to close (the host leaves).
     */
    fun hostKey(k: String): Boolean {
        val d = applyKey(k)
        invalidate()
        return d != MapCursor.Do.Leave
    }

    /** the host's full map just took the controller: the selection SHOWN at once (the focused quest, else the first) */
    fun hostStart() {
        if (cursor.startAt(listKeys(), cursorFocus())) { listShow(cursor.sel); revealSelected() }
        invalidate()
    }

    /** where the host's next B leads: "back" (closes the filter) or "home" */
    fun hostBLeads(): String = cursor.bLeads(filterOpen || pmenu.open || panelId != 0 || stepChoice.open)

    /** apply one key; everything but leaving (returned as [MapCursor.Do.Leave] for the caller) */
    private fun applyKey(k: String): MapCursor.Do {
        if (radialOpen()) return MapCursor.Do.Nothing                                 // the context radial reads the controller itself
        if (pmenu.open) { pmenuDid(pmenu.key(k)); return MapCursor.Do.Nothing }      // every key is the open player menu's
        if (panelId != 0 && panelKey(k)) return MapCursor.Do.Nothing                  // ... and the open quest panel's, when it takes it
        if (stepChoice.open) { stepChoice.key(k); syncB(); return MapCursor.Do.Nothing }        // pm3: ... and the step choice's (B / Y close it)
        // the Filter's tabs with LB / RB (zoom is not in use while it is open)
        if (filterOpen && (k == "PADLSHOULDER" || k == "PADRSHOULDER")) {
            filterTab = (filterTab + (if (k == "PADRSHOULDER") 1 else FILTER_TABS.size - 1)) % FILTER_TABS.size
            invalidate(); return MapCursor.Do.Nothing
        }
        // ps3: while the light blue row holds it is the focused row (A on the game's old quest focuses it, A on the row lets go)
        // pm3 (the user's pick, 2026-11-16: "Yes, match the Map room"): the row's X opens the Polestar menu, its Y the Next / Previous
        // step choice - merged with a quest too (that quest's Track / Open of the 2026-11-11 merge leave X and Y)
        val d = cursor.key(k, listKeys(), if (taskHolds()) taskKey() else if (pinHolds()) MapList.PIN else if (psHolds()) MapList.POLESTAR else focusQid, filterOpen, MapList.untracked(items),
            psMenu = psMenuCan(), psSteps = stepChoice.can())
        when (d) {
            MapCursor.Do.Show -> { listShow(cursor.sel); landOn(cursor.sel) }
            is MapCursor.Do.Select -> cameOnto(d.id)
            MapCursor.Do.PlayerMenu -> openPlayerMenu()
            MapCursor.Do.Polestar -> if (psChoose()) onPolestarChoose?.invoke() else psPick()
            MapCursor.Do.PinFocus -> pinToggle()
            MapCursor.Do.PinClear -> pinClear()
            is MapCursor.Do.MemberPin -> memberPin(d.key)
            is MapCursor.Do.RecipeOpen -> recipeOpen(d.id)
            is MapCursor.Do.RecipeUntrack -> recipeUntrack(d.id)
            MapCursor.Do.GuideOpen -> guideOpen()
            MapCursor.Do.GuideUntrack -> guideUntrack()
            MapCursor.Do.PsMenu -> openPsMenu()
            MapCursor.Do.PsSteps -> openSteps()
            is MapCursor.Do.Toggle -> toggleTab(d.key)
            is MapCursor.Do.Track -> trackPress(d.id, true, onTrackFocusQuest)
            is MapCursor.Do.Watch -> trackPress(d.id, true, onTrackQuest)
            is MapCursor.Do.Open -> openPanel(d.id)
            is MapCursor.Do.Focus -> askFocus(d.id)
            // ps3: a focus the player cleared is not pushed back as the default (the user, 2026-11-11: "aggressivly")
            is MapCursor.Do.Unfocus -> onUnfocusQuest?.let { focusPush.cleared(d.id); it(d.id) } ?: note("Unfocus is not on the tap pad yet")
            is MapCursor.Do.Untrack -> trackPress(d.id, false, onUntrackQuest)
            is MapCursor.Do.ShowOnMap -> tracked.firstOrNull { it.optInt("id", 0) == d.id }?.let { q ->
                val qx = q.optDouble("x", Double.NaN); val qy = q.optDouble("y", Double.NaN)
                if (!qx.isNaN() && !qy.isNaN()) focusOn(qx, qy, trackedMap) else note("This quest has no place on this map")
            }
            is MapCursor.Do.Zoom -> {
                autoZoom = false; zoomEase = Float.NaN; focusRestoreZoom = Float.NaN
                zoom = if (d.out) (zoom / 1.6f).coerceAtLeast(zoomFloor) else (zoom * 1.6f).coerceAtMost(ZOOM_MAX)
                autoZoomCur = zoom
            }
            MapCursor.Do.CloseFilter -> filterOpen = false
            MapCursor.Do.ToggleFilter -> { filterOpen = !filterOpen; syncB() }
            MapCursor.Do.Leave, MapCursor.Do.Nothing -> {}
        }
        return d
    }

    /** tell the capture where B leads now, so the Home button shows B only when it leads Home */
    private fun syncB() {
        if (!held) return
        val where = cursor.bLeads(filterOpen || pmenu.open || panelId != 0 || stepChoice.open)
        if (where != bSaid && guestTap(GuestPad.bnext(padDoc, home = where == "home"))) bSaid = where
    }

    /** the Quests room's document (MainActivity routes "quests" here too) */
    fun onQuests(q: JSONObject) {
        q.optJSONObject("pad")?.let { padDoc = it; if (holdAsk.padArrived()) askHold() }
        lastQuests = q
        applyQuests(q)
    }

    // ---- TRACKING SHOWN AT ONCE (the user on test58: "When I track a quest it doesn't move up out of the untracked sort in the map
    // module"): the list was sorted from the quests document only, and the game's answer comes a moment later (or not at all). A press
    // (Track, Track & focus, Untrack) moves the quest at once - up into the tracked quests, or back down into its tab; the next document
    // that agrees settles it, and after [TRACK_PENDING_MS] the game's word stands again.
    // THE CURSOR HOLDS ITS PLACE (the user, 2026-11-16: "Tracking and untracking from that menu right now feels really unintuitive where
    // it jumps you all the way down 40 slots in the quest menu with the untracked quest, if I want to track or untrack a bunch at once I
    // want to be able quickly go down the list and hit untrack for each, not have to scroll all the way back up after each untrack"): the
    // quest moves without the cursor, which stays where it was with the next stop moved into its place ([MapCursor.stay]); the list
    // slides under it, so its row keeps its place on the screen. Its zone's tab is no longer opened for it (that was for the cursor).
    private var lastQuests: JSONObject? = null
    private val trackPending = HashMap<Int, Pair<Boolean, Long>>()
    private val TRACK_PENDING_MS = 10_000L

    /** the cursor's Track / Track & focus / Untrack on quest [id]: [send] it (null: not on the pad yet), then show it at once */
    private fun trackPress(id: Int, on: Boolean, send: ((Int) -> Unit)?) {
        if (send == null) { note(if (on) "Track is not on the tap pad yet" else "Untrack is not on the tap pad yet"); return }
        // the list as the press found it (the host's send may already re-sort it: Track & focus lets the light blue row go)
        val before = listKeys()
        val beforeAt = items.indexOfFirst { it.key == id && it !is MapList.Item.Section }
        val onIt = cursor.shown && cursor.sel == id
        if (on) playerTracked(id)                       // issue 650: the player's own track: Polestar's sync stops re-pushing
        send(id)
        trackNow(id, on, onIt, before, beforeAt)
    }

    /** quest [id] tracked ([on]) or not, shown now: the list re-sorted from the last document with the press on top; the cursor, when
     *  it was on it ([onIt]), stays at its place ([before] the stops and [beforeAt] its row as the press found them) */
    private fun trackNow(id: Int, on: Boolean, onIt: Boolean, before: List<Int>, beforeAt: Int) {
        if (id == 0) return
        trackPending[id] = on to android.os.SystemClock.elapsedRealtime()
        val firstBefore = listFirst                       // (the re-sort below would scroll to the moved quest: never wanted now)
        lastQuests?.let { applyQuests(it) }
        if (onIt) {
            val s = cursor.stay(id, before, listKeys(), wasOn = true)   // (applyQuests' keepValid / moved may have moved it already)
            // the row that took the quest's place stands where the quest stood: the list moves by the rows that came or went above it
            val at = items.indexOfFirst { it.key == s && it !is MapList.Item.Section }
            if (s != 0 && at >= 0 && beforeAt >= 0) listFirst = (firstBefore + at - beforeAt).coerceIn(0, (items.size - 1).coerceAtLeast(0))
            if (s != 0) cameOnto(s)
        }
        invalidate()
    }

    /** the cursor came onto stop [key] (up / down, or a track press handing it on): in view, the map to it, the quest box follows */
    private fun cameOnto(key: Int) {
        listShow(key); landOn(key)
        // the quest box follows the list's quest while the cursor is on the list (the user's correction, 2026-10-17)
        val pq = PolestarMerge.key(key, psMerged())     // onto the merged light blue row: its quest's box
        if (panelId != 0 && pq > 0 && questById.containsKey(pq) && pq != panelId) {
            panelId = pq; panelScroll = 0f; panelContentH = 0f; armedId = 0
        }
    }

    // issue 650: the add-on's count of the player's own picks in the game (Quests.lua q76 `pk`); -1 = none seen yet (the first one
    // seen, a replayed document at an app start included, is only remembered)
    private var pkSeen = -1
    /** issue 650: Quests.lua q76's `pk` {q, n}: the player's own track / focus in the game - a NEW one goes to the Polestar sync */
    private fun notePlayerPick(q: JSONObject) {
        val pk = q.optJSONObject("pk")
        val n = pk?.optInt("n", 0) ?: 0
        val first = pkSeen < 0
        if (n == pkSeen) return
        pkSeen = n
        val id = pk?.optInt("q", 0) ?: 0
        if (first || id <= 0 || psSync.paused) return
        psSync.gameChoice(id, System.currentTimeMillis())
        android.util.Log.i("WCMAP", "polestar focus sync: the player's own pick of $id in the game (a pause once it stands)")
    }

    private fun applyQuests(q: JSONObject) {
        notePlayerPick(q)
        questsPlv = if (q.has("plv")) q.optInt("plv") else null
        questsParty = q.optBoolean("party")
        questsTriv = if (q.has("trivRange")) q.optInt("trivRange") else 5
        cards.clear()
        val shownBefore = trackedIds()
        tracked.clear()
        questById.clear()
        trackedNo.clear()
        trackedMap = q.optInt("mapID", Int.MIN_VALUE)
        untrackedLog.clear()
        portrait = q.optJSONObject("me")
        ownHeaders = q.optJSONArray("own")?.let { a -> (0 until a.length()).mapNotNull { a.optString(it, "").ifEmpty { null } } } ?: emptyList()
        val list = q.optJSONArray("list") ?: return
        var docFocus = 0
        for (i in 0 until list.length()) {
            val e = list.optJSONObject(i) ?: continue
            if (e.optBoolean("focus")) docFocus = e.optInt("id", 0)
            e.optInt("id", 0).takeIf { it != 0 }?.let { questById[it] = e }
            // the document's tracking, unless a press of the last few seconds says otherwise (and the document does not agree yet)
            val docWatch = e.has("watch") && !e.isNull("watch")
            val pend = trackPending[e.optInt("id", 0)]
            val watched = if (pend == null) docWatch else {
                if (pend.first == docWatch || android.os.SystemClock.elapsedRealtime() - pend.second > TRACK_PENDING_MS) {
                    trackPending.remove(e.optInt("id", 0)); docWatch
                } else pend.first
            }
            if (watched) {
                tracked.add(e)
                val id = e.optInt("id", 0)
                if (id != 0) trackedNo[id] = tracked.size
            } else if (e.optInt("id", 0) != 0) untrackedLog.add(e)
        }
        noteLog()
        // "none" too when the map document does not say (an older add-on left superTracked out for none: test24's stuck Unfocus)
        rawFocus = MapCursor.focusFromQuests(docFocus, map?.has("superTracked") == true, rawFocus)
        focusQid = focusNow()                   // fix/untrack-unfocus: the X press shows the quest untracked here at once
        qtPick(force = true)                    // the log changed: QuestTrail's step by its title again (b-qtrail-focus)
        trackedKnown = true
        orderingDoc = true
        map?.let { m -> deriveMarkers(m); deriveFocusTarget(m); deriveQuestAreas(m) }
        orderingDoc = false
        orderTracked(shownBefore)
        refreshDefault(map)                     // the tracked list changed: the default focus may too
        fireFocus()
        rebuildItems()
        cursor.keepValid(listKeys())
        listFirst = listFirst.coerceIn(0, (items.size - 1).coerceAtLeast(0))
        if (askedQid != 0 && askedQid == focusQid) askedQid = 0
        postInvalidate()
    }

    // ---- THE SELECTION'S UP / DOWN ARROWS (the user, 2026-09-30: "Put some up and down arrows on the currently selected quest
    // too, so that its clear that the controller can change it", then "The up and down arrows on the quests should actually be on
    // the top and bottom of the selection not the side, add some buffer between current selection and next quests"). The game's
    // own gold arrow turned, drawn by UI Art's kit (UiKit.moveArrowsUpDown, around + gap), centred above and below the highlighted
    // row in a SEL_GAP gap the list opens around it.
    private val SEL_GAP = 28f            // the gap above and below the selected row, the arrows' room

    private fun ellipsize(p: Paint, s: String, w: Float): String {
        if (p.measureText(s) <= w) return s
        var n = s.length
        while (n > 1 && p.measureText(s, 0, n) + p.measureText("...") > w) n--
        return s.substring(0, n).trimEnd() + "..."
    }

    // ---- THE LIST'S ROWS GLIDE (the user's answer, 2026-10-01: with the map open, a newly focused quest "slides to the top", an
    // animated move, the cursor riding with it). Every row's top, the list's scroll and its ground's height ease to where the
    // layout puts them, in LIST SPACE (0 = the first quest's top), so a reorder, a selection's gaps opening, a scroll or a quest
    // leaving all move instead of jumping. The rows are clipped to the list's window, so a row arriving from outside it slides in.
    private val LINE_O = 29f
    private val ROW_PAD_X = 14f
    private val rowPos = HashMap<Int, Float>()
    private var listScroll = Float.NaN
    private var listGroundH = Float.NaN
    private var lastRowAt = 0L
    private val ROW_TAU = 0.07f              // seconds: settled in about a quarter of a second

    // ---- EVERY ROW IS UI ART'S QUEST CARD (LATER 18, "one module language"): the list and Home's quest module draw the one
    // picture, UiKit.questCard, so the card that flies between them is one drawing changing only its box and type size. The cards
    // stand 8 px apart (UiKit.MODULE_GAP) with no ground behind the list: each card is its own well. focused = the top spot's
    // quest (the game's focused one): the gold bar and the gold disc; every other card the dark disc, no bar. The card draws no
    // cursor: the selection box and the up / down arrows stay the list's.
    private val cards = HashMap<Int, UiKit.QuestCard>()      // questID -> its card, until the quests document or the focus changes
    private var questsParty = false                          // in a party: Share Quest's other half (Quests.lua q11)
    private var questsPlv: Int? = null                       // the quests document's player level and trivial range (Home's tier)
    private var questsTriv = 5

    /** the card for one entry of the quests document: the title in its difficulty colour (Home's rule), the objectives as the
     *  game's tracker reads them, the map's number */
    private fun cardFor(e: JSONObject): UiKit.QuestCard {
        val id = e.optInt("id", 0)
        cards[id]?.let { return it }
        val lv = if (e.has("lv")) e.optInt("lv") else null
        val colour = when (HomeQuests.tier(lv, questsPlv, questsTriv, e.optBoolean("trivial"))) {
            QuestTier.TRIVIAL -> Theme.questGrey
            QuestTier.STANDARD -> Theme.questGreen
            QuestTier.DIFFICULT -> Theme.questYellow
            QuestTier.VERY_DIFFICULT -> Theme.questOrange
            QuestTier.IMPOSSIBLE -> Theme.questRed
            QuestTier.UNKNOWN -> Theme.gameGold
        }
        val objs = ArrayList<Pair<String, Boolean>>()
        e.optJSONArray("obj")?.let { arr ->
            for (k in 0 until arr.length()) {
                val o = arr.optJSONObject(k) ?: continue
                // an unreadable text arrives as no `t`: the numbers still do (as Home and the Quests room show them)
                val t = o.optString("t", "").ifEmpty { if (o.has("need")) "${o.optInt("have")}/${o.optInt("need")}" else "" }
                objs.add(t to o.optBoolean("f"))
            }
        }
        // QuestTrail's step (b-qtrail-focus): its words are the card's objective line
        if (id != 0 && id == qtFocus()) qtStep?.words?.let { w -> objs.clear(); objs.add(w to false) }
        val card = UiKit.QuestCard(e.optString("title", ""), lv ?: 0, colour, objs,
            turnIn = e.optBoolean("ready") || e.optBoolean("done"), number = trackedNo[id], focused = id != 0 && id == shownFocus() && !taskHolds(),
            item = QuestItem.parse(e),          // q64: the quest's usable item; Home's card shows it (the list's rows do not)
            untracked = untrackedQuest(id))     // the grey disc and "Untracked" (the user, 2026-11-17)
        cards[id] = card
        return card
    }

    /**
     * THE FOCUSED QUEST'S CARD, the very object the list's top spot draws (its number, colour and objectives): Home's quest module
     * draws it at UiKit.CARD_HOME_SCALE, so both ends of the flight are one picture (the user picked the harmony sheet, 2026-10-01).
     * Null when no TRACKED quest is focused (the list holds tracked quests only).
     */
    fun focusedCard(): UiKit.QuestCard? {
        recipeSync()
        if (taskHolds()) taskCard()?.let { return it }  // feat/levelsmith-hide: the recipe / guide tracked last (latest wins)
        if (pinHolds()) return pinCard()               // the custom pin, while it is the focus
        if (psHolds()) return psCard()                 // ps1: Polestar's objective, in its light blue
        val f = shownFocus()                     // the default focus stands in for "No focused quest" (2026-10-06)
        if (f == 0) return qtCard()
        // the tracked quest's card (its number); a focused quest the tracker does not list still gets its card, without a number
        // (p-card-invisible: the user saw no card while a quest was focused)
        val e = tracked.firstOrNull { it.optInt("id", 0) == f } ?: questById[f] ?: return null
        return cardFor(e)
    }

    /** QuestTrail's step for no quest of the log (a quest to take): its own card, its title and words, never the old focus */
    private fun qtCard(): UiKit.QuestCard? {
        val st = qtStep?.takeIf { qtHolds() && it.loose } ?: return null
        val title = st.title ?: st.kind ?: return null
        return UiKit.QuestCard(title, 0, Theme.gold, listOfNotNull(st.words?.let { it to false }), focused = true)
    }

    /** one card's height (the selection's gaps and the gap under it are the layout's) */
    private fun rowContentH(e: JSONObject): Float = cardH(cardFor(e))

    /** one quest's card in [box] at type size [scale], [alpha]; in the list ([scale] 1) the controls page's compact form at [listKNow] */
    private fun drawRow(c: Canvas, e: JSONObject, box: RectF, scale: Float = 1f) {
        if (scale == 1f && listKNow > 0f) { compactCard(c, box, cardFor(e)); return }
        UiKit.questCard(c, box, cardFor(e), scale = scale)
    }

    // ---- THE COMPACT LIST ON THE MAP CONTROLS PAGE (the user, 2026-11-17: "when using the actual map cursor on the home map, lets do a
    // sort of soft space reduction on the quests so that we can see more of the map. like the 'Ready for turn in' text isnt necessary
    // and it can be made a bit smaller visually"): while [controls] is on, the list eases over [LIST_EASE_MS] to narrower cards
    // ([LIST_COMPACT_W] of the width), a smaller type ([LIST_COMPACT_SCALE]) and the title row only (no objective / "Ready for turn-in"
    // line; a ready quest keeps its "?" disc, the focused one its gold bar); the map takes the width. Leaving the page eases it back.
    private val LIST_EASE_MS = 200f
    private val LIST_COMPACT_W = 0.62f
    private val LIST_COMPACT_SCALE = 0.8f
    /** the compact form's progress, linear (0 = full, 1 = compact), and this frame's eased value */
    private var listK = 0f
    private var listKAt = 0L
    private var listKNow = 0f
    /** one frame's step toward the page's form; its eased value */
    private fun stepListK(): Float {
        val to = if (controls && !compact) 1f else 0f
        val now = android.os.SystemClock.uptimeMillis()
        if (listK != to) {
            val dt = if (listKAt == 0L) 16L else (now - listKAt).coerceIn(0L, 50L)
            val d = dt / LIST_EASE_MS
            listK = if (to > listK) min(to, listK + d) else max(to, listK - d)
            postInvalidateOnAnimation()
        }
        listKAt = now
        return listK * listK * (3f - 2f * listK)
    }
    /** the list's width on a field [fw] wide: full, or narrower on the controls page */
    private fun trackerW(fw: Float): Float = min(TRACKER_W, fw * 0.34f) * (1f - (1f - LIST_COMPACT_W) * listKNow)
    /** a card's height in the list: full, easing to the compact title row */
    private fun cardH(q: UiKit.QuestCard): Float {
        val full = UiKit.questCardHeight(q)
        if (listKNow <= 0f) return full
        return full + (UiKit.questCardHeight(q, LIST_COMPACT_SCALE, collapsed = true) - full) * listKNow
    }
    /** a card in the list's compact form at [listKNow] (its lines fade with the room the box leaves them) */
    private fun compactCard(c: Canvas, box: RectF, q: UiKit.QuestCard) =
        UiKit.questCard(c, box, q, scale = 1f + (LIST_COMPACT_SCALE - 1f) * listKNow, collapsed = listKNow >= 1f)
    /** the tests: the compact form's eased progress (0 full .. 1 compact) */
    fun listCompactK(): Float = listKNow

    private val ME_H = 92f                   // the portrait's row
    private val MEMBER_H = 70f               // a party member's row (under the portrait)
    private val GROUP_H = 52f                // an untracked tab (the quest book's header, smaller)
    private val SECTION_H = 62f              // the "Untracked" line (UiKit.trackerHeader)

    /** one item's height in the list */
    private fun itemH(it: MapList.Item): Float = when (it) {
        is MapList.Item.Me -> ME_H
        is MapList.Item.Member -> MEMBER_H
        is MapList.Item.Polestar -> psCard()?.let { cardH(it) + PS_RIBBON_H } ?: 0f     // its ribbon over the card
        is MapList.Item.Pin -> pinCard()?.let { cardH(it) } ?: 0f
        is MapList.Item.Recipe -> recipeCard(it.id)?.let { cardH(it) } ?: 0f
        is MapList.Item.Guide -> guideCard()?.let { cardH(it) } ?: 0f
        is MapList.Item.Tracked -> tracked.firstOrNull { e -> e.optInt("id", 0) == it.id }?.let { e -> rowContentH(e) } ?: 0f
        is MapList.Item.Section -> SECTION_H
        is MapList.Item.PsHead -> PS_RIBBON_H + PS_RIBBON_OVER + 4f              // pg1: the header alone
        is MapList.Item.Group -> GROUP_H
        is MapList.Item.Untracked -> questById[it.id]?.let { e -> rowContentH(e) } ?: 0f
    }

    /** the portrait: the class's picture in the game's round ring, the name and "Level N Class" */
    private fun drawMe(c: Canvas, box: RectF) {
        val who = portrait ?: return
        pFill.color = Color.argb(215, 18, 12, 8); c.drawRoundRect(box, 10f, 10f, pFill)
        val cy = box.centerY(); val rad = (box.height() - 18f) / 2f; val cx = box.left + 12f + rad
        pFill.color = Color.argb(255, 8, 6, 4); c.drawCircle(cx, cy, rad, pFill)
        UiKit.classIcon(who.optString("c", ""))?.let { b ->
            val save = c.save()
            pathTmp.reset(); pathTmp.addCircle(cx, cy, rad - 3f, Path.Direction.CW); c.clipPath(pathTmp)
            c.drawBitmap(b, null, RectF(cx - rad, cy - rad, cx + rad, cy + rad), pBmpList)
            c.restoreToCount(save)
        }
        pRing.color = cGold; c.drawCircle(cx, cy, rad, pRing)
        val tx = cx + rad + 16f; val tw = box.right - 12f - tx
        val np = UiKit.bodyPaint(27f, cGold)
        c.drawText(Tr.t(ellipsize(np, who.optString("n", ""), tw)), tx, cy - 6f, np)
        val lp = UiKit.bodyPaint(21f, cDim)
        val line = listOfNotNull(questsPlv?.let { "Level $it" }, who.optString("cl", "").ifEmpty { null }).joinToString(" ")
        c.drawText(Tr.t(ellipsize(lp, line, tw)), tx, cy + 24f, lp)
    }

    /** a party member's row: their class picture in a ring of their class colour, the name in it, and how far ("Other zone", "Dead",
     *  "Offline"); the gold pin at the right while the custom pin follows them */
    private fun drawMember(c: Canvas, name: String, box: RectF) {
        val mem = liveGroup().firstOrNull { it.name == name }
        val col = mem?.color ?: cDim
        pFill.color = Color.argb(200, 18, 12, 8); c.drawRoundRect(box, 10f, 10f, pFill)
        val cy = box.centerY(); val rad = (box.height() - 18f) / 2f; val cx = box.left + 12f + rad
        pFill.color = Color.argb(255, 8, 6, 4); c.drawCircle(cx, cy, rad, pFill)
        mem?.cls?.let { UiKit.classIcon(it) }?.let { b ->
            val save = c.save()
            pathTmp.reset(); pathTmp.addCircle(cx, cy, rad - 3f, Path.Direction.CW); c.clipPath(pathTmp)
            c.drawBitmap(b, null, RectF(cx - rad, cy - rad, cx + rad, cy + rad), pBmpList)
            c.restoreToCount(save)
        }
        pRing.color = col; c.drawCircle(cx, cy, rad, pRing)
        val pinned = CustomPin.pin?.who == name
        val tx = cx + rad + 14f; val tw = box.right - 12f - tx - (if (pinned) 40f else 0f)
        val np = UiKit.bodyPaint(24f, col)
        c.drawText(ellipsize(np, name, tw), tx, cy - 5f, np)
        val lp = UiKit.bodyPaint(19f, cDim)
        c.drawText(Tr.t(ellipsize(lp, memberLine(mem), tw)), tx, cy + 21f, lp)
        if (pinned) CustomPinArt.draw(c, box.right - 26f, box.bottom - 12f, 40f, glow = pinHolds())
    }

    /** an untracked tab: the quest book's header bar, the zone, its count and the game's + / - */
    private fun drawGroup(c: Canvas, g: MapList.Item.Group, r: RectF) {
        val bar = UiKit.tex("list_heading")
        if (bar != null) {
            val cap = 30f / 56f
            val capS = (bar.height * cap).toInt().coerceIn(1, bar.width / 2); val capD = r.height() * cap
            srcList.set(0, 0, capS, bar.height); dstList.set(r.left, r.top, r.left + capD, r.bottom); c.drawBitmap(bar, srcList, dstList, pBmpList)
            srcList.set(capS, 0, bar.width - capS, bar.height); dstList.set(r.left + capD, r.top, r.right - capD, r.bottom); c.drawBitmap(bar, srcList, dstList, pBmpList)
            srcList.set(bar.width - capS, 0, bar.width, bar.height); dstList.set(r.right - capD, r.top, r.right, r.bottom); c.drawBitmap(bar, srcList, dstList, pBmpList)
        } else { pFill.color = Color.argb(200, 40, 30, 20); c.drawRect(r, pFill) }
        val tp = UiKit.bodyPaint(22f, Color.rgb(230, 222, 200)).apply { setShadowLayer(2f, 1f, 1f, Color.BLACK) }
        val label = "${g.zone} (${g.count})"
        c.drawText(Tr.t(ellipsize(tp, label, r.width() - 80f)), r.left + 18f, r.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
        UiKit.tex(if (g.open) "list_minus" else "list_plus")?.let { b ->
            val sc = 26f / 26f
            val bw = b.width * sc; val bh = b.height * sc
            val cx = r.right - 30f; val cy = r.centerY()
            dstList.set(cx - bw / 2f, cy - bh / 2f, cx + bw / 2f, cy + bh / 2f); c.drawBitmap(b, null, dstList, pBmpList)
        }
    }
    private val srcList = Rect()
    private val dstList = RectF()
    private val pBmpList = Paint(Paint.FILTER_BITMAP_FLAG)

    // ---- THE POLESTAR RIBBON (the user, 2026-11-16: "I need some kind of header in the quests menu of the homeroom map indicating that
    // it is the polestar objective"): the light blue row wears a small tab over its card's top edge - the guide's star and "Polestar",
    // in its light blue - so the row reads as Polestar's objective, never as one more tracked quest. Part of the row (its touch, its
    // up / down arrows around it); the selection box and Home's flying card are the card's alone ([psCardBox]).
    private val PS_RIBBON_H = 30f            // the room above the card
    private val PS_RIBBON_OVER = 5f          // how far the tab laps over the card's edge
    private val pRibbon = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pRibbonEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.6f }
    private val psStarPath = Path()
    private val psRibbonBox = RectF()

    /** the light blue row's card: [row] under its ribbon */
    private fun psCardBox(row: RectF): RectF = RectF(row.left, row.top + PS_RIBBON_H, row.right, row.bottom)

    /** the ribbon over the light blue row [row]'s card: a tab at the card's top left, the star and the word */
    private fun drawPsRibbon(c: Canvas, row: RectF) {
        val tp = UiKit.bodyPaint(22f, psBlue)
        val star = 20f
        val left = row.left + 16f
        // pg1 / D6: "Polestar · <zone>" (Map.lua's pguide), cut to the row (an older add-on: "Polestar")
        val word = TextUtils.ellipsize(polestarHead(), tp, (row.width() - 32f - (11f + star + 7f + 13f)).coerceAtLeast(40f), TextUtils.TruncateAt.END).toString()
        val w = 11f + star + 7f + tp.measureText(word) + 13f
        psRibbonBox.set(left, row.top + 2f, left + w, row.top + PS_RIBBON_H + PS_RIBBON_OVER)
        pRibbon.color = Color.rgb(14, 30, 46)
        c.drawRoundRect(psRibbonBox, 8f, 8f, pRibbon)
        pRibbonEdge.color = Color.argb(210, Color.red(psBlue), Color.green(psBlue), Color.blue(psBlue))
        c.drawRoundRect(psRibbonBox, 8f, 8f, pRibbonEdge)
        val cy = psRibbonBox.centerY()
        drawPsStar(c, left + 11f + star / 2f, cy, star / 2f)
        c.drawText(word, left + 11f + star + 7f, cy - (tp.ascent() + tp.descent()) / 2f, tp)
    }

    /** the guide's star: four long points (north, east, south, west) and four short ones, light blue on a dark edge */
    private fun drawPsStar(c: Canvas, cx: Float, cy: Float, r: Float) {
        psStarPath.reset()
        for (k in 0 until 8) {
            val a = Math.PI / 4.0 * k - Math.PI / 2.0
            val rr = if (k % 2 == 0) r else r * 0.36f
            val px = cx + (rr * cos(a)).toFloat(); val py = cy + (rr * sin(a)).toFloat()
            if (k == 0) psStarPath.moveTo(px, py) else psStarPath.lineTo(px, py)
        }
        psStarPath.close()
        pRibbonEdge.color = Color.argb(200, 0, 0, 0)
        c.drawPath(psStarPath, pRibbonEdge)
        pRibbon.color = psBlue
        c.drawPath(psStarPath, pRibbon)
        pRibbon.color = Color.WHITE
        c.drawCircle(cx, cy, r * 0.16f, pRibbon)
    }

    private fun drawTracker(c: Canvas, x: Float, y0: Float, yMax: Float, fly: Boolean) {
        recipeSync()
        trackerHits.clear()
        trackerRect.setEmpty()
        flyLand.setEmpty()
        if (items.isEmpty() || yMax - y0 < 60f) { rowPos.clear(); listScroll = Float.NaN; listGroundH = Float.NaN; return }
        // the same width onDraw keeps clear (trackPx); during Home's open / close, the full map's (so the top spot holds still)
        val fieldW = if (morphOn) (if (morphOpening) morphTo.width() else morphFrom.width()) else lastFieldW
        val w = trackerW(fieldW)
        val dp = UiKit.bodyPaint(23f, cDim)
        val lineO = LINE_O
        val gapC = UiKit.MODULE_GAP
        val list = items
        // the selected row stands in a gap above and below for its up / down arrows (the user: "add some buffer between current
        // selection and next quests")
        listSelDrawn = false
        fun isSel(it: MapList.Item) = cursor.shown && !listAway() && it !is MapList.Item.Section && it !is MapList.Item.PsHead && it.key == cursor.sel
        fun need(it: MapList.Item) = itemH(it) + gapC + (if (isSel(it)) 2f * SEL_GAP else 0f)
        // THE LAYOUT, in list space
        val n = list.size
        val at = FloatArray(n)
        var acc = 0f
        // a burning row keeps its place (its old index in the list) while it burns, then its height closes ([QuestBurn])
        val bNow = fxClock()
        val burning = burn.live(bNow)
        val burnAt = HashMap<Int, Float>()
        fun burnSpace(i: Int, last: Boolean) {
            for (g in burning) {
                if (g.index != i && !(last && g.index > i)) continue
                val e = g.row.second ?: continue
                burnAt[g.id] = acc
                acc += (rowContentH(e) + gapC) * QuestBurn.heightFactor(bNow - g.at)
            }
        }
        for (i in 0 until n) { burnSpace(i, false); at[i] = acc; acc += need(list[i]) }
        burnSpace(n, true)
        // the furthest it may scroll: until its LAST row is in view (a list that fits never scrolls)
        var tail = 0f
        var maxFirst = n - 1
        for (i in (0 until n).reversed()) {
            val nd = need(list[i])
            if (y0 + (if (i > 0) lineO else 0f) + tail + nd > yMax) break
            tail += nd; maxFirst = i
        }
        listMaxFirst = maxFirst
        // AN OPENED TAB SHIFTS UP: when its section (the tab and its quests) does not all fit below the list's present first row, the
        // list scrolls so the tab stands at the top, with as many of its quests under it as fit (the rows glide there)
        // A ROW ASKED FOR ([revealInList]): in view, its tab's header above it when both fit, else the row as low as it can stand
        if (revealRow != 0) {
            val ri = list.indexOfFirst { it.key == revealRow && it !is MapList.Item.Section && it !is MapList.Item.PsHead }
            if (ri >= 0) {
                fun fitsTo(f: Int): Boolean {
                    var hh = if (f > 0) lineO else 0f
                    for (i in f..ri) hh += need(list[i])
                    if (ri < n - 1) hh += lineO
                    return y0 + hh <= yMax
                }
                if (listFirst > ri || !fitsTo(listFirst)) {
                    val hi = (ri downTo 0).firstOrNull { list[it] is MapList.Item.Group } ?: -1
                    listFirst = if (hi >= 0 && fitsTo(hi)) hi else { var f = ri; while (f > 0 && fitsTo(f - 1)) f--; f }
                }
            }
            revealRow = 0; revealTab = 0
        }
        if (revealTab != 0) {
            val hi = list.indexOfFirst { it is MapList.Item.Group && it.key == revealTab }
            if (hi >= 0) {
                var last = hi
                while (last + 1 < n && list[last + 1] is MapList.Item.Untracked) last++
                fun fits(f: Int): Boolean {
                    var hh = if (f > 0) lineO else 0f
                    for (i in f..last) hh += need(list[i])
                    if (last < n - 1) hh += lineO
                    return y0 + hh <= yMax
                }
                if (listFirst > hi || !fits(listFirst)) listFirst = hi
            }
            revealTab = 0
        }
        listFirst = listFirst.coerceIn(0, listMaxFirst)
        val above = listFirst
        var h = (if (above > 0) lineO else 0f)
        var shown = 0
        for (i in listFirst until n) {
            val nd = need(list[i])
            if (y0 + h + nd + lineO > yMax && shown > 0) break
            h += nd; shown++
        }
        if (shown == 0) return
        listFits = shown
        val more = n - listFirst - shown
        if (more > 0) h += lineO
        // THE GLIDE toward the layout
        val now = android.os.SystemClock.elapsedRealtime()
        // the step since the last frame; after a pause (an idle map does not redraw) ONE frame's, or the first frame of a move
        // would do nearly all of it (seen on the emulator: the reorder jumped)
        val since = now - lastRowAt
        val dt = if (lastRowAt == 0L || since > 100L) 0.016f else (since / 1000f)
        lastRowAt = now
        val ek = 1f - exp(-dt / ROW_TAU)
        var moving = false
        fun ease(cur: Float, to: Float): Float {
            if (cur.isNaN()) return to
            val v = cur + (to - cur) * ek
            if (abs(to - v) < 0.5f) return to
            moving = true
            return v
        }
        listScroll = ease(listScroll, at[listFirst])
        listGroundH = ease(listGroundH, h)
        val live = HashSet<Int>(n * 2)
        for (i in 0 until n) {
            val k = list[i].key
            live.add(k)
            rowPos[k] = ease(rowPos[k] ?: Float.NaN, at[i])
        }
        rowPos.keys.retainAll(live)
        // no ground: each card is its own well (the box is still the list's, for touches and the rim arrow's keep-out)
        val gh = listGroundH
        trackerRect.set(x, y0, x + w, y0 + gh)
        val winTop = y0 + (if (above > 0) lineO else 0f)
        val winBot = y0 + gh - (if (more > 0) lineO else 0f)
        if (above > 0) c.drawText(Tr.t("$above more above"), x + ROW_PAD_X, y0 + lineO - 10f, dp)
        // THE TOP SPOT, where Home's flying card lands (see [morph]): the first tracked quest's row as the list puts it once settled
        // (merged, the user 2026-11-11: the light blue row is the focused quest's one row, so Home's card lands on it)
        val psOne = psMerged() > 0
        val ti = if (psOne) list.indexOfFirst { it is MapList.Item.Polestar } else list.indexOfFirst { it is MapList.Item.Tracked }
        if (ti >= listFirst && ti >= 0) {
            val h0 = if (psOne) psCard()?.let { cardH(it) } else tracked.firstOrNull { it.optInt("id", 0) == list[ti].key }?.let { rowContentH(it) }
            if (h0 != null && h0 > 0f) {
                // (the light blue row's card stands under its ribbon: the card lands there, the ribbon stays with the rows)
                val t0 = winTop + at[ti] - at[listFirst] + (if (isSel(list[ti])) SEL_GAP else 0f) + (if (psOne) PS_RIBBON_H else 0f)
                flyLand.set(x, t0, x + w, t0 + h0)
            }
        }
        val stops = listKeys()
        c.save()
        c.clipRect(x, winTop, x + w, winBot)
        // the FOCUSED quest is drawn last, so while it slides up to the top spot it passes over the others
        for (pass in 0..1) for (i in 0 until n) {
            val it = list[i]
            val front = if (psOne) it is MapList.Item.Polestar else it is MapList.Item.Tracked && it.id == shownFocus()
            if ((pass == 1) != front) continue
            val pos = rowPos[it.key] ?: at[i]
            val sel = isSel(it)
            val ch = itemH(it)
            val ct = winTop + pos - listScroll + (if (sel) SEL_GAP else 0f)
            if (ct + ch < winTop - SEL_GAP || ct > winBot + SEL_GAP) continue    // outside the window
            if (sel) listSelDrawn = true
            val row = RectF(x, ct, x + w, ct + ch)
            if (fly && i == ti && front) {                   // in flight: drawFlight draws its card (the ribbon stays, with the rows)
                if (it is MapList.Item.Polestar) drawPsRibbon(c, row)
                continue
            }
            when (it) {
                is MapList.Item.Me -> drawMe(c, row)
                is MapList.Item.Member -> drawMember(c, it.name, row)
                is MapList.Item.Polestar -> psCard()?.let { if (listKNow > 0f) compactCard(c, psCardBox(row), it) else UiKit.questCard(c, psCardBox(row), it) }
                is MapList.Item.Pin -> pinCard()?.let { if (listKNow > 0f) compactCard(c, row, it) else UiKit.questCard(c, row, it) }
                is MapList.Item.Recipe -> recipeCard(it.id)?.let { if (listKNow > 0f) compactCard(c, row, it) else UiKit.questCard(c, row, it) }
                is MapList.Item.Guide -> guideCard()?.let { if (listKNow > 0f) compactCard(c, row, it) else UiKit.questCard(c, row, it) }
                is MapList.Item.Tracked -> tracked.firstOrNull { e -> e.optInt("id", 0) == it.id }?.let { e -> drawRow(c, e, row) }
                is MapList.Item.Section -> UiKit.trackerHeader(c, row.left, row.top, row.right, "Untracked", "${it.count}")
                is MapList.Item.PsHead -> drawPsRibbon(c, row)                     // pg1: "Polestar · No guide" (never a stop)
                is MapList.Item.Group -> drawGroup(c, it, row)
                is MapList.Item.Untracked -> questById[it.id]?.let { e -> drawRow(c, e, row) }
            }
            if (it !is MapList.Item.Section && it !is MapList.Item.PsHead) trackerHits.add(row to it)
            // THE SELECTED ROW, highlighted with the kit's focus (the user: "it should like highlight"), and the up / down arrows
            // that say the controller changes it (none above the first stop, none below the last), centred in its gaps
            if (sel) {
                UiKit.focus(c, if (it is MapList.Item.Polestar) psCardBox(row) else row)     // the light blue row: its card, under the ribbon
                val si = stops.indexOf(it.key)
                UiKit.moveArrowsUpDown(c, row, up = si > 0, down = si < stops.size - 1, size = 22f, width = 34f, around = true, gap = SEL_GAP)
            }
            // the light blue row's ribbon last: over its card's edge, and over the selection's gold bar when it is selected
            if (it is MapList.Item.Polestar && psCard() != null) drawPsRibbon(c, row)
        }
        // the burning rows, where they stood (never a touch)
        for (g in burning) {
            val e = g.row.second ?: continue
            val top = winTop + (burnAt[g.id] ?: continue) - listScroll
            val box = RectF(x, top, x + w, top + rowContentH(e))
            if (box.bottom > winTop && box.top < winBot) QuestBurn.paint(c, box, bNow - g.at, g.id) { cc -> drawRow(cc, e, box) }
        }
        if (burning.isNotEmpty()) postInvalidateOnAnimation()
        c.restore()
        if (more > 0) c.drawText(Tr.t("$more more below"), x + ROW_PAD_X, y0 + gh - 10f, dp)
        if (moving) postInvalidateOnAnimation()
    }

    /**
     * HOME'S FLYING CARD (see [morph]): the focused quest's card ([drawRow], UI Art's questCard), its box and type size easing
     * together between Home's module ([morphCard], Home's px, at UiKit.CARD_HOME_SCALE) and the list's top spot ([flyLand], 1).
     * Opening it lands; closing it leaves.
     */
    private fun drawFlight(c: Canvas) {
        val card = morphCard ?: return
        if (flyLand.isEmpty || pinHolds() || taskHolds()) return     // the custom pin's / a focused task's card does not fly (not the top quest)
        // merged (the user, 2026-11-11: "consolidate that into one"): the light blue card flies, Home's card and the list's one row
        val ps = if (psMerged() > 0) psCard() else null
        val e = if (ps == null) tracked.firstOrNull() ?: return else null
        if (e != null && e.optInt("id", 0) != shownFocus()) return
        val a = if (morphOpening) morphK else 1f - morphK         // 1 = in the list's top spot
        val ox = hostX(); val oy = hostY()
        // UI Art's flight: the box AND the type size eased together, Home's CARD_HOME_SCALE to the list's 1
        flyTmp.set(card.left - ox + (flyLand.left - (card.left - ox)) * a, card.top - oy + (flyLand.top - (card.top - oy)) * a,
                   card.right - ox + (flyLand.right - (card.right - ox)) * a, card.bottom - oy + (flyLand.bottom - (card.bottom - oy)) * a)
        val sc = UiKit.CARD_HOME_SCALE + (1f - UiKit.CARD_HOME_SCALE) * a
        if (ps != null) UiKit.questCard(c, flyTmp, ps, scale = sc) else if (e != null) drawRow(c, e, flyTmp, sc)
        if (cursor.shown && cursor.sel == (e?.optInt("id", 0) ?: MapList.POLESTAR)) UiKit.focus(c, flyTmp)
    }

    // ---- FOCUS: the Quests room's "Show on map" (requested by the quests session).
    // It frames the player AND the point together, AS A PAN: the map says "panned - walk to
    // recentre", walking brings it home exactly as it does after a drag, and the zoom the player
    // had comes back with it. A ring pulses on the point for a few seconds so it is obvious which
    // pin was meant; with names gone from the map, nothing else would say so.
    private var focusX = 0.0
    private var focusY = 0.0
    private var focusAt = 0L
    private var focusRestoreZoom = Float.NaN
    private val FOCUS_RING_MS = 3000L
    private val FOCUS_MIN_YD = 160.0       // never frame tighter than this across
    private val pFocus = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 4f }

    /**
     * Show ([x], [y]) -- this zone's 0..1 map space, the addon's quest x/y -- with the player.
     * @param mapId the uiMapID the point belongs to. When it is given and is not the map on
     *   screen, nothing changes and this returns false (the caller should just open the map).
     * @return true when the view moved
     */
    fun focusOn(x: Double, y: Double, mapId: Int = Int.MIN_VALUE): Boolean {
        val m = map ?: return false
        if (x.isNaN() || y.isNaN()) return false
        if (mapId != Int.MIN_VALUE && m.optInt("mapID", Int.MIN_VALUE) != mapId) return false
        val px = m.optDouble("x", Double.NaN)
        val py = m.optDouble("y", Double.NaN)
        val hasPlayer = !px.isNaN() && !py.isNaN()
        val cx = if (hasPlayer) (x + px) / 2 else x
        val cy = if (hasPlayer) (y + py) / 2 else y
        var z = zoom
        val r = rect
        if (r != null && r.valid) {
            // zoom z shows width/z yards across and height/z down; fit both spans with a margin
            val spanX = if (hasPlayer) abs(x - px) * r.width else 0.0
            val spanY = if (hasPlayer) abs(y - py) * r.height else 0.0
            val zx = r.width / max(spanX * 1.35, FOCUS_MIN_YD)
            // the field shows width/z yards across and, at the same yards per pixel, width/z * (its height / its width) down (not the
            // map's own height/z: the field is wider than the map; a tall span was cut off, b-panel-areas on the render)
            val fieldAspect = if (lastFieldW > 0f && lastFieldH > 0f) (lastFieldH / lastFieldW).toDouble() else 2.0 / 3.0
            val zy = if (spanY > 0.0) r.width * fieldAspect / (spanY * 1.35) else Double.MAX_VALUE
            z = min(zx, zy).toFloat().coerceIn(1f, ZOOM_MAX)
        }
        if (focusRestoreZoom.isNaN()) focusRestoreZoom = zoom
        zoomEase = Float.NaN
        zoom = z
        followPlayer = false
        recentreFrom = null
        panX = cx.toFloat().coerceIn(0f, 1f)
        panY = cy.toFloat().coerceIn(0f, 1f)
        // walking away from where the player stands NOW is what brings the view home
        panAnchorX = if (hasPlayer) px.toFloat() else panX
        panAnchorY = if (hasPlayer) py.toFloat() else panY
        lastDragAt = System.currentTimeMillis()
        focusX = x; focusY = y; focusAt = android.os.SystemClock.elapsedRealtime()
        postInvalidate()
        return true
    }

    // ---- THE LIVE MARKERS, WORKED OUT IN update(). Quests, avail, taxi and pois reach this view
    // only in a full map (updatePos merges position keys alone), so onDraw need not read them
    // out of the JSON and sort them again every frame. They are split into onDraw's draw passes
    // here, each list already sorted by y.
    /** [guess] = a "!" from the bundle's quest givers (not one the game listed to the player): off a capital's small map */
    /** [lead] = an untracked quest's QuestieDB spot nearest the player (its one disc and tap target; the others are ghost dots) */
    private class Marker(val x: Double, val y: Double, val shape: Int, val qid: Int = 0, val guess: Boolean = false, val lead: Boolean = false)
    private val mkMid = ArrayList<Marker>()     // objectives, "!" (plain and daily), flight, vignettes
    private val mkTurnIn = ArrayList<Marker>()  // "?"
    private var turnInPx = FloatArray(0)        // the "?" screen centres, refilled each frame

    // ---- AVAILABLE QUESTS (QuestStore explains where they come from now). The addon's
    // map.me says who is asking. `done` arrives only now and then (login, a turn-in, every 5
    // minutes), so the last list seen is kept, and saved, because the app can start long after
    // the addon last sent it. Without a known level nothing is drawn: a "!" on every giver in
    // the zone would be worse than none.
    private var me: QuestStore.Me? = null
    // THE LOG, AT ONCE (the user on test 1545: "the quests on the minimap take forever to update if it gets accepted it still shows on
    // the minimap for like 30 seconds"): the Quests add-on's log document comes 0.25 s after an accept / turn-in / abandon, map.me and
    // map.quests only with the map's next full snapshot (the 15 s heartbeat, later after a fight). So the "!" of a recorded giver, the
    // "?" of a quest just handed in and a just-taken quest's objective follow the log document (QuestStore.live)
    private val logSeen = HashSet<Int>()           // every quest a log document listed this session
    private var logIds: Set<Int> = emptySet()       // the last log document's quests
    private var logReady: Set<Int> = emptySet()     // ... those of them ready to hand in
    private val logTurnedIn = HashSet<Int>()        // left the log while ready: handed in, until map.me.done says so
    private val logGone = HashSet<Int>()            // left the log (handed in or abandoned), until it is listed again

    /** the log document just applied (questById): what came, what went, what went while ready */
    private fun noteLog() {
        val now = HashSet(questById.keys)
        for (id in logIds) if (id !in now) { logGone.add(id); if (id in logReady) logTurnedIn.add(id) }
        logGone.removeAll(now); logTurnedIn.removeAll(now)
        logSeen.addAll(now)
        logIds = now
        logReady = questById.filterValues { it.optBoolean("ready") || it.optBoolean("done") }.keys.toHashSet()
    }

    /** who is asking, with the log document's word on what the player is on (QuestStore.live) */
    private fun liveMe(who: QuestStore.Me): QuestStore.Me = QuestStore.live(who, if (trackedKnown) logIds else null, logSeen, logTurnedIn)
    private var meSeen: JSONObject? = null         // the map.me object already absorbed
    private var meDone: Set<Int> = emptySet()
    private var meDoneLoaded = false
    private val mePrefs by lazy { context.getSharedPreferences("questme", Context.MODE_PRIVATE) }

    private fun absorbMe(m: JSONObject?) {
        val o = m?.optJSONObject("me") ?: return
        if (o === meSeen) return                    // update() runs every second on the same object
        meSeen = o
        if (!meDoneLoaded) {
            meDoneLoaded = true
            val saved = try { mePrefs.getString("done", "") ?: "" } catch (t: Throwable) { "" }
            // the saved list is ONE character's (the slot is not per character): it is used only for the same race and class at the
            // same or a higher level. A NEW character (the user, 2026-10-07, a level-1 in a starting area: "The mini map os missing
            // quests that I haven't accepted yet") starts with none until the game's own list arrives (login, else Map.lua's 5 min),
            // instead of the old character's hiding its starting quests
            val who = try { mePrefs.getString("who", "") ?: "" } catch (t: Throwable) { "" }
            if (saved.isNotEmpty() && sameCharacter(who, o)) meDone = saved.split(',').mapNotNull { it.toIntOrNull() }.toHashSet()
        }
        o.optJSONArray("done")?.let { a ->
            val set = HashSet<Int>(a.length() * 2)
            for (i in 0 until a.length()) set.add(a.optInt(i))
            if (set != meDone) {
                meDone = set
                logTurnedIn.clear()                 // the game's own list now (a turn-in ships it at once: Map.lua doneDirty)
                try { mePrefs.edit().putString("done", set.joinToString(",")).putString("who", whoOf(o)).apply() } catch (t: Throwable) {}
            }
        }
        val on = HashSet<Int>()
        o.optJSONArray("on")?.let { a -> for (i in 0 until a.length()) on.add(a.optInt(i)) }
        val lvl = o.optInt("lvl", 0)
        me = if (lvl > 0) QuestStore.Me(lvl, o.optInt("race", 0), o.optInt("cls", 0), on, meDone) else null
    }

    /** who a completed list belongs to: the character's GUID (map.me.g, Map.lua) when sent, else "level,race,class" */
    private fun whoOf(o: JSONObject): String {
        val g = o.optString("g", "")
        return if (g.isNotEmpty()) "g:$g" else "${o.optInt("lvl", 0)},${o.optInt("race", 0)},${o.optInt("cls", 0)}"
    }

    /** the saved list's owner [who] is the character in [o]: the same GUID; without one the same race and class, not a lower level
     *  (an unknown owner: no) */
    private fun sameCharacter(who: String, o: JSONObject): Boolean {
        val g = o.optString("g", "")
        if (who.startsWith("g:")) return g.isEmpty() || who.substring(2) == g
        if (g.isNotEmpty()) return false                               // an owner saved before the GUID: not known to be this one
        val w = who.split(',').mapNotNull { it.toIntOrNull() }
        if (w.size != 3) return false
        val lvl = o.optInt("lvl", 0); val race = o.optInt("race", 0); val cls = o.optInt("cls", 0)
        if (lvl <= 0 || race <= 0 || cls <= 0) return true            // the doc cannot tell: keep it
        return race == w[1] && cls == w[2] && lvl >= w[0]
    }

    /** "!" from QuestieDB (Quests' qdbavail) and from the harvester's recorded givers (map.qg), into mkMid */
    private fun deriveDbQuests(m: JSONObject) {
        val who = liveMe(me ?: return)
        val r = rect ?: return
        if (!r.valid) return
        // RECORDED givers first: the game itself listed their quests, so they replace QuestieDB's
        // guess for the same NPC, including an NPC that turned out to offer nothing.
        var recC: HashSet<Int>? = null
        var recO: HashSet<Int>? = null
        m.optJSONArray("qg")?.let { a ->
            for (i in 0 until a.length()) {
                val g = a.optJSONObject(i) ?: continue
                if (g.has("e")) (recC ?: HashSet<Int>().also { recC = it }).add(g.optInt("e"))
                if (g.has("o")) (recO ?: HashSet<Int>().also { recO = it }).add(g.optInt("o"))
                val x = g.optDouble("x", Double.NaN); val y = g.optDouble("y", Double.NaN)
                if (x.isNaN() || y.isNaN()) continue
                val offer = g.optJSONArray("offer") ?: continue
                val ids = IntArray(offer.length()) { offer.optInt(it) }
                if (QuestStore.offersRecorded(ids, who) && on(QuestLayers.Layer.AVAILABLE)) mkMid.add(Marker(x, y, SH_AVAIL))
            }
        }
        // QUESTIEDB'S AVAILABLE QUESTS for this map (Quests' qdbavail), when it has answered (the bundled Wrath givers left the app
        // with the art harvest, the user 2026-10-09); one "!" a giver, blue when every quest there is a repeatable / daily one; a
        // giver the game itself listed (map.qg, above) keeps its own mark
        qdbAvail[m.optInt("mapID", Int.MIN_VALUE)]?.let { av ->
            // per giver the strongest mark (the user's pick "Gold now + grey low", then "a dimmed yellow like it normally is"): gold
            // for a quest to take now, blue when all that is takeable now repeats, dimmed yellow when everything there is low-level
            val byGiver = LinkedHashMap<Long, Pair<QdbPins.AvailQ, Int>>()     // giver -> its spot, its strongest mark (3 / 2 / 1)
            for (q in av.q) {
                if (q.id in who.on || q.id in who.done) continue          // the app's lists may be newer than the add-on's answer
                // the Quests tab: low-level ones by their own switch (off by default), repeatable ones by Daily, the rest by Available
                if (!QdbPins.availShows(q.f, on(QuestLayers.Layer.LOW), showSoonQuests, showHolidayQuests)) continue
                if (q.f and QdbPins.AV_REPEAT != 0) { if (!on(QuestLayers.Layer.DAILY)) continue }
                else if (!on(QuestLayers.Layer.AVAILABLE)) continue
                if ((if (q.obj) recO else recC)?.contains(q.giver) == true) continue
                val key = if (q.giver != 0) (if (q.obj) -q.giver.toLong() else q.giver.toLong()) else q.id.toLong() shl 32
                val rank = when {
                    q.f and QdbPins.AV_TRIVIAL != 0 -> 1
                    q.f and QdbPins.AV_REPEAT != 0 -> 2
                    else -> 3
                }
                val was = byGiver[key]
                byGiver[key] = (was?.first ?: q) to max(was?.second ?: 0, rank)
            }
            for ((q, rank) in byGiver.values) mkMid.add(Marker(q.x, q.y,
                when (rank) { 3 -> SH_AVAIL; 2 -> SH_AVAIL_DAILY; else -> SH_AVAIL_LOW }, guess = true))
        }
    }

    private fun deriveMarkers(m: JSONObject?) {
        mkMid.clear(); mkTurnIn.clear()
        absorbMe(m)
        if (m != null) deriveDbQuests(m)
        if (m != null) {
            // THE QUEST LAYERS (QuestLayers; the user's Q1): a TRACKED quest's objective / turn-in as before (its switch: Tracked);
            // every OTHER quest of the log too, its objective a dimmer dot (Other), its turn-in the game's "?" (Turn-ins)
            val placed = HashSet<Int>()
            m.optJSONArray("quests")?.let { a ->
                for (i in 0 until a.length()) {
                    val q = a.optJSONObject(i) ?: continue
                    val id = q.optInt("questID", 0)
                    if (id != 0 && id in logGone) continue      // handed in / abandoned since this snapshot (the log document says)
                    if (questXY(q, qxy) == 0) continue
                    placed.add(id)
                    val tracked = shownQuest(id)
                    val done = q.optBoolean("done", false)
                    when {
                        tracked && !on(QuestLayers.Layer.TRACKED) -> {}
                        tracked -> if (done) mkTurnIn.add(Marker(qxy[0], qxy[1], SH_TURNIN, id)) else mkMid.add(Marker(qxy[0], qxy[1], SH_OBJECTIVE, id))
                        done -> if (on(QuestLayers.Layer.TURN_INS)) mkTurnIn.add(Marker(qxy[0], qxy[1], SH_TURNIN, id))
                        else -> if (on(QuestLayers.Layer.OTHER)) mkMid.add(Marker(qxy[0], qxy[1], SH_OBJ_OTHER, id))
                    }
                }
            }
            // a TRACKED quest taken since this snapshot: the log document's own spot for it (Quests.lua reads the same
            // C_QuestLog.GetQuestsOnMap), so its objective shows at once, not with the next snapshot
            if (trackedKnown && on(QuestLayers.Layer.TRACKED) && trackedMap == m.optInt("mapID", Int.MIN_VALUE)) {
                for ((id, e) in questById) {
                    if (id in placed || !shownQuest(id) || e.optBoolean("done") || e.optBoolean("ready")) continue
                    val x = e.optDouble("x", Double.NaN); val y = e.optDouble("y", Double.NaN)
                    if (x.isNaN() || y.isNaN()) continue
                    placed.add(id)
                    mkMid.add(Marker(x, y, SH_OBJECTIVE, id))
                }
            }
            // an untracked quest the game places nothing for on this map: QuestieDB's spots (its unfinished objectives', a few
            // nearest; or its turn-in once ready), the same rule as the cursor's line (CursorRoute.goals)
            if (trackedKnown && (on(QuestLayers.Layer.OTHER) || on(QuestLayers.Layer.TURN_INS))) {
                val mapId = m.optInt("mapID", Int.MIN_VALUE)
                val px = m.optDouble("x", Double.NaN); val py = m.optDouble("y", Double.NaN)
                for ((id, e) in questById) {
                    if (id in placed || shownQuest(id)) continue
                    val ready = e.optBoolean("ready") || e.optBoolean("done")
                    if (if (ready) !on(QuestLayers.Layer.TURN_INS) else !on(QuestLayers.Layer.OTHER)) continue
                    val pts = CursorRoute.goals(null, e, mapId)
                        .sortedBy { if (px.isNaN()) 0.0 else hypot(it[0] - px, it[1] - py) }.take(OTHER_SPOTS)
                    for ((k, p) in pts.withIndex()) if (ready) mkTurnIn.add(Marker(p[0], p[1], SH_TURNIN, id, guess = true))
                        else mkMid.add(Marker(p[0], p[1], SH_OBJ_OTHER, id, guess = true, lead = k == 0))
                }
            }
            // Quests AVAILABLE to pick up on this map, at the giver (addon: GetAvailableQuestLines,
            // trivial/grey ones already dropped). Not framed by the auto-zoom: they are offers,
            // not anything the player has agreed to go and do.
            m.optJSONArray("avail")?.let { a ->
                for (i in 0 until a.length()) {
                    val q = a.optJSONObject(i) ?: continue
                    val x = q.optDouble("x", Double.NaN); val y = q.optDouble("y", Double.NaN)
                    if (x.isNaN() || y.isNaN()) continue
                    val daily = q.optBoolean("daily", false)
                    if (!on(if (daily) QuestLayers.Layer.DAILY else QuestLayers.Layer.AVAILABLE)) continue
                    mkMid.add(Marker(x, y, if (daily) SH_AVAIL_DAILY else SH_AVAIL))
                }
            }
            // DUNGEON AND RAID ENTRANCES, the game's own (Map.lua dent): logged once a map for the probe (b-dungeon-entrances)
            dungeonNames.clear()
            m.optJSONArray("dent")?.let { a ->
                for (i in 0 until a.length()) {
                    val d = a.optJSONObject(i) ?: continue
                    val x = d.optDouble("x", Double.NaN); val y = d.optDouble("y", Double.NaN)
                    if (x.isNaN() || y.isNaN()) continue
                    mkMid.add(Marker(x, y, SH_DUNGEON, -(1000 + i)))
                    dungeonNames[-(1000 + i)] = d.optString("n", "")
                }
                val mid = m.optInt("mapID", 0)
                if (mid != dentLogged) {
                    dentLogged = mid
                    android.util.Log.i("WCMAP", "dungeon entrances on map $mid: ${a.length()}" + (if (a.length() > 0)
                        " (${(0 until a.length()).joinToString(", ") { a.optJSONObject(it)?.optString("n", "") ?: "" }})" else ""))
                }
            }
            m.optJSONArray("taxi")?.let { a ->
                for (i in 0 until a.length()) {
                    val t = a.optJSONObject(i) ?: continue
                    val x = t.optDouble("x", Double.NaN); val y = t.optDouble("y", Double.NaN)
                    if (x.isNaN() || y.isNaN()) continue
                    mkMid.add(Marker(x, y, SH_FLIGHT))
                }
            }
            m.optJSONArray("pois")?.let { a ->
                for (i in 0 until a.length()) {
                    val t = a.optJSONObject(i) ?: continue
                    val x = t.optDouble("x", Double.NaN); val y = t.optDouble("y", Double.NaN)
                    if (x.isNaN() || y.isNaN()) continue
                    mkMid.add(Marker(x, y, SH_VIGNETTE))
                }
            }
        }
        mkMid.sortBy { it.y }
        mkTurnIn.sortBy { it.y }
        if (turnInPx.size < mkTurnIn.size * 2) turnInPx = FloatArray(mkTurnIn.size * 2)
    }

    /** the game's type (UI art, fonts step). Set where the paints are USED: the kit can reach the
     *  device after this view is built, and a paint keeps the font it was given. */
    private fun fonts() {
        UiKit.asTitle(pTitle)
        UiKit.asBody(pSmall); UiKit.asNumber(pDist)
        // a label on the map has its halo for an edge, so no shadow on top of it
        UiKit.asBody(pLabel, shadow = false); UiKit.asBody(pHalo, shadow = false)
        UiKit.asBody(pLabelS, shadow = false); UiKit.asBody(pHaloS, shadow = false)
    }

    override fun onDraw(c: Canvas) {
        if (CustomPin.version != pinSeen) pinChanged()  // the pin set / cleared elsewhere (the Map room)
        MarkerArt.pin(context)                 // cp27: the route's pin and the objective's disc read once (UiKit draws the disc)
        fonts()
        val w = width.toFloat(); val h = height.toFloat()
        // the ground as a rect, not drawColor: while Home's card flies its parents do not clip, and drawColor fills the clip
        pFill.color = cInk
        c.drawRect(0f, 0f, w, h, pFill)
        if (morphOn && android.os.SystemClock.elapsedRealtime() - morphLastAt > MORPH_STALE_MS) morphEnd()
        // one value for the whole frame. The second term is a TEST SWITCH, read once a second:
        // `adb shell setprop log.tag.WCCOMPACT DEBUG` draws the Map room in compact mode, so the
        // mode can be looked at on the device before Home hosts it (`... INFO` turns it off).
        // While Home's open / close runs ([morph]) the FULL map's parts draw, whichever way it goes, faded by [mf].
        val compact = (this.compact && !morphOn) || compactForced()
        // a CAPITAL's small map is lean (the user's pick 2026-10-07, QdbPins.cityLeanKeeps): unmet guesses only for the city
        // essentials, no guessed "!"; what the player has met and the game's own live marks stay
        val cityLean = compact && WorldMapModel.CITY_ZONE.containsKey(map?.optInt("mapID", 0) ?: 0)
        val mf = morphFull()

        // never during Home's open / close (Home's showHeader follows its compact, which flips as a close begins)
        val header = !compact && showHeader && !morphOn
        val headerH = if (header) 72f else 0f
        if (header) {
            pFill.color = cPanel
            c.drawRect(0f, 0f, w, 72f, pFill)
            pFill.color = cBronze
            c.drawRect(0f, 71f, w, 72f, pFill)
        }

        val m = map
        if (m == null || !m.optBoolean("ok", false)) {
            if (compact) c.drawText(Tr.t("Waiting for the game"), 12f, 30f, pSmall)
            else c.drawText(Tr.t("Waiting for the game"), 24f, if (header) 48f else 56f, pTitle)
            return
        }

        if (header) {
            val zone = m.optString("zone", "Unknown")
            c.drawText(Tr.t(zone), 24f, 48f, pTitle)
            val sub = m.optString("subzone", "")
            if (sub.isNotEmpty() && sub != zone) {
                c.drawText(Tr.t(sub), 24f + pTitle.measureText(zone) + 18f, 48f, pSmall)
            }
        }

        // Load this zone's terrain art. Keyed on uiMapID, so walking Elwynn -> Stormwind swaps
        // the picture on the same frame the markers swap.

        // Draw from the PLAYBACK timeline when there is one: the arrow then moves at the
        // screen's rate rather than the packet's. Falls back to the raw payload whenever the
        // stream is stale or an older addon is loaded.
        val sm = smoothPos()
        val px = if (sm != null) sm[0].toDouble() else m.optDouble("x", Double.NaN)
        val py = if (sm != null) sm[1].toDouble() else m.optDouble("y", Double.NaN)
        if (probeOn()) android.util.Log.d(PROBE_TAG, "d ${System.currentTimeMillis()} $px $py")
        if (header) {
            val coord = if (px.isNaN()) "--" else String.format("%.1f, %.1f", px * 100, py * 100)
            pSmall.color = cText
            c.drawText(Tr.t(coord), w - headerRightInset - pSmall.measureText(coord) - 22f, 46f, pSmall)
            if (staleMs > 5000) {
                val s = "${staleMs / 1000}s old"
                pSmall.color = Color.parseColor("#D99A4E")
                c.drawText(Tr.t(s), w - headerRightInset - pSmall.measureText(s) - 22f, 68f, pSmall)
            }
        }
        pSmall.color = cDim

        // ---- the map field: the zone's 0..1 space, on the left.
        // The field takes the ART's aspect (every WoW zone map is 1002x668, i.e. 3:2). It used
        // to be square, which was harmless when the field was empty but would squash the real
        // map by 1.5x vertically.
        val listW = 0f              // the NEARBY/SERVICES column was removed; the map takes it all
        val pad = 22f
        val availW = w - listW - pad * 2
        val availH = h - headerH - pad * 2 - 26f
        val aspect = 1002f / 668f           // the zone maps' shape (both modes fill their view below anyway)
        var fw = availW
        var fh = fw / aspect
        if (fh > availH) { fh = availH; fw = fh * aspect }
        // Both modes FILL their view now; the projection below gives x and y their own extents, so
        // nothing is squashed (user 2026-09-29 17:30: "the map should fill the whole area, theres a
        // lot of empty space on the edges" -- the Map room used to keep the art's 3:2 inside pads).
        if (compact) { fw = w; fh = h } else { fw = w; fh = h - headerH }
        val left = 0f
        val top = if (compact) 0f else headerH
        val side = fw                       // button column + filter box still key off the width

        pFill.color = cField
        c.drawRect(left, top, left + fw, top + fh, pFill)
        // not during Home's open / close (it would pop in and out with the glide)
        if (!compact && !header && !morphOn && staleMs > 5000) staleNote = "${staleMs / 1000}s old" else staleNote = null

        if (!compact) {                     // the Map room's gestures measure against ITS field
            lastSide = side
            lastFieldW = fw
            lastFieldH = fh
            lastFieldTop = top
        }
        // View centre in map space: the player when following (minimap behaviour), else the pan.
        //
        // AT ZOOM 1 THE CENTRE IS ALWAYS THE ZONE, never the player. The class contract is
        // "zoom 1 = whole zone", and centring on the player instead pushed the map off the
        // field by however far the player was from the middle -- with an empty field that only
        // shifted some dots, but with real art it means the zone is never once shown whole.
        // THE GLIDE HOME. Eased from where the view sat when you stopped dragging toward the
        // LIVE player position -- not toward a snapshot of it, so if you keep walking the view
        // chases you instead of landing where you used to be. Cubic ease-out: quick off the
        // mark, soft on arrival, which reads as the map catching up rather than snapping.
        if (!compact) recentreFrom?.let { from ->
            val t = (System.currentTimeMillis() - recentreStart).toFloat() / RECENTRE_MS
            if (t >= 1f || px.isNaN() || py.isNaN()) {
                recentreFrom = null
                followPlayer = true
                if (!focusRestoreZoom.isNaN()) {
                    // home from a focus: give back the zoom the player had. With the auto-framer
                    // on, it takes over from here instead, starting at the current zoom.
                    if (autoZoom) autoZoomCur = zoom
                    else { zoomEase = focusRestoreZoom; lastZoomEaseAt = 0L }
                    focusRestoreZoom = Float.NaN
                }
            } else {
                val inv = 1f - t
                val e = 1f - inv * inv * inv
                panX = from[0] + (px.toFloat() - from[0]) * e
                panY = from[1] + (py.toFloat() - from[1]) * e
                postInvalidateOnAnimation()
            }
        }

        // ---- AUTO-FRAMING. Decide what the view should CONTAIN, then solve for centre+zoom.
        if (!compact) stepFixedZoom()
        val frame = if (!compact && autoZoom && followPlayer && recentreFrom == null)
            computeFrame(m, px, py) else null
        if (frame != null) {
            // Ease toward the target rather than snapping. Exponential smoothing, not a timed
            // tween, because the target moves continuously as the player walks -- a tween would
            // restart every frame and never arrive.
            //
            // The rate is PER SECOND, not per frame. It used to be a flat 0.14 per draw, which
            // was tuned when the view only redrew when a packet arrived, about ten times a
            // second. Now it redraws at 120, and a flat per-frame constant would converge
            // twelve times faster -- the glide would become a snap, silently, purely because
            // the frame rate went up.
            val nowMs = android.os.SystemClock.elapsedRealtime()
            val fdt = if (lastCamAt == 0L) 0.1f else ((nowMs - lastCamAt) / 1000f).coerceIn(0f, 0.25f)
            lastCamAt = nowMs
            val k = 1f - exp(-fdt / CAM_TAU)
            val pxF = px.toFloat()
            val pyF = py.toFloat()
            val ax = frame[3]
            val ay = frame[4]
            if (camAncX.isNaN()) {
                // first frame, or back from a manual pan: start from what is on screen
                camResX = lastViewCx - ax * pxF
                camResY = lastViewCy - ay * pyF
            } else if (ax != camAncX || ay != camAncY) {
                // re-base so a change of anchor does not move the camera by itself
                camResX += (camAncX - ax) * camLastPx
                camResY += (camAncY - ay) * camLastPy
            }
            camAncX = ax; camAncY = ay
            camLastPx = pxF; camLastPy = pyF
            camResX += (frame[0] - ax * pxF - camResX) * k
            camResY += (frame[1] - ay * pyF - camResY) * k
            autoCx = ax * pxF + camResX
            autoCy = ay * pyF + camResY
            autoZoomCur += (frame[2] - autoZoomCur) * k
            if (abs(frame[0] - autoCx) > 1e-4f || abs(frame[1] - autoCy) > 1e-4f ||
                abs(frame[2] - autoZoomCur) > 0.01f) postInvalidateOnAnimation()
            zoom = autoZoomCur.coerceIn(zoomFloor, ZOOM_MAX)           // from out on the world it eases back in (2026-11-17)
            panX = autoCx; panY = autoCy
        } else if (!compact) {
            camAncX = Float.NaN
        }

        // HOME'S MAP ZOOMED OUT (2026-11-17): how far out the zoom may go this frame (the whole world with the Map room's art, else the
        // zone), and the pan's room; a floor that rose (the art went) brings the zoom back to it
        if (!compact) { worldFrame(m.optInt("mapID", 0), fw, fh); if (zoom < zoomFloor) { zoom = zoomFloor; autoZoomCur = zoom } } else zoomFloor = 1f
        // the whole zone centred: at the zone's zoom, never on the controls page (its pan is the cursor's) nor zoomed out past it
        val zoneView = !compact && !controls && zoom <= 1.001f && zoom >= 0.999f && !(frame != null && frame[2] > 1.001f)
        val cxMap = if (compact) (if (px.isNaN()) 0.5f else px.toFloat())
                    else if (zoneView) 0.5f else if (frame != null) autoCx
                    else if (followPlayer && !px.isNaN()) px.toFloat() else panX
        val cyMap = if (compact) (if (py.isNaN()) 0.5f else py.toFloat())
                    else if (zoneView) 0.5f else if (frame != null) autoCy
                    else if (followPlayer && !py.isNaN()) py.toFloat() else panY
        if (!compact) { lastViewCx = cxMap; lastViewCy = cyMap }
        // The Map room's field has the art's aspect, so one half-extent serves both axes. The
        // compact field has whatever shape the host gives it, so x and y get their own: the
        // width shows minimapYd yards (the indoor width inside a building, if that is closer),
        // and the height shows as many yards as the same pixels-per-yard fits.
        var halfX = 0.5f / zoom
        var halfY = halfX
        if (!compact && fw > 0f) {
            // the room's field is no longer the art's 3:2: the height shows as many yards as the
            // width's pixels-per-yard fits
            val rc = rect
            halfY = if (rc != null && rc.valid) halfX * rc.width.toFloat() / rc.height.toFloat() * (fh / fw)
                    else halfX * aspect * (fh / fw)
            lastHalfX = halfX; lastHalfY = halfY
        }
        if (compact) {
            val rc = rect
            if (rc != null && rc.valid && fw > 0f) {
                val yd = compactYd().toFloat()
                halfX = (yd / 2f / rc.width.toFloat()).coerceIn(0.5f / ZOOM_MAX / 4f, 0.5f)
                halfY = halfX * rc.width.toFloat() / rc.height.toFloat() * (fh / fw)
            } else {
                halfX = 0.5f / 8f
                halfY = if (fw > 0f) halfX * aspect * (fh / fw) else halfX
            }
        }
        val half = halfX
        // THE TRACKER covers the field's left side (drawTracker): keep the view's centre in the middle
        // of the part it leaves, so nothing under the list is lost -- inside the Goldshire inn the list
        // hid the red exit (seen on UI Art's emulator). Not at whole-zone view, which must show it all.
        listKNow = stepListK()                           // the controls page's compact list (its width this frame)
        val trackPx = if (!compact && showTracker && items.isNotEmpty() && !zoneView)
            trackerW(fw) + BTN_GAP else 0f
        var cxView = cxMap - (trackPx / 2f) / fw * (2f * halfX)
        var cyView = cyMap
        // the small map: the player lower by half of what the host's card covers (compactCover), so its arrow has room above
        if (compact && fh > 0f) cyView -= compactDown() / fh * (2f * halfY)
        if (!compact) lastTrackPx = trackPx
        // HOME'S OPEN / CLOSE ([morph]): the glide's projection stands in for the mode's own. The scale goes in log space and
        // the player's spot on a straight line (both in Home's px) from what was on screen at the start to the other mode's
        // framing at the slot's FINAL size; this frame's box only says how much of the map shows around them.
        if (morphOn && morphOk && !px.isNaN() && !py.isNaN() && fw > 0f && fh > 0f) {
            val rc = rect
            val okT = if (morphOpening) fullMapping(m, px, py, morphTo, morphMap) else compactMapping(morphTo, morphMap)
            if (okT && rc != null && rc.valid) {
                val k = morphK
                val s = exp(ln(morphS0) + (ln(morphMap[2]) - ln(morphS0)) * k)
                val sY = s * rc.height.toFloat() / rc.width.toFloat()
                val plx = morphP0x + (morphMap[0] - morphP0x) * k - hostX()
                val ply = morphP0y + (morphMap[1] - morphP0y) * k - hostY()
                halfX = fw / (2f * s); halfY = fh / (2f * sY)
                cxView = px.toFloat() - (plx - left) / s + halfX
                cyView = py.toFloat() - (ply - top) / sY + halfY
            }
        }
        fun sx(v: Double) = (left + ((v.toFloat() - (cxView - halfX)) / (halfX * 2f)) * fw)
        fun sy(v: Double) = (top + ((v.toFloat() - (cyView - halfY)) / (halfY * 2f)) * fh)
        // the custom pin's long press turns a spot back into the map's 0..1 (the full map's projection, this frame)
        if (!compact && !morphOn) { proj[0] = left; proj[1] = top; proj[2] = fw; proj[3] = fh; proj[4] = cxView; proj[5] = cyView; proj[6] = halfX; proj[7] = halfY }
        pinWayDrawn = false
        // what this frame drew, for the next glide's start (Home's px)
        drawnS = if (halfX > 0f) fw / (2f * halfX) else 0f
        drawnMx = px; drawnMy = py
        if (!px.isNaN() && !py.isNaN()) { drawnPx = hostX() + sx(px); drawnPy = hostY() + sy(py) }
        else { drawnPx = Float.NaN; drawnPy = Float.NaN }
        drawnHints = hintsOn()
        fun onField(fx: Float, fy: Float) =
            fx >= left - 40f && fx <= left + fw + 40f && fy >= top - 20f && fy <= top + fh + 20f

        // ---- THE TERRAIN: the minimap tiles, drawn through the SAME projection as the markers (pan and zoom move tiles and
        // markers by one transform). A small copy of each tile at any width (no zone picture underneath any more: phase 1 of the
        // art harvest), the full tile over it while the view is close (user 2026-09-29 14:58: the shrunk picture was the blur).
        // World: x north, y west; an ADT's west edge is y = (32 - col) * 533.333, its north edge x = (32 - row) * 533.333.
        // No tiles on the device yet (the harvest still building), or a continent's worth on screen: the old grid.
        // HOME'S MAP ZOOMED OUT (2026-11-17): past the zone the Map room's art lies under everything (WorldArt: the room's own renderer and
        // pictures), the zone's 0..1 on it through this projection; the tiles fade out over it down to half the zone, then are not drawn
        worldDrew = false; terrainDrew = false; paintedConts = 0; otherTiles = 0; seaPictures = 0; terrainPictures = 0; terrainFallbacks = 0
        // THE CONTINENT UNDER THE VIEW (the user, 2026-11-17: "when zooming out and then zooming in on the other continent the screen goes
        // black"): the close tiles below are only the PLAYER's continent's, through the player's zone rect, so zoomed back in over the
        // other continent nothing was drawn. There the art stays on at any zoom (its terrain if built, else its painted picture and zone
        // art), the player's tiles are not drawn, and its pictures are not freed until the view is back on the player's continent.
        // Which continent: the one whose box holds the view's middle (what fills the field), else the controls' cursor.
        val rA = rect
        val aimCont = if (!compact && !morphOn && rA != null && rA.valid && worldFull()) worldArt?.aim(m.optInt("mapID", 0),
            if (controls) listOf(floatArrayOf(cxView, cyView), floatArrayOf(curU, curV)) else listOf(floatArrayOf(cxView, cyView))) else null
        // (review: also the sea between the boxes - nobody's: the art stays on there too, under the player's own tiles, so the field is
        // never the bare grid and the pictures are not freed and read again on each crossing)
        val offOwn = aimCont != null && rA != null && aimCont != rA.continent
        val otherCont = offOwn && aimCont!! >= 0
        otherContDrawn = otherCont
        terrainAim = aimCont ?: Int.MIN_VALUE
        if (!compact && !morphOn && (zoom < 0.999f || offOwn) && worldFull()) worldArt?.let { wa ->
            worldZr.set(sx(0.0), sy(0.0), sx(1.0), sy(1.0)); worldClip.set(left, top, left + fw, top + fh)
            worldAsked = true
            // Terrain (the default): the minimap's terrain all the way out; the painted art only where there is none for this continent.
            // The style is for zoomed OUT: at the zone's width and closer over another continent its own terrain and close tiles, as on
            // the player's own (review: Painted stayed on the upscaled painting there)
            val rt = rect
            // (review 2: over the open sea between the boxes at the zone's width and closer the terrain is only its deep sea - a dark
            // field that looks the same as the black screen the user reported; the sea has no terrain of its own, so it is the painted
            // world's sea there, as the per-continent rule's fallback. Zoomed out the terrain's sea stays: the lands are in view)
            // (water depth, 2026-11-17: Terrain's sea is now WaterDepth's navy-teal, not a dark field, and the gradient off each coast runs
            // into it: in Terrain the sea between stays the terrain's, no switch to the painting at the boxes' edges; Painted as it was)
            val seaPainted = aimCont == WorldArt.SEA && zoom >= 0.999f && !worldTerrain()
            val styleT = (worldTerrain() && !seaPainted) || (otherCont && zoom >= 0.999f)
            val tIdx = if (styleT && rt != null && rt.valid) TerrainOverview.index(this) else emptyMap()
            if (tIdx == null && !worldTerrain()) {
                // Painted, the index still being read for the close view of another continent: its painting meanwhile
            } else if (tIdx == null) {
                // the minimap index is being read (a moment, once): the sea, not the painted art for a frame
                pFill.color = WaterDepth.DEEP; c.drawRect(left, top, left + fw, top + fh, pFill)
                terrainDrew = true; worldDrew = true
            } else if (rt != null && ((worldTerrain() && !seaPainted && tIdx[rt.continent]?.isNotEmpty() == true) || aimCont?.let { tIdx[it] }?.isNotEmpty() == true)) {
                // the other continent seen at the zone's width and closer: its water a sea colour (the player's own keeps its look)
                terrainDrew = drawTerrainOut(c, wa, m.optInt("mapID", 0), rt, left, top, fw, fh, cxView, cyView, halfX, halfY)
                worldDrew = terrainDrew
            }
            if (!terrainDrew) worldDrew = wa.paintUnder(c, m.optInt("mapID", 0), worldZr, worldClip, this) { frame ->
                if (rt != null && rt.valid) drawPaintedStandIn(c, wa, m.optInt("mapID", 0), rt, frame, cxView, cyView, halfX, halfY, left, top, fw, fh)
            }
        }
        // the user's pick (2026-11-17, "Free on zoom-in"): back on the zone, the big pictures go at once (the next zoom-out reads them again)
        else if (!compact && !morphOn && zoom >= 0.999f && !offOwn && worldAsked) { worldAsked = false; worldArt?.release() }
        val tileShare = if (otherCont) 0f else if (worldDrew && !terrainDrew) 1f - worldShare(zoom) else 1f
        val rT = rect
        var terrain = (worldDrew && (tileShare <= 0.001f || offOwn)) || terrainDrew
        var drew = false; var allAbsent = true           // a tile drawn this frame; every tile here looked for and not on the device
        if (rT != null && rT.valid && MinimapTiles.has(rT.continent) && tileShare > 0.001f) {
            val adt = MinimapTiles.ADT
            val wyW = rT.left - (cxView - halfX) * rT.width; val wyE = rT.left - (cxView + halfX) * rT.width
            val wxN = rT.top - (cyView - halfY) * rT.height; val wxS = rT.top - (cyView + halfY) * rT.height
            val c0 = floor(32 - wyW / adt).toInt(); val c1 = floor(32 - wyE / adt).toInt()
            val r0 = floor(32 - wxN / adt).toInt(); val r1 = floor(32 - wxS / adt).toInt()
            val n = (c1 - c0 + 1) * (r1 - r0 + 1)
            if (n in 1..SMALL_TILES_MAX) {
                terrain = true
                val sample = if (n <= QUARTER_TILES_MAX) 4 else 8
                val full = 2f * halfX * rT.width.toFloat() <= TILE_MAX_YD
                pArt.alpha = (255 * tileShare).toInt().coerceIn(0, 255)
                c.save()
                c.clipRect(left, top, left + fw, top + fh)
                // nothing of the world under them: the sea where this continent has no ADT is its depth field's (WaterDepth), over the
                // deep colour, so a coast's gradient does not stop at the last tile (only once the field is built: before, the old ground)
                if (!worldDrew) WaterDepth.field(rT.continent, this)?.let { f ->
                    pFill.color = WaterDepth.DEEP; pFill.alpha = pArt.alpha
                    c.drawRect(left, top, left + fw, top + fh, pFill)
                    pFill.alpha = 255
                    f.sea?.let { sb ->
                        seaDst.set(sx(rT.nx((32 - f.c0) * adt)), sy(rT.ny((32 - f.r0) * adt)),
                            sx(rT.nx((32 - f.c0 - f.w / WaterDepth.FIELD_PX) * adt)), sy(rT.ny((32 - f.r0 - f.h / WaterDepth.FIELD_PX) * adt)))
                        seaDst.sort()
                        c.drawBitmap(sb, null, seaDst, pArt); seaPictures++
                    }
                }
                for (row in r0..r1) for (col in c0..c1) {
                    // half a pixel of overlap so filtered neighbours never show a hairline between them
                    tileDst.set(sx(rT.nx((32 - col) * adt)) - 0.5f, sy(rT.ny((32 - row) * adt)) - 0.5f,
                                sx(rT.nx((31 - col) * adt)) + 0.5f, sy(rT.ny((31 - row) * adt)) + 0.5f)
                    MinimapTiles.get(rT.continent, col, row, sample) { invalidate() }?.let { c.drawBitmap(it, null, tileDst, pArt); drew = true }
                        ?: run { if (!MinimapTiles.absent(rT.continent, col, row, sample)) allAbsent = false }
                    if (full) MinimapTiles.get(rT.continent, col, row) { invalidate() }?.let { c.drawBitmap(it, null, tileDst, pArt); drew = true }
                }
                c.restore()
                pArt.alpha = 255
            }
        }
        if (!terrain) {
            // no tiles for this map (yet): keep the old grid so the field is not a blank slab
            for (i in 1..3) {
                c.drawLine(left + fw * i / 4f, top, left + fw * i / 4f, top + fh, pGrid)
                c.drawLine(left, top + fh * i / 4f, left + fw, top + fh * i / 4f, pGrid)
            }
        }
        // issues #316 #317 #284 (1.0.32, "its black with blue zones", "game art shows its finished but map is still empty"): Home's map
        // pictures not made yet (the background art builds them while the game is closed): said in the Map room's words, under the markers
        // (review: also over this continent's folder with no tile here yet - the step part-way - not only with no folder at all)
        val tilesShown = HomeMapNote.terrainShown(terrain, drew || worldDrew, allAbsent && !worldDrew, artNote != null)
        artNote = if (HomeMapNote.shows(morphOn, tilesShown, MinimapTiles.building())) HomeMapNote.TEXT
            else if (HomeMapNote.otherShows(morphOn, offOwn, worldDrew)) HomeMapNote.NOT_BUILT else null
        // the floorplan sits ON the terrain, under every marker -- same projection, so it
        // lines up with the world by construction rather than by a second transform
        val flPlace = placeHere(m)
        // 2026-11-23 (Ironforge: "I cant see iron forges map at all when walking around in it"): indoors in a capital, the game's own
        // indoor art of the groups the player is in, by position (A: IndoorCityArt), our built room on top where there is one. 1526 (the
        // user: "I want it to look like its still part of the world around it"): on the outdoor map as everywhere else, in the city's own
        // shape (its gaps dark), never its painted map (1524's B) nor a dark rectangle over its footprint
        val indoorsNow = indoorsNow(m)
        val citySel = if (rect != null) cityArtHere(m, indoorsNow, flPlace) else null
        // (review: on the open map, in the part the quest list leaves - where the player is centred - not under the list)
        artNote?.let { drawArtNote(c, it, left + trackPx, top, fw - trackPx, fh, compact) }
        cityArtDrawn = 0; cityMosaicDrawn = false; indoorNoteDrawn = false
        if (citySel != null && flPlace == null && rect != null) {
            // (1526: no scrim - the outdoor map as everywhere else around the city's own shape)
            c.save()
            c.clipRect(left, top, left + fw, top + fh)
            drawCityArt(c, citySel, left, top, fw, fh, ::sx, ::sy)
            c.restore()
        }
        // 4 (2026-11-23): indoors with no indoor map at all here, said on the map, not a silent blur (Home's column and the open map);
        // 1526: in a capital, where the player stands on none of the game's art (between its groups) though the city is drawn around
        if (HomeMapNote.indoorShows(morphOn, indoorsNow, flPlace != null, citySel != null && citySel.pick.own >= 0, artNote != null, indoorNoteDue(m))) {
            drawArtNote(c, HomeMapNote.INDOOR, left + trackPx, top, fw - trackPx, fh, compact); indoorNoteDrawn = true
        }
        if (flPlace != null && rect != null) {
            val bl = floorBlend(flPlace)
            val lo = bl[0].toInt()
            val hiIdx = bl[1].toInt()
            val u = bl[2]
            // the storeys' plans first (asked for off the UI thread; null until decoded), the one you are on before the ghosts
            val bmLo = if (lo >= 0) planBitmap(flPlace.levels[lo].img) else null
            val bmHi = if (lo >= 0 && u > 0f) planBitmap(flPlace.levels[hiIdx].img) else null
            // the game's own floor art where it has some (b-interiors-game-art)
            val artLo = if (lo >= 0) levelArtOf(flPlace, lo) else null
            val artHi = if (lo >= 0 && u > 0f) levelArtOf(flPlace, hiIdx) else null
            c.save()
            c.clipRect(left, top, left + fw, top + fh)
            // Indoors the frame is ~60 yd wide, and 0.96 px/yd terrain at 34x is a smear that
            // fights the plan for attention. Scrim it: the roof and the road outside still
            // give you your bearings, just quietly. No plan decoded yet: the outdoor map as it is.
            // A capital (1526): no scrim - the outdoor map as everywhere else around the city's own shape, the game's art of the groups
            // around the room (A) in place on it, the room on top
            pScrim.color = (0xA0 shl 24) or IndoorCityArt.DARK_RGB
            if (citySel == null && (bmLo != null || bmHi != null || artLo != null)) c.drawRect(left, top, left + fw, top + fh, pScrim)
            if (citySel != null) drawCityArt(c, citySel, left, top, fw, fh, ::sx, ::sy)
            // ALWAYS DRAW THE WHOLE BUILDING. The storeys you are not on are stroked as
            // ghosts, cool below and warm above, so being on the wrong one is one glance from
            // being obvious instead of being a dead end.
            for (i in flPlace.levels.indices) {
                if (i == lo || (u > 0f && i == hiIdx)) continue
                // Only the storeys within reach. Ghosting all twelve floors of a city
                // district is unreadable AND costs a bitmap each; two either way is what a
                // person can actually relate to where they are standing.
                if (lo >= 0 && abs(i - lo) > 2) continue
                planBitmap(flPlace.levels[i].outline, half = true)?.let { ob ->
                    drawPlan(c, flPlace, flPlace.levels[i], ob, if (i < lo) 70 else 62, ::sx, ::sy)
                }
            }
            if (lo >= 0) {
                // unsure -> everything at 55%, which is how the map says so without words
                val k = if (floorUnsure()) 0.55f else 1f
                // the storey above / below still decoding: the one you are on stays whole until it lands
                val uLo = if (bmHi == null && artHi == null) 0f else u
                val aLo = (255 * (1f - uLo) * k).toInt(); val aHi = (255 * u * k).toInt()
                if (artLo == null || !drawGameStorey(c, flPlace, flPlace.levels[lo], artLo, aLo, ::sx, ::sy))
                    bmLo?.let { bm -> drawPlan(c, flPlace, flPlace.levels[lo], bm, aLo, ::sx, ::sy) }
                if (u > 0f && (artHi == null || !drawGameStorey(c, flPlace, flPlace.levels[hiIdx], artHi, aHi, ::sx, ::sy)))
                    bmHi?.let { bm -> drawPlan(c, flPlace, flPlace.levels[hiIdx], bm, aHi, ::sx, ::sy) }
                // the storey's exits and ups and downs, fading with the storey itself
                drawZones(c, flPlace, flPlace.levels[lo], (1f - u) * k, ::sx, ::sy)
                if (u > 0f) drawZones(c, flPlace, flPlace.levels[hiIdx], u * k, ::sx, ::sy)
            }
            c.restore()
        }

        if (compact) {
            spine.clear()
            if (compactZoomButtons) {
                // the Map room's own buttons, a little smaller, fading like the Map room's (user
                // 2026-09-29 17:00: "yes but make sure it fades like normal"); still tappable while faint
                val bs = min(BTN_SIZE, min(fw, fh) / 4.5f)
                val hs = max(bs, MIN_TOUCH_PX)            // touch box: never under 48 dp
                val g = BTN_GAP * 0.6f
                val x1 = left + fw - g; val y0 = top + g + buttonTopInset
                cBtnIn = RectF(x1 - hs, y0, x1, y0 + hs)
                cBtnOut = RectF(x1 - hs, y0 + hs, x1, y0 + 2 * hs)
                cBtnDrawIn.set(cBtnIn.centerX() - bs / 2, cBtnIn.centerY() - bs / 2, cBtnIn.centerX() + bs / 2, cBtnIn.centerY() + bs / 2)
                cBtnDrawOut.set(cBtnOut.centerX() - bs / 2, cBtnOut.centerY() - bs / 2, cBtnOut.centerX() + bs / 2, cBtnOut.centerY() + bs / 2)
                // drawn in the OVERLAY pass at the end of onDraw, above every map marker
            } else {
                cBtnIn = RectF(); cBtnOut = RectF()
            }
            if (trailLive()) postInvalidateOnAnimation()
        }
        if (!compact) {
        val lineA = pLine.alpha; val smallA = pSmall.alpha
        if (mf < 1f) { pLine.alpha = (lineA * mf).toInt(); pSmall.alpha = (smallA * mf).toInt() }
        c.drawRect(left, top, left + fw, top + fh, pLine)
        c.drawText(Tr.t("N"), left + fw / 2f - 8f, top + 26f, pSmall)
        pLine.alpha = lineA; pSmall.alpha = smallA

        // THE BOTTOM-RIGHT GROUP (see ROOM_EDGE): minus in the corner, plus above it
        val box = MIN_TOUCH_PX
        val br = left + fw - ROOM_EDGE
        val bb = top + fh - ROOM_EDGE - buttonBottomInset - (if (hintsOn()) HINT_BAND else 0f)
        btnOut = RectF(br - box, bb - box, br, bb)
        btnIn = RectF(btnOut.left, btnOut.top - box, btnOut.right, btnOut.top)
        // THE FILTER in the TOP RIGHT corner, as in the other rooms (the user, 2026-10-07: "the filter buton to be there like in
        // other menus and open it with start"; UI Art's box), its key's glyph to its left (Select / View since 2026-10-09: Start
        // is the pause wheel from every room); the bottom-right one is gone
        btnFilter = RectF(left + fw - 84f, top + 16f, left + fw - 22f, top + 78f)
        centred(btnInDraw, btnIn, BTN_SIZE); centred(btnOutDraw, btnOut, BTN_SIZE); centred(btnFilterDraw, btnFilter, BTN_SIZE)
        // The recentre button is GONE -- walking recentres on its own now. btnHome is kept as
        // an empty rect so nothing can hit-test into it.
        btnHome = RectF()
        // NO FADE in the Map room (same message: "When clicking on the map dont make those buttons
        // fade anymore"); Home's small map keeps its fade (the user's 17:00 answer)
        // the buttons, the storey spine and the tracker are drawn in the OVERLAY pass at the end of
        // onDraw: the map's markers drawn after this point used to land ON TOP of them

        if (trailLive()) postInvalidateOnAnimation()

        // the scale label is drawn in the OVERLAY pass, above the pins (a quest "!" sat on it)
        }

        // HOME'S MAP CONTROLS: the game's cursor (the golden lines, the reticle) at the cursor's spot, under the marks as in the Map room
        if (controls && !compact && !morphOn) {
            cursorX = sx(curU.toDouble()); cursorY = sy(curV.toDouble())
            MapReticle.lines(c, cursorX, cursorY, RectF(left + trackPx, top, left + fw, top + fh - (if (hintsOn()) HINT_BAND else 0f)))
            val t = ((System.currentTimeMillis() - cursorShownAt) / WorldMapRoomView.INTRO_MS.toFloat()).coerceIn(0f, 1f)
            MapReticle.reticle(c, cursorX, cursorY, t)
            if (t < 1f) postInvalidateOnAnimation()
        } else { cursorX = Float.NaN; cursorY = Float.NaN }

        // ---- QUEST AREAS, BEFORE ANY ICON (deriveQuestAreas). Shading on the terrain, so it goes
        // under every icon on the map, service pins included, and it is clipped to the field.
        // The objective's gold dot is drawn with the markers, further down.
        if (qAreas.isNotEmpty() || qCircles.isNotEmpty()) {
            val fl = left; val ft = top; val fr = left + fw; val fb = top + fh
            c.save()
            c.clipRect(fl, ft, fr, fb)
            for (qa in qAreas) {
                val ax0 = sx(qa.minX.toDouble()); val ax1 = sx(qa.maxX.toDouble())
                val ay0 = sy(qa.minY.toDouble()); val ay1 = sy(qa.maxY.toDouble())
                if (ax1 < fl || ax0 > fr || ay1 < ft || ay0 > fb) continue
                qPath.reset()
                // a QuestieDB area is never narrower on screen than QdbAreas.FLOOR_PX, so it reads as an area, not a marker or a
                // dot (UI Art): its outline is scaled up about its middle when the zoom would draw it smaller
                val span = max(ax1 - ax0, ay1 - ay0)
                val k = if (qa.floored) QdbAreas.floorK(span) else 1f
                val mx = (ax0 + ax1) / 2f; val my = (ay0 + ay1) / 2f
                for (j in qa.xs.indices) {
                    var vx = sx(qa.xs[j].toDouble()); var vy = sy(qa.ys[j].toDouble())
                    if (k != 1f) { vx = mx + (vx - mx) * k; vy = my + (vy - my) * k }
                    if (j == 0) qPath.moveTo(vx, vy) else qPath.lineTo(vx, vy)
                }
                qPath.close()
                if (qa.focused) {
                    c.drawPath(qPath, pAreaFill); c.drawPath(qPath, if (qa.traced) pAreaRimDash else pAreaRim)
                } else c.drawPath(qPath, if (qa.traced) pAreaLineDash else pAreaLine)
            }
            val rr = rect
            for (qc in qCircles) {
                val ccx = sx(qc.x); val ccy = sy(qc.y)
                val rad = if (rr != null && rr.valid) abs(sx(qc.x + AREA_CIRCLE_YD / rr.width) - ccx) else 40f
                if (ccx + rad < fl || ccx - rad > fr || ccy + rad < ft || ccy - rad > fb) continue
                if (qc.focused) { c.drawCircle(ccx, ccy, rad, pAreaFill); c.drawCircle(ccx, ccy, rad, pAreaRim) }
                else c.drawCircle(ccx, ccy, rad, pAreaLine)
            }
            c.restore()
        }

        // ---- THE SERVICE LAYER, drawn UNDER the live markers.
        // JUST THE ICON, FLOATING. User ruling 2026-09-27: "the actual icon instead of disks. So
        // like just a floating anvil", at about twice the old 19 px. There is no disc, no ring
        // and no shadow behind a pin. None is needed: mocked at SVC_ICON_PX over the real art of
        // Elwynn grass, Dun Morogh snow and Stormwind stone, every cell of the strip stays
        // legible on its own, because the ObjectIcons cells carry their own dark outline and the
        // Interface\Icons cells carry their own square frame.
        // ONE LOOK FOR EVERY PIN. A bundled guess (3.3.5a world DB: right geography, but WoW:
        // Forever adds NPCs and reorganises city trainers, so it is only a hint) and a visited
        // one (the player has opened this NPC's frame) are drawn IDENTICALLY, on the user's call.
        // Provenance is not drawn at all any more. It survives in exactly two places: the ORDER
        // below, which decides who wins a crowded cell, and the de-duplication of an NPC that
        // was met somewhere other than where the bundle puts it (`mv`, in deriveServiceLayer).
        // NO NAMES ON THE MAP. Labelling these was a wall of overlapping text the moment the
        // zoom passed 2.2x -- Stormwind alone has 217 of them. The icon says what it is, which
        // is the question a glance asks; the name is not.
        // DECLUTTER. Goldshire stacks six vendors inside one icon's width and the result was a
        // pile, not information. One icon per (kind, screen cell): a second vendor in the same
        // spot tells the player nothing the first did not, and as they zoom in the cells
        // separate and the rest appear on their own. The cell grows WITH the icon: it was 18 px
        // for a 19 px icon and is SVC_CELL_PX (36) for a 38 px one, the same ratio. Two same-kind
        // icons collapse to one when their centres fall in the SAME 36 px grid cell, and that
        // needs their centres within 36 px of each other on each axis (so the 38 px icons would
        // overlap). It is necessary, not sufficient: this is a grid, not a spacing test, so two
        // centres a pixel apart either side of a cell edge land in different cells and both draw.
        // That is the price of an O(1) claim per pin on a layer that can hold 400 of them every
        // frame.
        resetClaims(left - 40f, top - 20f, fw + 80f, fh + 40f)     // onField's bounds

        // FLIGHT POINTS CLAIM FIRST. A live taxi node (drawn with the markers below, at the same
        // SVC_ICON_PX) and the flightmaster's service pin beside it are the same winged boot a few
        // yards apart: two boots for one flight point. So every on-field taxi node takes its
        // Ic.FLIGHT cell before any service pin is placed, and a flightmaster's boot in that cell
        // gives it up. The node wins because it is the game's own live data.
        for (i in 0 until mkMid.size) {
            val mk = mkMid[i]
            if (mk.shape != SH_FLIGHT) continue
            val cxp = sx(mk.x); val cyp = sy(mk.y)
            if (onField(cxp, cyp)) claim(kindOf("flightmaster"), cxp, cyp)
        }

        // WHAT THE PLAYER HAS SEEN GOES FIRST. Cells are claimed first-come, so the drawing order
        // decides who wins a crowded spot. Seed first used to let a bundled guess of the same
        // kind take the cell of a vendor the player had actually visited (harvest session
        // request). Now the order is: harvested rows the bundle lacks (svcX/svcY), then bundled
        // pins the player has confirmed, and only then the bundled guesses (seedDraw holds both,
        // in that order, less the `mv` skips). They all look the same, but which one survives
        // the declutter should still be the one the player has stood at.
        // ---- QUESTIEDB'S SPAWN SPOTS (onQdbNodes / onQdbPins) under the service pins: dots at zone zoom, the game's pictures close in
        run {
            val mid = m.optInt("mapID", Int.MIN_VALUE)
            val rr = rect
            val pxYd = if (rr != null && rr.valid) fw / (2f * halfX * rr.width.toFloat()) else 0f
            val sp = if (pxYd >= SPAWN_PIC_PX_PER_YD) SPAWN_PIC else SPAWN_DOT
            val tr = m.optJSONObject("track")
            qdbNodes[mid]?.let { n ->
                fun layer(a: List<QdbPins.Node>, kind: UiKit.Spawn) {
                    for (q in a) { val gx = sx(q.x); val gy = sy(q.y); if (onField(gx, gy)) UiKit.spawnSpot(c, gx, gy, kind, sp, glow = true) }
                }
                if (tr?.optInt("h") == 1) layer(n.herb, UiKit.Spawn.HERB)
                if (tr?.optInt("m") == 1) layer(n.ore, UiKit.Spawn.ORE)
            }
            if (showRares) qdbPins[mid]?.let { p ->
                for (rare in p.rares) {
                    val elite = rare.rank == 2                      // cmangos ranks: 4 rare, 2 rare elite
                    for (q in rare.pts) {
                        val gx = sx(q[0]); val gy = sy(q[1])
                        if (onField(gx, gy)) UiKit.spawnSpot(c, gx, gy, if (elite) UiKit.Spawn.RARE_ELITE else UiKit.Spawn.RARE,
                            if (elite) RARE_ELITE_PX else RARE_PX)
                    }
                }
            }
        }
        var drawn = 0
        for (i in 0 until svcN) {
            val cxp = sx(svcX[i]); val cyp = sy(svcY[i])
            if (!onField(cxp, cyp)) continue
            val kind = svcIc[i]
            if (!claim(kind, cxp, cyp)) continue
            drawPin(c, kind, cxp, cyp)
            drawn++
        }
        for (i in 0 until seedDraw.size) {
            val pin = seedDraw[i]
            val cxp = sx(pin.nx); val cyp = sy(pin.ny)
            if (!onField(cxp, cyp)) continue
            if (drawn++ > 400) break            // hard cap so a city can never stall a frame
            val kind = seedKind[i]
            if (!claim(kind, cxp, cyp)) continue
            drawPin(c, kind, cxp, cyp)
        }

        // ---- THE DANGER AREAS (b-danger-layer: the "Danger areas" filter, off by default), under the line and the markers
        if (!compact && !morphOn && on(QuestLayers.Layer.DANGER)) {
            val save = c.save(); c.clipRect(left, top, left + fw, top + fh); drawDangerTint(c, ::sx, ::sy); c.restoreToCount(save)
        }
        dangerNote = null
        // ---- TRAVEL (b-travel-layer; the "Travel" filter): the docks and crossings, the tram, flight masters and known flights, under the
        // line and the markers; Home's small map: only the points near the player, no lines
        travelHits = emptyList()
        if (!morphOn) rect?.takeIf { it.valid }?.let { r ->
            travelScene()?.let { s ->
                val pwx = map?.optDouble("wx", Double.NaN) ?: Double.NaN; val pwy = map?.optDouble("wy", Double.NaN) ?: Double.NaN
                val nb = top + (if (compact) compactTop() else 0f)
                val field = RectF(left, nb, left + fw, top + fh - (if (hintsOn() && !compact) HINT_BAND else 0f))
                travelHits = TravelPaint.draw(c, s, r.continent, { wx, wy -> sx(r.nx(wy)) }, { wx, wy -> sy(r.ny(wx)) }, field, compact,
                    labels = false,
                    near = { p -> !compact || (!pwx.isNaN() && hypot(p.wx - pwx, p.wy - pwy) <= Travel.SMALL_NEAR_YD) },
                    // the game's own flight point (this map's taxi node, drawn with the markers) is not drawn twice
                    skip = { p, x, y -> p.kind == Travel.Kind.FLIGHT && mkMid.any { it.shape == SH_FLIGHT && hypot(sx(it.x) - x, sy(it.y) - y) < 26f } })
            }
        }
        // ---- THE CURSOR'S DOTTED LINE, under the live markers and the player's arrow (the agreed design), inside the field
        // ---- QUESTTRAIL'S OWN TRAIL (b-qtrail-golden; the user, test55: "it should show the actual trail like it normally does on our
        // map module instead of our arrow and dots"): its golden path as it draws it on the minimap, then on to its target; the module
        // and Home's small map; our line, dots and rim arrow give way to it
        goldenShown = false
        if (!morphOn && !ghostRun() && !px.isNaN() && !py.isNaN() && Settings.questTracking == "questtrail") {
            val fb = top + fh - (if (hintsOn() && !compact) HINT_BAND else 0f)
            val save = c.save()
            c.clipRect(left, top, left + fw, fb)                 // r1556: on under the host's zone band and card ([compactTop]'s note)
            val target = questTrailRoute(qtOrGameFocus())
            goldenShown = drawGolden(c, target, compact, ::sx, ::sy)
            // the user's rule (test58): in QuestTrail mode ONLY QuestTrail's look - no trail to read, its target line alone (no dots)
            if (!goldenShown && target != null) drawQtTarget(c, sx(px), sy(py), sx(target.x), sy(target.y))
            c.restoreToCount(save)
        }
        val route = if (!compact && !morphOn && !ghostRun() && !px.isNaN() && !py.isNaN()) cursorRoute() else null
        // Polestar's own walking route for the focused quest, when it is the router and has one (b-route-polestar)
        val poleOn = Settings.questTracking == "polestar"
        val qtOn = Settings.questTracking == "questtrail"
        if (goldenShown) {
            pathFor = 0
        } else if (qtOn) {
            // QuestTrail mode (the user, test58: "instead of just showing the trail line"): never our dots, flags or words; its target
            // line is drawn above, or nothing when it shows none (with the note)
            pathFor = 0
            if (!compact && questTrailLive() == null) {
                val np = UiKit.bodyPaint(18f, Color.rgb(230, 210, 160)).apply { setShadowLayer(3f, 0f, 0f, Color.BLACK) }
                c.drawText(Tr.t("QuestTrail's arrow is not showing"), left + 16f, top + 30f, np)
            }
        } else if (poleOn && pinHolds()) {
            // 2026-12-12: the focused custom pin is Polestar's goal (polestarGoal): its route is the pin's way, drawn with the pin
            // (THE CUSTOM PIN'S WAY below) - no quest's line, ours or Polestar's, beside it
            pathFor = 0
        } else if (poleOn && !compact && !morphOn && !ghostRun() && !px.isNaN() && !py.isNaN() && (route == null || psHolds() || selQuest() == qtOrGameFocus()) && run {
                // the user, 2026-11-11 ("the polestar option ... should also show the path on the bottom map"): Polestar's own path
                // stands alone - it was drawn only while DS Forever's own route existed too, so with none of ours it never showed
                val fb = top + fh - (if (hintsOn()) HINT_BAND else 0f)
                val save = c.save()
                c.clipRect(left, top, left + fw, fb)
                val ok = if (poleOn) drawPolestarRoute(c, sx(px), sy(py), ::sx, ::sy) else drawQuestTrailPath(c, sx(px), sy(py), ::sx, ::sy)
                c.restoreToCount(save)
                ok
            }) {
            pathFor = 0
        } else if (route != null && selQuest() == shownFocus() && arrivedInFocusArea()) {
            pathFor = 0                       // test60: inside the focused quest's area - arrived, no line, no flags
        } else if (route != null) {
            // Polestar chosen but not routing: the app's own route, and why
            if (poleOn) polestar.why?.let { w ->
                val np = UiKit.bodyPaint(18f, Color.rgb(230, 210, 160)).apply { setShadowLayer(3f, 0f, 0f, Color.BLACK) }
                c.drawText(Tr.t("$w: DS Forever's route"), left + 16f, top + 30f, np)
            }
            // QuestTrail chosen, its arrow not showing (not installed, off, or nothing planned): the app's own route, said so
            if (qtOn && questTrailLive() == null) {
                val np = UiKit.bodyPaint(18f, Color.rgb(230, 210, 160)).apply { setShadowLayer(3f, 0f, 0f, Color.BLACK) }
                c.drawText(Tr.t("QuestTrail's arrow is not showing: DS Forever's route"), left + 16f, top + 30f, np)
            }
            val fb = top + fh - (if (hintsOn()) HINT_BAND else 0f)
            val save = c.save()
            c.clipRect(left, top, left + fw, fb)
            val rr = rect
            // Vanilla: the leg bent round hostile ground (b-danger-layer); its last stretch is the line's own (words, edge arrow)
            val rq = selQuest()                           // the merged light blue row: its quest
            val leg = dangerLeg(rq, route)
            // THE CHECKPOINTS (the user on test45: "At every bend I want a checkpoint flag which the arrow leads to. After the flag,
            // have some low-opacity dots towards the next checkpoint"): the bends round danger, then the step's own point (a gate,
            // a tram, a dock, a flight master, the edge; the goal ends it), then where the way goes on beyond it. The stretch to the
            // next checkpoint is the line as ever; the next one faint, the one after fainter, the rest not drawn.
            val cps = ArrayList<DoubleArray>()
            if (leg != null) for (i in 1 until leg.size) cps.add(leg[i]) else cps.add(doubleArrayOf(route.x, route.y))
            val stepAt = cps.size - 1
            val stepOn = sx(route.x) in left..(left + fw) && sy(route.y) in top..fb
            if (stepOn) route.then?.let { cps.add(it) }
            val yd = if (rr != null && rr.valid) (leg?.let { DangerGrid.yards(it, rr.width, rr.height) }
                ?: CursorRoute.yards(px, py, route.x, route.y, rr.width, rr.height).toDouble()).toInt() else 0
            var fx = sx(px); var fy = sy(py)
            val unc = if (leg != null) uncheckedOf(rq) else (false to false)
            for ((i, cp) in cps.withIndex()) {
                val dim = CHECKPOINT_DIM.getOrElse(i) { 0f }.let { if (i == stepAt) max(it, CHECKPOINT_DIM.last()) else it }
                if (dim <= 0f) break
                val tx = sx(cp[0]); val ty = sy(cp[1])
                val plain = (i == 0 && unc.first) || (i == stepAt && unc.second)
                if (i == stepAt && !plain) drawCursorPath(c, rq, route, yd, fx, fy, tx, ty, left, top, left + fw, fb, dim)
                else drawStretch(c, fx, fy, tx, ty, if (i == stepAt) max(dim, 0.8f) else dim, unchecked = plain)
                fx = tx; fy = ty
            }
            // the flags: every bend, and the step's point when it is a way (the goal wears its own mark); the next one in front
            // test72: ALL of them (the user: "it should show them all") - the current the diamond fading as it is reached, the next
            // the gold pin, the rest the pennants
            val flagged = (0..stepAt).filter { it < stepAt || route.kind != CursorRoute.Kind.GOAL }
            for (i in flagged.reversed()) {
                val cp = cps[i]
                if (i == stepAt && !stepOn) continue
                drawFlag(c, sx(cp[0]), sy(cp[1]), rank = i, alpha = if (i == 0) nearFade(cp, px, py) else 1f)
            }
            // QuestTrail's line straight to its point: its dangerous stretch warned
            if (leg == null && qtOn && rq == qtOrGameFocus()) dangerWarn(c, listOf(doubleArrayOf(px, py), doubleArrayOf(route.x, route.y)), "QuestTrail", ::sx, ::sy)
            c.restoreToCount(save)
        } else pathFor = 0
        // ---- HOME'S SMALL MAP: the focused quest's checkpoints too (test48: "I cannot see the checkpoint flags when the map module
        // is not full screen") - the flags, the stretch to the next one, faint dots past it; no words (the arrow and the module say them)
        if (compact && !morphOn && !ghostRun() && !px.isNaN() && !py.isNaN() && focusQid > 0 && Settings.questTracking == "safepath" &&
            !arrivedInFocusArea()) {
            routeFor(focusQid)?.let { r0 ->
                val leg = dangerLeg(focusQid, r0)
                val cps = ArrayList<DoubleArray>()
                if (leg != null) for (i in 1 until leg.size) cps.add(leg[i]) else cps.add(doubleArrayOf(r0.x, r0.y))
                val stepAt = cps.size - 1
                if (leg != null || r0.kind != CursorRoute.Kind.GOAL) {
                    val nb = top + compactTop()
                    val save = c.save()
                    c.clipRect(left, top, left + fw, top + fh)       // r1556: the stretches on under the band and card; flags below nb
                    var fx = sx(px); var fy = sy(py)
                    val unc = if (leg != null) uncheckedOf(focusQid) else (false to false)
                    for ((i, cp) in cps.withIndex()) {
                        val dim = CHECKPOINT_DIM.getOrElse(i) { 0f }
                        if (dim <= 0f) break
                        drawStretch(c, fx, fy, sx(cp[0]), sy(cp[1]), dim, unchecked = (i == 0 && unc.first) || (i == stepAt && unc.second))
                        fx = sx(cp[0]); fy = sy(cp[1])
                    }
                    for (i in (0..stepAt).reversed()) {                       // test72: all of them
                        if (i == stepAt && r0.kind == CursorRoute.Kind.GOAL) continue
                        val x = sx(cps[i][0]); val y = sy(cps[i][1])
                        if (x in left..(left + fw) && y in nb..(top + fh)) drawFlag(c, x, y, rank = i, alpha = if (i == 0) nearFade(cps[i], px, py) else 1f)
                        else if (i == 0) {
                            // the NEXT flag off this small field (test54: "I still can't see the checkpoints on the normal map module
                            // when it's not open"): pinned just inside the rim on the way to it, so a flag always shows
                            rimPoint(sx(px), sy(py), x, y, left + RIM_FLAG_IN, nb + RIM_FLAG_IN, left + fw - RIM_FLAG_IN, top + fh - RIM_FLAG_IN)
                                ?.let { drawFlag(c, it[0], it[1], rank = 0, alpha = nearFade(cps[0], px, py)) }
                        }
                    }
                    c.restoreToCount(save)
                }
            }
        }
        // ---- HOME'S SMALL MAP, POLESTAR (the user, 2026-11-11: "the polestar option in quest tracking in home should also show the path
        // on the bottom map sort of like safe path does"): Polestar's own walking path, its gold dots, in the small field as SafePath's
        // checkpoints are above
        if (compact && !morphOn && !ghostRun() && !px.isNaN() && !py.isNaN() && Settings.questTracking == "polestar" && !pinHolds()) {
            val save = c.save()
            c.clipRect(left, top, left + fw, top + fh)               // r1556: on under the host's zone band and card ([compactTop]'s note)
            drawPolestarRoute(c, sx(px), sy(py), ::sx, ::sy)
            c.restoreToCount(save)
        }
        // ---- THE CUSTOM PIN'S WAY (CustomPin): while it is the focus, the route's marching dots and blue arrows (RouteArrows) straight
        // from the player to it, on Home's small map and the full one (the app's own way: no route through the game). 2026-12-12 (the
        // user: "My custom pin isnt following polestar pathing"): with Polestar tracking, Polestar's walking route to the pin (its GO is
        // the pin: [polestarGoal]) once it comes; straight meanwhile, or when Polestar is off, missing or refused
        if (!morphOn && !ghostRun() && !px.isNaN() && !py.isNaN() && pinHolds()) pinSpot()?.let { p ->
            val fb = top + fh - (if (hintsOn() && !compact) HINT_BAND else 0f)
            val save = c.save()
            c.clipRect(left, top, left + fw, fb)                 // r1556: on under the host's zone band and card ([compactTop]'s note)
            val ps = Settings.questTracking == "polestar" && drawPolestarRoute(c, sx(px), sy(py), ::sx, ::sy)
            if (!ps) {
                pathTmp.reset(); pathTmp.moveTo(sx(px), sy(py)); pathTmp.lineTo(sx(p[0]), sy(p[1]))
                drawRouteDots(c, pathTmp, 1f, android.os.SystemClock.elapsedRealtime())
            }
            pinWayPolestar = ps
            c.restoreToCount(save)
            pinWayDrawn = true
            postInvalidateOnAnimation()
        }
        // ---- THE WAY BACK TO THE BODY (r1557, CorpsePath; the user, 2026-12-02: "I want the path back to my body to show with the
        // polestar pathing except with red arrows instead of blue"): while a ghost with the corpse on this map, Polestar's look - the
        // marching gold dots, every 5th a chevron, all of it at full strength from the player to the corpse - with RED chevrons, on the
        // full map and Home's small one, the line on under the host's band and card (r1556). Its route: Polestar's walk to the corpse
        // (its GO is the corpse: polestarGoal), else the SafePath corpse leg (its own mode only; its checkpoint flags kept), else
        // straight to the corpse meanwhile. The gravestone and the red rim arrow stay as they were (drawn with the markers below).
        // Before r1557: only the SafePath leg's checkpoint stretches (gold dots, blue chevrons, fading past the first), and only in
        // SafePath tracking - no longer a choice, so the run showed no line at all (the red rim arrow alone).
        lastCorpseSrc = null
        // cd1: Polestar's own held corpse run is drawn wherever it ends (the corpse, the Spirit Healer, a dungeon's entrance; this map or not)
        val ghostLegs = if (!morphOn && !px.isNaN() && !py.isNaN()) polestarGhostLegs() else null
        if (!morphOn && !px.isNaN() && !py.isNaN() && (corpseOnMap() || ghostLegs != null)) {
            val psLegs = ghostLegs ?: polestarCorpseLegs()
            val leg = if (psLegs == null) corpseLeg() else null
            val src = CorpsePath.source(Settings.questTracking, corpseOnMap(), psLegs != null, leg != null, ghostLegs != null)
            lastCorpseSrc = src
            val fb = top + fh - (if (hintsOn() && !compact) HINT_BAND else 0f)
            val save = c.save()
            c.clipRect(left, top, left + fw, fb)                 // r1556: on under the host's zone band and card ([compactTop]'s note)
            val now = android.os.SystemClock.elapsedRealtime()
            when (src) {
                CorpsePath.Src.POLESTAR -> drawPolestarRoute(c, sx(px), sy(py), ::sx, ::sy, CorpsePath.ARROW_RED)
                CorpsePath.Src.SAFEPATH -> if (leg != null) {
                    pathTmp.reset(); pathTmp.moveTo(sx(px), sy(py))
                    for (i in 1 until leg.size) pathTmp.lineTo(sx(leg[i][0]), sy(leg[i][1]))
                    drawRouteDots(c, pathTmp, 1f, now, CorpsePath.ARROW_RED)
                    // (the flags stay below the host's band and card on the small map, as they always stood: r1556 freed the line only)
                    val nb = top + (if (compact) compactTop() else 0f)
                    for (i in (1 until leg.size - 1).reversed()) if (sy(leg[i][1]) >= nb) drawFlag(c, sx(leg[i][0]), sy(leg[i][1]), rank = i - 1,
                        alpha = if (i == 1) nearFade(leg[1], px, py) else 1f)
                }
                CorpsePath.Src.STRAIGHT -> {
                    pathTmp.reset(); pathTmp.moveTo(sx(px), sy(py)); pathTmp.lineTo(sx(corpseX), sy(corpseY))
                    drawRouteDots(c, pathTmp, 1f, now, CorpsePath.ARROW_RED)
                }
                null -> {}
            }
            c.restoreToCount(save)
            postInvalidateOnAnimation()
        }
        // cd1: why this way back (Polestar's death advice): "Spirit Healer: faster, 10 min sickness", "Dungeon entrance: ...", in the note's place
        if (dangerNote == null && ghost && Settings.questTracking == "polestar")
            dangerNote = CorpsePath.note(polestar.deathNow(android.os.SystemClock.elapsedRealtime()))
        // the shipped network's file is for another game build (ShippedNets: still used): said, in the note's place
        if (dangerNote == null && !compact && Settings.questTracking == "safepath" && shipShown && shipStale != null)
            dangerNote = "SafePath's network for this zone may be out of date (the game was updated)"
        // the zone's route data not ready yet (b-route-data-all): said, in the note's place
        if (dangerNote == null && !compact && Settings.questTracking == "safepath" && rect?.valid == true) {
            val mid = m.optInt("mapID", 0)
            if (Terrain.of(mid) == null && isZoneMap(mid)) {
                val c = Terrain.coverageNow()
                dangerNote = "Route data for ${m.optString("zone", "this zone")} is still being prepared" +
                    (c?.let { " (${it.optInt("zones")} of ${it.optInt("total")} zones)" } ?: "")
            }
        }
        dangerNote?.let { n ->
            val np = UiKit.bodyPaint(18f, Color.rgb(255, 170, 150)).apply { setShadowLayer(3f, 0f, 0f, Color.BLACK) }
            c.drawText(Tr.t(n), left + 16f, top + fh - 48f - (if (hintsOn()) HINT_BAND else 0f), np)
        }

        // ---- live markers, as icons, in the game's own vocabulary so nothing needs learning:
        //   "!"  (yellow, 40 px)   a quest AVAILABLE to pick up, at the giver. Blue for a daily,
        //                          as the game draws it.
        //   "?"  (yellow, 40 px)   a quest READY TO TURN IN, at the turn-in point on this map
        //                          when the addon found one (tx, ty), else at the quest's own x, y.
        //   gold dot + blob        the objective of a quest still in progress: a 19 px dot in a
        //                          2.5 px dark rim. It used to wear the "!", which now means
        //                          "available", so it gets a plain dot.
        //   winged boot (38 px)    a flight point, the size of a service pin.
        // Floating, like the service icons: no dark disc behind "!" or "?" any more. The glyphs
        // carry their own dark outline and read on grass, snow and stone without one. They are
        // sized a touch above the 38 px service icons (QUEST_ICON_PX) because a glyph only fills
        // the middle of its cell, and live quest data is the map while services are reference.
        // No names and no leader lines: the whole label-nudging apparatus existed to stop names
        // colliding, and with the names gone there is nothing left to nudge.
        // IN PASSES. What they guarantee: no objective blob tints any icon, and nothing covers a
        // "?". Within pass 2 a nearer (larger-y) mark still overlaps a farther one.
        //   1. the objective blobs (above, before the service layer)
        //   2. objective dots (a TRACKED quest's as its numbered bubble), "!", flight boots and vignettes, sorted by y
        //   3. the "?", last of all, sorted by y. The game's rule is that a turn-in outranks an
        //      offer, and an NPC with both shows only the "?". So a "!" whose centre is within
        //      QUEST_ICON_PX/2 of an ON-FIELD "?" is taken to be the same NPC and is not drawn.
        //      Off-field "?" are left out of that test (NaN never compares), or an NPC just past
        //      the field edge would lose its "!" without its "?" being drawn either.
        val nT = mkTurnIn.size
        for (i in 0 until nT) {
            val tx = sx(mkTurnIn[i].x); val ty = sy(mkTurnIn[i].y)
            val on = onField(tx, ty)
            turnInPx[2 * i] = if (on) tx else Float.NaN; turnInPx[2 * i + 1] = if (on) ty else Float.NaN
        }
        val sameNpc2 = (QUEST_ICON_PX / 2f) * (QUEST_ICON_PX / 2f)
        bubbleN = 0; untrackedDrawn = 0; discDrawn.clear(); discCount.clear()   // this frame's numbered bubbles, for the tap test
        for (lp in 0..1) for (s in qdbSpots) {         // QuestieDB's objective guesses (deriveQdb), under the game's marks; leads last
            if (s.turnIn || s.lead != (lp == 1)) continue
            val gx = sx(s.x); val gy = sy(s.y)
            if (!onField(gx, gy)) continue
            drawQdbSpot(c, gx, gy, s)
            if (s.lead) addBubble(gx, gy, s.qid)
        }
        // Home's small map (QuestLayers.smallMapShows): the "!" within 200 yd, no other quest's objective or turn-in
        val lr = rect
        fun yardsTo(x: Double, y: Double) = if (lr == null || !lr.valid || px.isNaN()) 0.0 else hypot((x - px) * lr.width, (y - py) * lr.height)
        val small = on(QuestLayers.Layer.SMALL)
        for (i in 0 until mkMid.size) {
            val mk = mkMid[i]
            if (cityLean && mk.guess) continue
            val kind = when (mk.shape) {
                SH_AVAIL, SH_AVAIL_DAILY, SH_AVAIL_LOW -> QuestLayers.Kind.AVAIL
                SH_OBJ_OTHER -> QuestLayers.Kind.OTHER_OBJECTIVE
                else -> QuestLayers.Kind.TRACKED
            }
            if (!QuestLayers.smallMapShows(compact, small, kind, if (kind == QuestLayers.Kind.AVAIL) yardsTo(mk.x, mk.y) else 0.0)) continue
            val cxp = sx(mk.x); val cyp = sy(mk.y)
            if (!onField(cxp, cyp)) continue
            when (mk.shape) {
                // an untracked quest's objective (the user, 2026-11-17): on the open map a full-size grey disc, no number, tappable (its
                // panel) and under the controls' cursor (A); Home's small map keeps the dim dot. The filter's OTHER layer still hides it
                // THE TRACKED CIRCLES' SIZE (the user, 2026-11-17 again: "the scaling on the untracked quest spot goes wacky when zooming
                // out, it does not stay the same as the other tracked circles"): the grey disc is the tracked circle's own art (poi_disc,
                // UiKit.questDiscMuted marker = false; it was the add-on's quest_disc.tga, 1.46x bigger at one size), and a quest's
                // QuestieDB guesses follow the tracked quests' guess rule (drawQdbSpot): a ghost dot at every spot and ONE grey disc, at
                // QDB_SCALE, on the spot nearest the player - its one tap target (three full discs had piled up as the view widened)
                SH_OBJ_OTHER -> if (compact) objDot(c, cxp, cyp, 0.5f) else if (mk.guess) {
                    UiKit.ghostDot(c, cxp, cyp)
                    if (mk.lead) {
                        UiKit.questDiscMuted(c, cxp, cyp, BUBBLE_ART * QDB_SCALE, marker = false)
                        discSeen(mk.qid)
                        addBubble(cxp, cyp, mk.qid); untrackedDrawn++
                    }
                } else {
                    UiKit.questDiscMuted(c, cxp, cyp, BUBBLE_ART, marker = false)
                    discSeen(mk.qid)
                    addBubble(cxp, cyp, mk.qid); untrackedDrawn++
                }
                SH_DUNGEON -> if (!compact) drawDungeon(c, cxp, cyp, dungeonNames[mk.qid] ?: "")
                SH_FLIGHT -> drawIcon(c, Ic.FLIGHT, cxp, cyp, SVC_ICON_PX)
                SH_VIGNETTE -> drawIcon(c, Ic.VIGNETTE, cxp, cyp, 22f)
                SH_AVAIL, SH_AVAIL_DAILY, SH_AVAIL_LOW -> {
                    var underQ = false
                    for (j in 0 until nT) {
                        val dx = turnInPx[2 * j] - cxp; val dy = turnInPx[2 * j + 1] - cyp
                        if (dx * dx + dy * dy <= sameNpc2) { underQ = true; break }
                    }
                    if (!underQ) drawIcon(c, Ic.QUEST, cxp, cyp, QUEST_ICON_PX,
                        when (mk.shape) { SH_AVAIL_DAILY -> pDaily; SH_AVAIL_LOW -> pTrivial; else -> pArt })
                }
                else -> {
                    val no = trackedNo[mk.qid] ?: 0          // both maps (the user, 2026-10-02: the small map too)
                    if (no > 0) {
                        // A TRACKED quest's objective: the GAME's numbered quest marker (UI Art's UiKit.questDisc, the
                        // same art as Home's tracker), its number from the left list; the focused quest wears the
                        // game's yellow focus disc. A white ring expands while a tap waits for the game's answer.
                        val focused = mk.qid == shownFocus()
                        UiKit.questDisc(c, cxp, cyp, BUBBLE_ART, focus = focused, number = no)
                        discSeen(mk.qid)
                        val now = android.os.SystemClock.elapsedRealtime()
                        if (!morphOn && !focused && mk.qid == askedQid && now - askedAt < ASK_MS) {
                            val ph = ((now - askedAt) % 900L) / 900f
                            pRing.color = Color.argb((230 * (1f - ph)).toInt(), 255, 255, 255)
                            c.drawCircle(cxp, cyp, BUBBLE_ART * 0.32f + 6f + 10f * ph, pRing)
                            postInvalidateOnAnimation()
                        }
                        if (bubbleN * 2 + 2 > bubbleXY.size) { bubbleXY = bubbleXY.copyOf(bubbleXY.size * 2); bubbleQ = bubbleQ.copyOf(bubbleQ.size * 2) }
                        bubbleXY[2 * bubbleN] = cxp; bubbleXY[2 * bubbleN + 1] = cyp; bubbleQ[bubbleN] = mk.qid; bubbleN++
                    } else {
                        // THE CENTRE of an objective, as a gold dot: the real point inside the
                        // invented outline (its blob went down before the service layer). The dark
                        // rim is what keeps gold visible on sand and snow; the "!" it replaces had an
                        // outline of its own.
                        objDot(c, cxp, cyp, 1f)
                    }
                }
            }
        }
        // a GUESSED turn-in (QuestieDB) keeps pass 3's rule that a turn-in outranks an offer: over the "!" and the service pins,
        // under the game's own "?" (the emulator look, 2026-10-06: drawn in pass 2 it vanished under Northshire's pins)
        for (s in qdbSpots) {
            if (!s.turnIn) continue
            val gx = sx(s.x); val gy = sy(s.y)
            if (!onField(gx, gy)) continue
            drawQdbSpot(c, gx, gy, s)
            if (s.lead) addBubble(gx, gy, s.qid)
        }
        for (i in 0 until nT) {
            val cxp = turnInPx[2 * i]; val cyp = turnInPx[2 * i + 1]
            if (cxp.isNaN()) continue                  // off the field
            val qid = mkTurnIn[i].qid
            // an untracked quest's "?" on Home's small map too (QuestLayers.smallMapShows; the user on test 1545: "Completed quests are
            // not showing on my minimap in the home area unless I click into it"); its switch (Turn-ins) still decides, in deriveMarkers
            if (qid != 0 && !trackedNo.containsKey(qid) &&
                !QuestLayers.smallMapShows(compact, small, QuestLayers.Kind.OTHER_TURN_IN, 0.0)) continue
            if (qid != 0 && trackedNo.containsKey(qid)) {      // both maps
                // A TRACKED quest ready to turn in keeps its BUBBLE, at the turn-in, with the game's "?" in place of its number
                // (the user, 2026-09-30: "On completed quests it should still show the bubbles and instead of a number it
                // should show a question mark"): tappable, ringed and framed like any other bubble
                UiKit.questDisc(c, cxp, cyp, BUBBLE_ART, state = UiKit.Quest.TURN_IN, focus = qid == shownFocus())
                if (bubbleN * 2 + 2 > bubbleXY.size) { bubbleXY = bubbleXY.copyOf(bubbleXY.size * 2); bubbleQ = bubbleQ.copyOf(bubbleQ.size * 2) }
                bubbleXY[2 * bubbleN] = cxp; bubbleXY[2 * bubbleN + 1] = cyp; bubbleQ[bubbleN] = qid; bubbleN++
            } else drawIcon(c, Ic.QUEST_DONE, cxp, cyp, QUEST_ICON_PX)
        }

        // ---- POLESTAR'S GOAL (pn4; the user, 2026-11-11: "a polestar objective that is not in my bag and not telling me where to go"):
        // a held step with no quest focused through it (an accept / talk / go-to step) had no mark on either map; now the compass's own
        // objective disc with its "!" at Polestar's waypoint ([PolestarNav.goalMark]), and on Home's small map pinned just inside the
        // rim on the way to it when it is off the field (as the next checkpoint flag), so the way always shows
        if (!morphOn) PolestarNav.goalMark(psHolds(), psStep, map?.optInt("mapID", 0) ?: 0, psFocus(), rect)?.let { g ->
            val gx = sx(g[0]); val gy = sy(g[1])
            val nb = top + (if (compact) compactTop() else 0f)
            if (gx in left..(left + fw) && gy in nb..(top + fh)) UiKit.questDisc(c, gx, gy, BUBBLE_ART, focus = true)
            else if (compact && !px.isNaN() && !py.isNaN())
                rimPoint(sx(px), sy(py), gx, gy, left + RIM_FLAG_IN, nb + RIM_FLAG_IN, left + fw - RIM_FLAG_IN, top + fh - RIM_FLAG_IN)
                    ?.let { UiKit.questDisc(c, it[0], it[1], BUBBLE_ART * 0.8f, focus = true) }
            else if (onField(gx, gy)) UiKit.questDisc(c, gx, gy, BUBBLE_ART, focus = true)
        }

        // ---- THE CORPSE's gravestone: drawn with the rim arrow below (the stone OR the arrow); here only when the player's own
        // position is unknown, which leaves the arrow nothing to point from
        if (corpseOnMap() && (px.isNaN() || py.isNaN())) {
            val gx = sx(corpseX); val gy = sy(corpseY)
            if (onField(gx, gy)) drawCorpse(c, gx, gy)
        }

        // ---- focus ring (Show on map): two expanding pulses, then gone
        val fAge = android.os.SystemClock.elapsedRealtime() - focusAt
        if (focusAt != 0L && fAge < FOCUS_RING_MS) {
            val fx = sx(focusX); val fy = sy(focusY)
            val u = (fAge % 1500L) / 1500f
            pFocus.color = Color.argb((255 * (1f - u)).toInt(), Color.red(cGold), Color.green(cGold), Color.blue(cGold))
            c.drawCircle(fx, fy, 16f + 34f * u, pFocus)
            postInvalidateOnAnimation()
        }

        // ---- THE GUARD'S FLAG (gp1, guardTarget): the game's own picture (its cell of POIIcons, UI Art's kit map_gossip_poi) on its
        // spot, on the small map and the full one, while the game holds it; nothing without the art
        guardFlag?.let { f ->
            val p = f.on(m.optInt("mapID", 0)) ?: return@let
            val gx = sx(p[0]); val gy = sy(p[1])
            if (onField(gx, gy)) drawGuardFlag(c, f, gx, gy)
        }

        // ---- THE CUSTOM PIN (CustomPin): the gold map pin, its point on the spot, on the small map and the full one (another continent:
        // not here); focused, a soft gold light under it
        pinPx = Float.NaN; pinPy = Float.NaN
        if (!morphOn) pinSpot()?.let { p ->
            val gx = sx(p[0]); val gy = sy(p[1])
            val nb = top + (if (compact) compactTop() else 0f)
            if (onField(gx, gy) && gy >= nb) {
                CustomPinArt.draw(c, gx, gy, if (compact) CPIN_SMALL_PX else CPIN_PX, glow = pinHolds())
                pinPx = gx; pinPy = gy
            }
        }

        // ---- the object beside the player: the game's cursor icon for it (see absorbSoft).
        // Kept SOFT_MIN_PX off the player's arrow so the arrow never hides it.
        soft?.let { so ->
            val fade = if (so.goneAt == 0L) 1f
                else 1f - (android.os.SystemClock.elapsedRealtime() - so.goneAt).toFloat() / SOFT_FADE_MS
            if (fade <= 0f || so.mapId != m.optInt("mapID", Int.MIN_VALUE)) {
                soft = null
            } else {
                var mx = sx(so.x); var my = sy(so.y)
                if (!px.isNaN() && !py.isNaN()) {
                    val ppx = sx(px); val ppy = sy(py)
                    val dx = mx - ppx; val dy = my - ppy
                    val d = hypot(dx, dy)
                    if (d < SOFT_MIN_PX) {
                        val f = m.optDouble("facing", 0.0)
                        val ux = if (d > 0.5f) dx / d else -sin(f).toFloat()
                        val uy = if (d > 0.5f) dy / d else -cos(f).toFloat()
                        mx = ppx + ux * SOFT_MIN_PX; my = ppy + uy * SOFT_MIN_PX
                    }
                }
                if (onField(mx, my)) {
                    pSoft.alpha = (255 * fade.coerceIn(0f, 1f)).toInt()
                    drawIcon(c, so.icon, mx, my, SOFT_ICON_PX, pSoft)
                }
                if (so.goneAt != 0L) postInvalidateOnAnimation()
            }
        }

        // ---- the focused quest's arrow on the rim: the game's own minimap quest arrow, where the
        // line from the player to the target leaves the field, pointing along it. Only while the
        // target is off the field, as on the game's minimap; on the field its own mark shows.
        // while a ghost with a corpse known it points at the CORPSE instead (the user's answer, 2026-10-01: "The corpse only")
        val toCorpse = corpseKnown()
        // the focused quest's arrow points along its ROUTE (the user on test29): at the route's next way (a tram, a learned crossing, a
        // flight master, the game's waypoint, the map's edge) whenever the line goes through one; at the quest itself when it is direct
        // the small map too (the user on test31: "it's still pointing to the wrong place on the mini map" - Home's small map is this view)
        // test23 (the user: "On the minimap, I want the arrows to be anchored to the main quest objective location, its confusing how
        // they are right now"): the arrow points at the focused quest's OWN objective (its turn-in when ready; off this map, the game's
        // next waypoint for it: focusTX / focusTY), no longer at the route's next way or its first danger bend - the route's line
        // still shows the way (this replaces test29 / test31 / b-danger-layer's arrow-along-the-route)
        // THE CORPSE RUN (CorpseRoute): while its leg exists the red arrow points at the leg's next checkpoint (leg[1]); straight at
        // the corpse otherwise, as before
        val corpseNext = if (toCorpse && !px.isNaN() && !py.isNaN()) { corpseLeg(); corpseRun.next(corpseX, corpseY) } else null
        val rimTX = if (toCorpse) corpseNext?.get(0) ?: corpseX else focusTX
        val rimTY = if (toCorpse) corpseNext?.get(1) ?: corpseY else focusTY
        val rimFly = !toCorpse && flyStep
        val bend: DoubleArray? = null
        // QuestTrail mode: no rim arrow of ours at all (the user, test58); the corpse's stays
        // test60: inside the focused quest's area the arrow goes (arrived); the corpse's stays
        // gp1: the guard's flag's arrow has its own arrival (guardTarget) and shows in QuestTrail mode too (it is no quest's)
        val toGuard = !toCorpse && (guardArrow || pinArrow)     // the custom pin's arrow too: no quest's area, any tracking mode
        if (!rimTX.isNaN() && !px.isNaN() && !py.isNaN() && !(Settings.questTracking == "questtrail" && !toCorpse && !toGuard) &&
            (toCorpse || toGuard || !arrivedInFocusArea())) {
            val tx = sx(bend?.get(0) ?: rimTX); val ty = sy(bend?.get(1) ?: rimTY)
            val inset = RIM_R + 6f
            val l0 = left + inset; val r0 = left + fw - inset
            // the top rule: on the small map the whole marker stays below the host's name bar
            val rimRule = if (compactTop() > 0f && (compact || morphOn)) (compactTop() + RIM_R) * (if (compact) 1f else 1f - mf) else 0f
            val t0 = top + max(inset, rimRule)
            val b0 = top + fh - inset - (if (hintsOn()) HINT_BAND else 0f)
            // THE TARGET'S OWN MARK OR THE ARROW, never both: the arrow only while the target is off what the map shows (the
            // field below the host's name bar and above the controls line), as the game's minimap does. UI Art, b41: zoomed
            // out, the focused quest's bubble sat in the arrow's band at the edge and the arrow was drawn right on top of it;
            // the corpse had shown half a stone with its arrow beside it the same way
            val nameBar = if (compactTop() > 0f && (compact || morphOn)) compactTop() * (if (compact) 1f else 1f - mf) else 0f
            fun inView(x: Float, y: Float) = x >= left && x <= left + fw && y >= top + nameBar &&
                y <= top + fh - (if (hintsOn()) HINT_BAND else 0f)
            val seen = inView(tx, ty)
            // the stone stands on the corpse itself (the arrow may point at the corpse leg's checkpoint instead)
            if (toCorpse) { val gx = sx(corpseX); val gy = sy(corpseY); if (inView(gx, gy)) drawCorpse(c, gx, gy) }
            if (!toCorpse && seen && rimFly) drawFlyStep(c, tx, ty)
            // THE QUEST ARROW IS ALWAYS ON THE RIM (the user on test41: "It's confusing with the arrow moving closer. It should keep
            // the arrow on the edge of my screen relative to my position"): where the ray from the player toward the target leaves the
            // field, pointing along it, the target in view or not (it is never hidden: test31) - it moves only as the bearing turns.
            // test23 (the user: "the red arrow ... is inconsistent and I want to change that to the red version of the quest arrow"):
            // the corpse's arrow is the quest arrow's own shape, tinted red. test27 (the user: "When the objective is visible on the
            // minimap the arrow should go away. (for both quests and corpse)"): either arrow only while its target is OFF the field
            val ox = clampSafe(sx(px), l0, r0); val oy = clampSafe(sy(py), t0, b0)
            val dx = tx - ox; val dy = ty - oy
            if (r0 > l0 && b0 > t0 && !seen && (abs(dx) > 0.5f || abs(dy) > 0.5f)) {
                var k = Float.MAX_VALUE                    // the ray to the edge, however near the target is
                if (dx > 0f) k = min(k, (r0 - ox) / dx) else if (dx < 0f) k = min(k, (l0 - ox) / dx)
                if (dy > 0f) k = min(k, (b0 - oy) / dy) else if (dy < 0f) k = min(k, (t0 - oy) / dy)
                rimPt[0] = ox + dx * k; rimPt[1] = oy + dy * k
                // clear of the controls over the map: the host's on the small map, our own on the full one
                keepTmp.clear()
                if (compact) keepTmp.addAll(rimKeepOut)
                else {
                    keepTmp.add(RectF(btnIn.left - 26f, btnIn.top, btnOut.right, btnOut.bottom + 26f))   // + their shoulders' glyphs
                    keepTmp.add(RectF(btnFilter.left - 56f, btnFilter.top, btnFilter.right, btnFilter.bottom))   // + its key's glyph
                    keepTmp.addAll(rimKeepOut)          // the host's own over the open module too (Home's buffs / debuffs)
                    for (r in spine) keepTmp.add(r)
                    if (!trackerRect.isEmpty) keepTmp.add(trackerRect)
                }
                slideClear(rimPt, l0, t0, r0, b0, keepTmp)
                val ax = rimPt[0]; val ay = rimPt[1]
                // pointing along the player's bearing to the target (slid clear of a control, it still points the way, not at a spot)
                val deg = Math.toDegrees(atan2(dx.toDouble(), -dy.toDouble())).toFloat()   // 0 = up
                c.save(); c.rotate(deg, ax, ay)
                // the quest arrow; red (the same recolour, pCorpseArrow) while it points at the corpse
                drawIcon(c, Ic.QUEST_ARROW, ax, ay, RIM_ARROW_PX, if (toCorpse) pCorpseArrow else pArt)
                c.restore()
                // the step's icon (the user's pick): the winged boot just inside the arrow, upright, while the way goes by air
                if (!toCorpse && rimFly) {
                    val len = hypot(dx, dy).coerceAtLeast(1f)
                    val bx = ax - dx / len * FLY_ICON_OFF; val by = ay - dy / len * FLY_ICON_OFF
                    // on a dark round backing (UI Art, mr16: on busy city art the bare boot read as a flight-master pin there)
                    pFlyBack.color = Color.argb(140, 0, 0, 0); c.drawCircle(bx, by, FLY_BACK_PX / 2f, pFlyBack)
                    drawIcon(c, Ic.FLIGHT, bx, by, FLY_ICON_PX)
                }
            }
        }

        // ---- THE GROUP (b-group-map): party / raid members in their class colours, names in the module only (the user's pick);
        // one off the field gets a small chevron on its rim, pointing their way
        rect?.takeIf { it.valid }?.let { r ->
            val nb = top + (if (compact) compactTop() else 0f)
            val l0 = left + 14f; val r0 = left + fw - 14f; val t0 = nb + 14f; val b0 = top + fh - 14f - (if (hintsOn() && !compact) HINT_BAND else 0f)
            for (gm in GroupMembers.live(group, groupAt, android.os.SystemClock.uptimeMillis())) {      // issue #30: stale members gone
                if (gm.cont != null && gm.cont != r.continent) continue
                val gx = sx(r.nx(gm.wy)); val gy = sy(r.ny(gm.wx))
                if (gx in l0..r0 && gy in t0..b0) GroupMembers.draw(c, gm, gx, gy, named = !compact)
                else if (!px.isNaN()) {
                    val ox = clampSafe(sx(px), l0, r0); val oy = clampSafe(sy(py), t0, b0)
                    val dx = gx - ox; val dy = gy - oy
                    var k = Float.MAX_VALUE
                    if (dx > 0f) k = min(k, (r0 - ox) / dx) else if (dx < 0f) k = min(k, (l0 - ox) / dx)
                    if (dy > 0f) k = min(k, (b0 - oy) / dy) else if (dy < 0f) k = min(k, (t0 - oy) / dy)
                    if (k < Float.MAX_VALUE) GroupMembers.draw(c, gm, ox + dx * k, oy + dy * k, false, inside = false, ang = atan2(dy, dx))
                }
            }
        }

        // ---- the player: the game's own minimap arrow (UI Art's mm_player, 44 px, pointing up,
        // turned by the facing, no halo of ours: user 2026-09-29 "match the normal UI arrow").
        // Until the picture is on the device, the drawn arrow and halo below.
        val playerArt = UiKit.tex("mm_player")
        if (!px.isNaN() && !py.isNaN() && playerArt != null && playerArt.width > 0) {
            val cxp = sx(px); val cyp = sy(py)
            val facing = if (sm != null) sm[2].toDouble() else m.optDouble("facing", Double.NaN)
            val sc = PLAYER_ART_PX / max(playerArt.width, playerArt.height)
            val hw = playerArt.width * sc / 2f; val hh = playerArt.height * sc / 2f
            c.save()
            if (!facing.isNaN()) c.rotate(-Math.toDegrees(facing).toFloat(), cxp, cyp)
            iconDst.set(cxp - hw, cyp - hh, cxp + hw, cyp + hh)
            c.drawBitmap(playerArt, null, iconDst, pArt)
            c.restore()
        } else if (!px.isNaN() && !py.isNaN()) {
            val cxp = sx(px); val cyp = sy(py)
            val facing = if (sm != null) sm[2].toDouble() else m.optDouble("facing", Double.NaN)
            pFill.color = cPlayer
            if (!facing.isNaN()) {
                c.save(); c.rotate(-Math.toDegrees(facing).toFloat(), cxp, cyp)
                val path = Path().apply {
                    moveTo(cxp, cyp - 19f); lineTo(cxp - 12f, cyp + 13f)
                    lineTo(cxp, cyp + 5f); lineTo(cxp + 12f, cyp + 13f); close()
                }
                c.drawPath(path, pFill); c.restore()
            } else c.drawCircle(cxp, cyp, 9f, pFill)
            pFill.color = Color.argb(60, 170, 211, 114)
            c.drawCircle(cxp, cyp, 22f, pFill)
        }

        // THE RIGHT-HAND NEARBY/SERVICES LIST IS GONE, on the user's call: once the field
        // carries the real zone art, a third of the canvas spent on names repeats what the
        // labelled markers already say, and the map is the thing worth the space.
        // Everything it listed is still on the map itself, as the game's own icons.

        staleNote?.let { note ->
            pSmall.color = Color.parseColor("#D99A4E")
            val tw = pSmall.measureText(note)
            pFill.color = Color.argb(170, 0, 0, 0)
            val nx0 = left + fw / 2f - tw / 2f - 8f       // top centre: the top left is the filter's now
            c.drawRect(nx0, top + 8f, nx0 + tw + 16f, top + 40f, pFill)
            c.drawText(Tr.t(note), nx0 + 8f, top + 31f, pSmall)
            pSmall.color = cDim
        }

        // ---- the note (a refused focus tap): a short line at the top centre of the field, for NOTE_MS
        noteText?.let { t ->
            if (android.os.SystemClock.elapsedRealtime() - noteAt > NOTE_MS) noteText = null
            else if (compact && noteSmall) {
                // the custom pin's "Pin reached" on Home's small map too (the line the player walks with)
                val np = UiKit.bodyPaint(22f, Color.parseColor("#FFD27A"))
                val tw = np.measureText(Tr.t(t))
                val nx = left + fw / 2f - tw / 2f; val ny = top + compactTop() + 12f
                pFill.color = Color.argb(210, 8, 6, 4)
                c.drawRoundRect(nx - 12f, ny, nx + tw + 12f, ny + 34f, 9f, 9f, pFill)
                c.drawText(Tr.t(t), nx, ny + 25f, np)
            }
            else if (!compact) {
                val np = UiKit.bodyPaint(26f, Color.parseColor("#FFD27A"))
                val tw = np.measureText(t)
                // centred in the part of the field the tracked-quest list leaves (it overlapped the list)
                val nx = left + trackPx + (fw - trackPx) / 2f - tw / 2f
                pFill.color = Color.argb(200, 8, 6, 4)
                c.drawRoundRect(nx - 16f, top + 44f, nx + tw + 16f, top + 84f, 10f, 10f, pFill)
                c.drawText(Tr.t(t), nx, top + 72f, np)
            }
        }

        // ---- THE OVERLAY PASS: the controls and the tracker above everything on the map
        if (compact) {
            if (compactZoomButtons) {
                val steps = Settings.ZOOM_STEPS_YD
                val yd = compactYd()
                drawButton(c, cBtnDrawIn, "+", yd > steps.first())
                drawButton(c, cBtnDrawOut, "-", yd < steps.last())
                if (buttonAlpha() > FADE_MIN) postInvalidateOnAnimation()     // the fade needs frames
            }
        } else {
            // Home's open / close: the full map's own parts fade in on the way up and out on the way down
            val fade = if (mf < 1f) c.saveLayerAlpha(left, top, left + fw, top + fh, (255 * mf).toInt()) else -1
            if (!hostZoomHidden) {
                drawButton(c, btnInDraw, "+", zoom < ZOOM_MAX, 1f)
                drawButton(c, btnOutDraw, "-", zoom > zoomFloor + 0.001f, 1f)
                // their shoulders on their lower left corners (the user, 2026-10-16: "Put the L and R button glyphs onto the + and _
                // buttons instead of in the bottom with the glyph descriptions"): RB zooms in, LB out (MapCursor)
                if (hintsOn()) {
                    UiKit.pad(c, glyph("rb"), btnInDraw.left + 4f, btnInDraw.bottom - 4f, 44f)
                    UiKit.pad(c, glyph("lb"), btnOutDraw.left + 4f, btnOutDraw.bottom - 4f, 44f)
                }
            }
            // the game's own filter button (pressed while the panel is open), as the other rooms draw it, Select / View's glyph to its left
            val fb = UiKit.tex(if (filterOpen) "map_filter_btn_down" else "map_filter_btn")
            if (fb != null) c.drawBitmap(fb, null, btnFilter, pArt) else drawButton(c, btnFilterDraw, "≡", seed.isNotEmpty(), 1f)
            UiKit.pad(c, Glyphs.select(), btnFilter.left - 28f, btnFilter.centerY(), 44f)
            // the storey spine stands on top of the plus button, its lowest storey nearest it
            val here = placeHere(m)
            if (here != null && here.levels.size > 1) {
                val n = here.levels.size
                drawSpine(c, here, btnIn.top - BTN_GAP - (n * SPINE_H + (n - 1) * SPINE_GAP), btnInDraw.left)
            } else spine.clear()
            // in yards across, the unit Settings uses, so the two can be compared at a glance
            val rz = rect
            val zlabel = if (zoom <= 1.02f && zoom >= 0.98f) "zone"
                         else if (rz != null && rz.valid)
                             String.format("%.0f yd%s", rz.width / zoom, if (autoZoom) " auto" else "")
                         else String.format("%.1fx%s", zoom, if (autoZoom) " auto" else "")
            pSmall.color = cDim
            val lift = if (hintsOn()) HINT_BAND else 0f
            c.drawText(Tr.t(zlabel), left + 10f, top + fh - 12f - lift, pSmall)
            if (!followPlayer && !controls) c.drawText(Tr.t(if (recentreFrom != null) "recentring" else "panned - walk to recentre"),
                left + 10f, top + fh - 34f - lift, pSmall)
            if (hintsOn()) drawPadHints(c, left, top, fw, fh)
            if (fade >= 0) c.restoreToCount(fade)
            // the tracked quests from the top left now that the filter has moved down; during Home's open / close the cards
            // other than the flying one fade on UI Art's timing ([morphRowsAlpha])
            val ra = morphRowsAlpha()
            val rows = if (ra < 1f) c.saveLayerAlpha(left, top, left + fw, top + fh, (255 * ra).toInt()) else -1
            // the quest cards hide while the filter is open (UI Art, after the user's rule for Home's auras list: "when opening
            // buffs or debuffs the quest should hide to give that menu that opens more space"); they come back when it closes
            if (showTracker && !filterOpen) drawTracker(c, left + BTN_GAP, top + BTN_GAP, top + fh - 64f - (if (hintsOn()) HINT_BAND else 0f),
                fly = morphOn && morphCard != null)
            else { trackerRect.setEmpty(); flyLand.setEmpty() }
            if (rows >= 0) c.restoreToCount(rows)
            // pm3: the Next / Previous step choice under the light blue row (the Map room's look)
            val psRow = if (stepChoice.open && !morphOn) trackerHits.firstOrNull { it.second is MapList.Item.Polestar }?.first else null
            if (stepChoice.open && !morphOn && psRow == null) stepChoice.close()
            // (under the selection's gold down-arrow, which stays in sight)
            if (psRow != null) stepChoice.draw(c, RectF(psRow.left, psRow.top, psRow.right, psRow.bottom + 26f), top + BTN_GAP, top + fh - 64f - (if (hintsOn()) HINT_BAND else 0f), STEP_ROW)
            else stepChoice.draw(c, RectF(), 0f, 0f, STEP_ROW)
            // the player menu beside the list, from the top (the portrait's height)
            if (pmenu.open && !morphOn) {
                val lw = if (showTracker && items.isNotEmpty()) trackerW(fw) + 16f else 0f
                drawPlayerMenu(c, left + BTN_GAP + lw, top + BTN_GAP, top + fh - 64f - (if (hintsOn()) HINT_BAND else 0f), fw - lw - 2f * BTN_GAP)
            } else { pmenuHits.clear(); pmenuBox.setEmpty() }
            // the panel steps aside while its quest's areas are lit (it would cover them); Left brings it back
            if (panelId != 0 && !pmenu.open && !morphOn) {
                val lw = if (showTracker && items.isNotEmpty()) trackerW(fw) + 16f else 0f
                drawPanel(c, left + BTN_GAP + lw, top + BTN_GAP, top + fh - 64f - (if (hintsOn()) HINT_BAND else 0f), fw - lw - 2f * BTN_GAP)
            } else { panelHits.clear(); panelBox.setEmpty() }
        }

        // the selected quest's bubble wears the round ring (UI Art: round things get round cursors), touch or controller;
        // its list row is highlighted in drawTracker
        val ringQ = selQuest()                          // the merged light blue row rings its quest's bubble
        if (!compact && !morphOn && cursor.shown && !listAway() && ringQ > 0) {
            for (i in 0 until bubbleN) if (bubbleQ[i] == ringQ)
                UiKit.focusRing(c, bubbleXY[2 * i], bubbleXY[2 * i + 1], BUBBLE_ART * 0.32f + 10f)
        }

        if (filterOpen && !compact) drawFilter(c, left, top, side)
        // last of all, above everything and outside the box: the focused quest's card in flight
        if (morphOn) drawFlight(c)
    }

    /**
     * The service filter: a pop-out over the map, open only while the player chooses. EVERYTHING IN
     * VIEW and FINGER-SIZED (user, 2026-09-28): three columns over the whole map field, each row a
     * full finger high with the game's check box, the pin's own icon, the name in full and the
     * count of that kind in THIS zone. It closes by the game's close button or a tap outside it.
     */
    private fun drawFilter(c: Canvas, left: Float, top: Float, side: Float) {
        val all = zoneRows()
        val r = rect
        val roles = PoiStore.ROLES
        val cols = 3
        val lines = when (filterTab) {
            0 -> QuestLayers.Layer.values().size
            1 -> (roles.size + cols - 1) / cols
            else -> (SPAWN_SWITCHES + cols - 1) / cols + 1            // + the advice line (MinimapTracking.ADVICE)
        }
        val fieldW = if (lastFieldW > 0f) lastFieldW else side
        val fieldH = if (lastFieldH > 0f) lastFieldH else side
        val head = 100f
        // the panel opens UNDER the top-right filter button (UI Art), right-aligned with the field
        val top0 = if (!btnFilter.isEmpty) btnFilter.bottom + 6f else top
        // above the controls line when it shows (it carries the panel's LB / RB and B)
        val rowH = min(FILTER_ROW, (fieldH - (top0 - top) - head - 20f - (if (hintsOn()) HINT_BAND else 0f)) / lines)
        filterBox.set(left, top0, left + fieldW, top0 + head + lines * rowH + 20f)
        UiKit.menu(c, filterBox, solid = true)                      // the game's menu box, solid over the quest list (the kit's rule)
        // THE TABS (as the Settings room's): LB / RB at the row's outsides, the shown one boxed in gold; a touch on a tab shows it
        filterHits.clear()
        run {
            val tp = UiKit.bodyPaint(30f, cGold)
            val ty = filterBox.top + 50f
            var tx = filterBox.left + 28f
            UiKit.pad(c, glyph("lb"), tx + 26f, ty, 48f); tx += 72f
            for ((i, t) in FILTER_TABS.withIndex()) {
                val tw = tp.measureText(t) + 48f
                val box = RectF(tx, ty - 30f, tx + tw, ty + 30f)
                if (i == filterTab) { UiKit.focus(c, box) }
                tp.color = if (i == filterTab) cGold else cDim
                c.drawText(Tr.t(t), tx + 24f, ty - (tp.ascent() + tp.descent()) / 2f, tp)
                filterHits[FILTER_TAB0 - i] = RectF(box)
                tx += tw + 14f
            }
            UiKit.pad(c, glyph("rb"), tx + 26f, ty, 48f)
            pFill.color = Theme.bronzeDim; c.drawRect(filterBox.left + 20f, filterBox.top + 90f, filterBox.right - 20f, filterBox.top + 92f, pFill)
        }
        if (filterTab == 0) { drawQuestLayers(c, head, rowH); return }
        // no close button (UI Art: the game's own map filter has none): the pressed funnel says "open", and the funnel (a touch
        // outside the panel), B and Start close it

        // counts for THIS zone only: the same containment test the pins use
        // only what can be drawn: the NPCs seen (the user's "Only NPCs actually seen") and the opened ones
        val counts = HashMap<Int, Int>()
        val fm = map?.optInt("mapID", Int.MIN_VALUE) ?: Int.MIN_VALUE
        fun count(flags: Int) { for ((bit, _, _) in roles) if (flags and bit != 0) counts[bit] = (counts[bit] ?: 0) + 1 }
        if (all != null && r != null) for (p in all) {
            if (!r.contains(p.wx, p.wy) || !SeenNpcs.has(fm, p.entry)) continue
            count(p.flags)
        }
        map?.optJSONArray("svc")?.let { a -> for (k in 0 until a.length()) a.optJSONObject(k)?.let { count(it.optInt("f")) } }

        val cw = (filterBox.width() - 24f) / cols
        val name = UiKit.bodyPaint(28f)
        val num = UiKit.numberPaint(27f, cDim).apply { textAlign = Paint.Align.RIGHT }
        // ONE label size for the whole panel (UI Art: a single label shrunk on its own reads as a mistake): the largest, from 28,
        // at which the longest label fits beside a three-figure count
        val room = cw - 16f - num.measureText("000") - 18f - 156f
        val longest = (roles.map { it.second } + listOf("Rares", "Sparkles"))
            .maxByOrNull { name.measureText(it) } ?: ""
        var labelSize = 28f
        while (name.measureText(longest) > room && labelSize > 18f) { labelSize -= 1f; name.textSize = labelSize }
        if (filterTab == 1) for ((i, role) in roles.withIndex()) {
            val (bit, label, _) = role
            val cx0 = filterBox.left + 12f + (i % cols) * cw
            val y0 = filterBox.top + head + (i / cols) * rowH
            val cy = y0 + rowH / 2f
            filterHits[bit] = RectF(cx0, y0, cx0 + cw, y0 + rowH)
            val on = mask and bit != 0
            if (i % cols > 0) { pFill.color = Theme.bronzeDim; c.drawRect(cx0 - 1f, cy - 38f, cx0, cy + 38f, pFill) }
            UiKit.check(c, cx0 + 44f, cy, 64f, on)
            drawPin(c, kindOf(NpcIcons.icon(NpcKind.key(bit, null), bit)), cx0 + 116f, cy, 56f)
            val n = (counts[bit] ?: 0).toString()
            c.drawText(Tr.t(n), cx0 + cw - 16f, cy - (num.ascent() + num.descent()) / 2f, num)
            name.textSize = labelSize
            name.color = if (on) roleColour(bit) else cDim
            c.drawText(Tr.t(label), cx0 + 156f, cy - 2f - (name.ascent() + name.descent()) / 2f, name)
        }
        // QUESTIEDB'S RARES (the user, 2026-10-06: "Shown, with a filter switch") and SPARKLES (the soft-target icons, Map.lua mp3):
        // the game's picture, the count of spots on THIS map. Herbs and ore have no switch: they follow the game's own tracking, and
        // the line under the cells says so (issue #87: the live dots, Chests and Auto-switch went with the minimap probe).
        val mid = map?.optInt("mapID", Int.MIN_VALUE) ?: Int.MIN_VALUE
        val spawnCells = listOf(
            Triple(FILTER_RARES, "Rares", qdbPins[mid]?.rares?.size ?: 0),
            Triple(FILTER_SPARKLES, "Sparkles", 0))
        if (filterTab == 2) for ((j, cell) in spawnCells.withIndex()) {
            val (key, label, count) = cell
            val i = j
            val cx0 = filterBox.left + 12f + (i % cols) * cw
            val y0 = filterBox.top + head + (i / cols) * rowH
            val cy = y0 + rowH / 2f
            filterHits[key] = RectF(cx0, y0, cx0 + cw, y0 + rowH)
            val on = when (key) {
                FILTER_RARES -> showRares
                else -> probeWanted and PROBE_SPARKLES != 0
            }
            if (i % cols > 0) { pFill.color = Theme.bronzeDim; c.drawRect(cx0 - 1f, cy - 38f, cx0, cy + 38f, pFill) }
            UiKit.check(c, cx0 + 44f, cy, 64f, on)
            // the game's picture PLAIN, as the role pins are (UI Art: no live rim / glow, no ghost: the switch carries on / off)
            when (key) {
                FILTER_SPARKLES -> drawIcon(c, Ic.SOFT_USE, cx0 + 116f, cy, 56f)
                // the rares' switch: the silver dragon the map's rares now wear (the user's pick "Silver dragon", 2026-11-17)
                else -> UiKit.eliteDragon(c, RectF(cx0 + 116f - 28f, cy - 28f, cx0 + 116f + 28f, cy + 28f), silver = true)
            }
            val n = if (key == FILTER_SPARKLES) "" else count.toString()
            c.drawText(Tr.t(n), cx0 + cw - 16f, cy - (num.ascent() + num.descent()) / 2f, num)
            name.textSize = labelSize
            name.color = if (on) cGold else cDim
            c.drawText(Tr.t(label), cx0 + 156f, cy - 2f - (name.ascent() + name.descent()) / 2f, name)
        }
        // issue #87 (the user's ruling 2026-11-19): where the live dots' switches were, one terse line: the game's own minimap tracking
        if (filterTab == 2) {
            val y0 = filterBox.top + head + ((SPAWN_SWITCHES + cols - 1) / cols) * rowH
            val tip = UiKit.bodyPaint(labelSize, cDim)
            val words = Tr.t(MinimapTracking.ADVICE)
            while (tip.measureText(words) > filterBox.width() - 56f && tip.textSize > 16f) tip.textSize -= 1f
            c.drawText(words, filterBox.left + 28f, y0 + rowH / 2f - (tip.ascent() + tip.descent()) / 2f, tip)
        }
    }

    private val FILTER_ROW = 111f            // 48 dp on this panel: the touch floor
    private val SPAWN_SWITCHES = 2           // Rares, Sparkles (after the roles; issue #87: Chests and the probe's two are gone)
    private val FILTER_RARES = -2            // their keys in filterHits, beside the role bits (all positive)
    private val FILTER_SPARKLES = -5
    private val FILTER_LAYER0 = -10          // the Quests tab's rows: FILTER_LAYER0 - their QuestLayers.Layer index
    private val FILTER_TAB0 = -100           // the tabs: FILTER_TAB0 - their index

    /** THE QUESTS TAB: one row per QuestLayers switch, the game's own icon, its words, this map's count */
    private fun drawQuestLayers(c: Canvas, head: Float, rowH: Float) {
        val name = UiKit.bodyPaint(30f)
        val sub = UiKit.bodyPaint(22f, cDim)
        val num = UiKit.numberPaint(27f, cDim).apply { textAlign = Paint.Align.RIGHT }
        val counts = layerCounts()
        for ((i, l) in QuestLayers.Layer.values().withIndex()) {
            val y0 = filterBox.top + head + i * rowH
            val cy = y0 + rowH / 2f
            val x0 = filterBox.left + 12f
            filterHits[FILTER_LAYER0 - i] = RectF(x0, y0, filterBox.right - 12f, y0 + rowH)
            val on = on(l)
            UiKit.check(c, x0 + 44f, cy, 64f, on)
            when (l) {
                QuestLayers.Layer.AVAILABLE, QuestLayers.Layer.SMALL -> drawIcon(c, Ic.QUEST, x0 + 116f, cy, 52f, pArt)
                QuestLayers.Layer.LOW -> drawIcon(c, Ic.QUEST, x0 + 116f, cy, 52f, pTrivial)
                QuestLayers.Layer.DAILY -> drawIcon(c, Ic.QUEST, x0 + 116f, cy, 52f, pDaily)
                QuestLayers.Layer.TURN_INS -> drawIcon(c, Ic.QUEST_DONE, x0 + 116f, cy, 52f)
                QuestLayers.Layer.TRACKED -> UiKit.questDisc(c, x0 + 116f, cy, 60f, number = 1)
                QuestLayers.Layer.OTHER -> objDot(c, x0 + 116f, cy, 0.5f)
                QuestLayers.Layer.DANGER -> { pFill.color = Color.argb(150, 210, 40, 30); c.drawRoundRect(x0 + 94f, cy - 20f, x0 + 138f, cy + 20f, 10f, 10f, pFill) }
                QuestLayers.Layer.TRAVEL -> TravelPaint.icon(c, Travel.Kind.BOAT, x0 + 116f, cy, true)
            }
            name.color = if (on) cGold else cDim
            val hasSub = l.sub.isNotEmpty() && rowH >= 84f
            c.drawText(Tr.t(l.label), x0 + 156f, (if (hasSub) cy - 12f else cy) - (name.ascent() + name.descent()) / 2f, name)
            if (hasSub) c.drawText(Tr.t(ellipsize(sub, l.sub, filterBox.width() - 300f)), x0 + 156f, cy + 26f, sub)
            counts[l]?.let { c.drawText(Tr.t(it.toString()), filterBox.right - 28f, cy - (num.ascent() + num.descent()) / 2f, num) }
        }
    }

    /** this map's count per Quests switch (what it would show here) */
    private fun layerCounts(): Map<QuestLayers.Layer, Int> {
        val out = HashMap<QuestLayers.Layer, Int>()
        val m = map ?: return out
        val mid = m.optInt("mapID", Int.MIN_VALUE)
        qdbAvail[mid]?.let { av ->
            val who = me
            val takeable = av.q.filter { q -> who == null || (q.id !in who.on && q.id !in who.done) }
            out[QuestLayers.Layer.AVAILABLE] = takeable.count { it.f and (QdbPins.AV_TRIVIAL or QdbPins.AV_REPEAT) == 0 }
            out[QuestLayers.Layer.LOW] = takeable.count { it.f and QdbPins.AV_TRIVIAL != 0 }
            out[QuestLayers.Layer.DAILY] = takeable.count { it.f and QdbPins.AV_REPEAT != 0 }
        }
        val ids = HashSet<Int>()
        m.optJSONArray("quests")?.let { a -> for (i in 0 until a.length()) a.optJSONObject(i)?.optInt("questID", 0)?.let { if (it != 0) ids.add(it) } }
        out[QuestLayers.Layer.TRACKED] = trackedNo.keys.count { it in ids || CursorRoute.goals(null, questById[it], mid).isNotEmpty() }
        out[QuestLayers.Layer.OTHER] = questById.keys.count { !trackedNo.containsKey(it) && (it in ids ||
            CursorRoute.goals(null, questById[it], mid).isNotEmpty()) }
        out[QuestLayers.Layer.TURN_INS] = questById.values.count { it.optBoolean("ready") || it.optBoolean("done") }
        return out
    }

    // ---- SPARKLES (Map.lua mp3; one of the minimap probe's options until issue #87): the soft-target icons over nearby herbs / ore /
    // chests, the user's switch (kept in "mapprobe"), sent to the add-on by the host ([onProbeOptions]: the pin lane's op digit 2)
    // whenever the map snapshot's `mpo` says otherwise. The probe itself (live dots, its seen NPCs and chests) is gone: since game
    // build 1.60.1.70862 the minimap's mouseover answered nothing (the user's ruling 2026-11-19: use the game's minimap tracking).
    private val PROBE_SPARKLES = MinimapTracking.SPARKLES
    private val probePrefs by lazy { context.getSharedPreferences("mapprobe", Context.MODE_PRIVATE) }
    /** the user's Sparkles switch (bit 4; an older build's probe / auto-switch bits read as nothing), kept */
    private var probeWanted: Int = -1
        get() { if (field < 0) field = MinimapTracking.wanted(runCatching { probePrefs.getInt("opts", 0) }.getOrDefault(0)); return field }
    /** the host sends the options to the add-on (WorldMapRoomView.sendProbeOptions) */
    var onProbeOptions: ((Int) -> Unit)? = null
    private var optsAskedAt = 0L
    private var optsAsked = -1

    private fun setProbeOption(bit: Int) {
        probeWanted = probeWanted xor bit
        runCatching { probePrefs.edit().putInt("opts", probeWanted).apply() }
        askProbeOptions(force = true)
    }

    private fun askProbeOptions(force: Boolean) {
        val now = android.os.SystemClock.elapsedRealtime()
        if (!force && optsAsked == probeWanted && now - optsAskedAt < 15_000L) return
        optsAsked = probeWanted; optsAskedAt = now
        onProbeOptions?.invoke(probeWanted)
    }

    /** the game's soft target on a creature (the 10 Hz position document): a QuestieDB service NPC of this map is SEEN */
    private fun seeSoft(s: JSONObject, m: JSONObject, mapId: Int) {
        val e = s.optInt("e", 0)
        if (e <= 0 || e !in zoneEntries) return
        val r = rect ?: return
        if (!r.valid) return
        val x = m.optDouble("x", Double.NaN); val y = m.optDouble("y", Double.NaN)
        if (x.isNaN() || y.isNaN()) return
        if (SeenNpcs.see(mapId, e, x, y, 's', System.currentTimeMillis(), r.width, r.height)) { recomputeSeed(); saveSeenSoon() }
    }

    /** the creature ids of this map's QuestieDB service rows (a soft target outside them is not a service: not kept) */
    private val zoneEntries = HashSet<Int>()

    // the seen store's file: read once, written a few seconds after a change (world facts: one store for every character)
    private var seenLoaded = false
    private val seenFile by lazy { java.io.File(context.filesDir, "seen_npcs.json") }
    private val seenSave = Runnable {
        if (!SeenNpcs.dirty) return@Runnable
        val text = SeenNpcs.toJson()
        SeenNpcs.saved()
        Thread { runCatching { val tmp = java.io.File(seenFile.path + ".tmp"); tmp.writeText(text); tmp.renameTo(seenFile) } }.start()
    }
    private fun loadSeen() {
        if (seenLoaded) return
        seenLoaded = true
        runCatching { if (seenFile.isFile) SeenNpcs.load(seenFile.readText()) }
    }
    private fun saveSeenSoon() { removeCallbacks(seenSave); postDelayed(seenSave, 5_000L) }
}

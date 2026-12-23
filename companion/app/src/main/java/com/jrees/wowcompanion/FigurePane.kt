package com.jrees.wowcompanion

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.json.JSONObject
import java.util.concurrent.Executors

/**
 * THE CHARACTER ROOM'S OWN PICTURE in the class emblem's place, made only while the setting is on ([CharacterView]): it tells [FigureStore]
 * which outfit to draw once the game is closed, and shows what is there. Files are read and written on its own thread, the picture only
 * once the room draws. Whatever is not certain shows the emblem. UI thread.
 */
class FigurePane(private val context: Context, private val store: FigureStore, private val redraw: () -> Unit) {
    /** the face picker's door (null = none: no button for it) */
    var onChooseLook: (() -> Unit)? = null

    private val ui = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { Thread(it, "figure-pane").apply { isDaemon = true; priority = Thread.MIN_PRIORITY } }
    private val wish = FigureWish()
    private val tick = Runnable { settle() }
    private var who: String? = null
    private var outfit: FigureOutfit? = null
    private var lastDoc: CharWho? = null
    private var lastGear: JSONObject? = null
    private var fight = false
    private var ended = false

    private var shownWho: String? = null
    private var view: FigureStore.View? = null
    private var picture: Bitmap? = null
    private var asked = false                       // the room drew: from now on the picture is kept up
    private var fadeFrom = 0L                       // 0 = whole
    private var can = false                         // what may be chosen is known
    /** the open face picker */
    var pick: FigurePick? = null; private set
    private val off = store.onChange { ui.post { load() } }
    private val offLive = LiveFigure.onState { ui.post { liveTold() } }
    /** the game build, read once in each run of the game: its folder is not touched again then. This pane outlives the game and its updates */
    private var buildRead = ""; private var buildRun = -1L
    private fun build(): String {
        val run = if (LauncherHooks.gameUp()) LauncherHooks.gameStartSec else -1L
        if (buildRead.isEmpty() || run == -1L || run != buildRun) { buildRead = runCatching { GameFiles.activeBuild(GameFiles.gameRoot(context))?.second }.getOrNull() ?: ""; buildRun = run }
        return buildRead
    }
    private var why: FigureSays.Why? = null
    init { tellWhy(FigureSays.Why(FigureSays.Code.GAME)); load() }

    fun end() { ended = true; off(); offLive(); LiveFigure.show(context, this, store, null); FigureSays.old = FigureSays.NEXT_START; FigureSays.line = null; FigureSays.setting = null; ui.removeCallbacks(tick); io.shutdown(); picture = null; view = null; pick = null }

    /** the character's and the worn gear's documents as last told ([character] = "Name-Realm") */
    fun note(character: String?, whoDoc: CharWho?, equipped: JSONObject?, inFight: Boolean) {
        // two documents, two moments: at a character change the one of the character before says nothing about this one
        val mine = character != null && whoDoc != null && (character == whoDoc.name || character.startsWith(whoDoc.name + "-"))
        if (mine && character != who) { who = character; pick = null; why = null; LiveFigure.show(context, this, store, who); load() }
        if (!mine) outfit = null
        else if (whoDoc != lastDoc || equipped !== lastGear || outfit == null) outfit = FigureOutfit.of(whoDoc, equipped)
        lastDoc = whoDoc; lastGear = equipped
        if (why?.code == FigureSays.Code.CANNOT && whyPiece == null) tellWhy(why!!)      // the gear's names may have come since
        fight = inFight
        settle()
    }

    private fun settle() {
        ui.removeCallbacks(tick)
        if (ended) return
        val w = who
        val o = wish.step(w, outfit, fight, SystemClock.uptimeMillis())
        if (o != null && w != null) { if (told != w to o) { told = w to o; io.execute { runCatching { val new = store.wish(w) != o; store.wish(w, o); if (new) FigureStep.say("outfit noted, ${o.worn.size} pieces, ${o.worn.values.count { it.second != null }} looks told"); LiveFigure.ask() } } } }
        else wish.waitMs(SystemClock.uptimeMillis(), fight)?.let { ui.postDelayed(tick, it + 20L) }
    }
    /** how the picture during play stands: the room's lines say so ([draw] reads them on this thread) */
    private fun liveTold() {
        if (ended) return
        val l = FigureSays.live(LiveFigure.oldState) ?: FigureSays.NEXT_START
        if (l != FigureSays.old) { FigureSays.old = l; redraw() }
        why?.let(::tellWhy)
    }
    private var told: Pair<String, FigureOutfit>? = null

    private fun load() {
        if (ended) return
        val w = who ?: return loadLast()
        val had = view?.key.takeIf { shownWho == w && picture != null }
        val pictures = asked
        io.execute {
            val build = build()
            val say = runCatching { store.why(w, build, Settings.characterArtSince) }.getOrNull()
            if (!pictures) { ui.post { if (!ended && w == who && say != null) tellWhy(say) }; return@execute }
            val v = runCatching { store.view(w, build) }.getOrNull()
            val b = if (v?.file == null || v.key == had) null else runCatching {
                BitmapFactory.decodeFile(v.file.path).also { if (it == null && v.key != null) store.broken(v.key) } }.getOrNull()
            val known = runCatching { store.wish(w)?.let { store.options(it.race, it.sex, it.cls).any { o -> o.choices.size > 1 } } }.getOrNull() == true
            ui.post {
                if (ended || w != who) return@post
                can = known; if (say != null) tellWhy(say)
                if (v?.key == null || v.key != had) { picture = b; fadeFrom = if (b != null) SystemClock.uptimeMillis() else 0L }
                shownWho = w; view = v; liveTold(); redraw()
            }
        }
    }

    /** the game has told nobody yet (the start screen): the setting still says how the last outfit stands */
    private fun loadLast() = io.execute {
        val say = runCatching { store.whyLast(build(), Settings.characterArtSince) }.getOrNull() ?: return@execute
        ui.post { if (!ended && who == null) FigureSays.setting = FigureSays.settingWords(say, FigureSays.words(say.copy(piece = null))) }
    }

    private var whyPiece: String? = null
    private fun tellWhy(w: FigureSays.Why) {
        why = w
        whyPiece = w.piece?.let { FigureSays.piece(it, ::nameOf) }
        val live = if (w.code == FigureSays.Code.FINE || w.code == FigureSays.Code.GAME) null else FigureSays.live(if (w.code == FigureSays.Code.NOTED) LiveFigure.oldState else LiveFigure.state)
        val l = live ?: FigureSays.words(w.copy(piece = whyPiece))
        // (its usual words promise a picture during play: not when this one comes at the next start)
        FigureSays.setting = live ?: FigureSays.settingWords(w, l) ?: BottomTiles.FIGURE_SAYS.takeIf { LiveFigure.state.let { it == LiveRun.State.KIT || it == LiveRun.State.WARNED } }
        if (l == FigureSays.line) return
        FigureSays.line = l; redraw()
        if (live == null) io.execute { runCatching { DiagLog.event("figure", "the room says: ${w.code.name.lowercase()}") } }      // the code: a piece's name stays out of the log
    }
    /** a worn piece's name as the game told it, by its slot or its item */
    private fun nameOf(slot: Int?, item: Int?): String? {
        val a = lastGear?.optJSONArray("slots") ?: return null
        for (i in 0 until a.length()) a.optJSONObject(i)?.let { if (it.optInt("slot") == slot || item != null && it.optInt("id") == item) return it.optString("item").takeIf { n -> n.isNotEmpty() } }
        return null
    }

    /** the face picker comes over the room, once its choices and small pictures are read; [open] is told on the UI thread. [may] is
     *  asked then: something else may have come up over the room meanwhile */
    fun openPick(may: () -> Boolean = { true }, open: () -> Unit) {
        val w = who ?: return
        if (ended || pick != null) return
        val ask = ++asks
        io.execute {
            val (options, face) = runCatching { store.wish(w)?.let { store.options(it.race, it.sex, it.cls) to store.choices(w) } }.getOrNull() ?: return@execute
            val heads = runCatching { store.heads(w) }.getOrNull()
            val sheet = heads?.let { runCatching { BitmapFactory.decodeFile(it.first.path) }.getOrNull() }
            ui.post {
                if (ended || w != who || ask != asks || pick != null || options.none { it.choices.size > 1 } || !may()) return@post
                pick = FigurePick(options, face, sheet, if (sheet == null) emptyList() else heads!!.second) { l -> io.execute { runCatching { store.choose(w, l) }; LiveFigure.settle(); LiveFigure.ask() } }
                open(); redraw()
            }
        }
    }
    private var asks = 0
    /** also one still being read: it must not come up in a room that was left */
    fun closePick() { asks++; if (pick != null) { pick = null; redraw() } }
    /** the picker over the room's page ([w] x [h], the view [above] px higher) */
    fun drawPick(c: Canvas, w: Float, h: Float, above: Float, cursor: Boolean) { pick?.draw(c, w, h, above, picture, view?.old != false, cursor) }

    /** the look button's place in the emblem's box, null = nothing known to choose from. Asked also while a piece's card covers it: the
     *  controller's way onto it leads from the slots beside it */
    fun lookBox(r: RectF): RectF? {
        wake()
        return if (door() == null) null else RectF(r.right - EDGE - LOOK, r.top + EDGE, r.right - EDGE, r.top + EDGE + LOOK)
    }
    private fun door() = onChooseLook.takeIf { can && who != null && shownWho == who }
    private fun wake() { if (!asked) { asked = true; load() } }

    /** in the emblem's box; false = nothing to show, the emblem stays. [hit] registers the tap on the look button, [glyph] = the
     *  controller's button that opens the face picker while it is here */
    fun draw(c: Canvas, r: RectF, emblem: () -> Unit, glyph: String? = null, hit: (RectF, () -> Unit) -> Unit): Boolean {
        wake()
        val v = view.takeIf { shownWho == who }
        val b = picture
        if (v == null || b == null) {
            // the emblem and, small under it, why there is nothing else
            val say = FigureSays.line.takeIf { v != null || who == null }
            // a chosen face that cannot be drawn must not lock its own door
            if (say == null && door() == null) return false
            emblem()
            if (say != null) { val y = r.bottom - LINE - 8f; c.drawRect(r.left + 1f, y - 2f, r.right - 1f, r.bottom - 6f, pUnder); line(c, r, y, say) }
            look(c, r, v?.unchosen == true, glyph, hit)
            return true
        }
        val t = if (fadeFrom == 0L) 1f else ((SystemClock.uptimeMillis() - fadeFrom) / FADE_MS).coerceIn(0f, 1f)
        if (t < 1f) { emblem(); c.saveLayerAlpha(r, (t * 255).toInt()); redraw() } else fadeFrom = 0L
        ground(c, r)
        // the whole picture, above the line when it has one, its own proportions kept
        val box = RectF(r.left + 6f, r.top + 6f, r.right - 6f, r.bottom - 8f - if (v.old) LINE else 0f)
        val k = minOf(box.width() / b.width, box.height() / b.height)
        val w = b.width * k; val h = b.height * k
        c.drawBitmap(b, null, RectF(box.centerX() - w / 2f, box.bottom - h, box.centerX() + w / 2f, box.bottom), pBmp)
        if (v.old) line(c, r, box.bottom, UPDATES)
        if (t < 1f) c.restore()
        look(c, r, v.unchosen, glyph, hit)              // over the fade: it stands still while the picture comes
        return true
    }

    /** YOUR LOOK: the icon button in the frame's top right corner, gold until a face was chosen; a finger gets more room than is drawn */
    private fun look(c: Canvas, r: RectF, unchosen: Boolean, glyph: String?, hit: (RectF, () -> Unit) -> Unit) {
        val open = door() ?: return
        val b = lookBox(r) ?: return
        // (the kit's plate is drawn smaller than its box)
        UiKit.iconButton(c, b) { FigureMarks.look(c, RectF(b).apply { inset(LOOK * 0.12f, LOOK * 0.12f) }, if (unchosen) Theme.gold else Theme.text) }
        if (glyph != null) lookGlyph(c, b, glyph)
        hit(RectF(b.left - TOUCH, b.top - TOUCH, b.right + TOUCH, b.bottom + TOUCH), open)
    }
    /** on the look button [b]'s inner corner; the room draws it once more over its cursor, whose edge would cross it */
    fun lookGlyph(c: Canvas, b: RectF, glyph: String) = UiKit.pad(c, glyph, b.left + LOOK * 0.08f, b.bottom - LOOK * 0.08f, LOOK * 0.46f)
    /** one line, smaller before it is cut */
    private fun line(c: Canvas, r: RectF, y: Float, l: String) {
        val s = Tr.t(l)
        val p = UiKit.bodyPaint(24f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
        val room = r.width() - 20f
        if (p.measureText(s) > room) p.textSize = p.textSize * room / p.measureText(s)
        c.drawText(s, r.centerX(), y + LINE / 2f - (p.ascent() + p.descent()) / 2f, p)
    }

    private val pGround = Paint()
    private var groundTop = 0f; private var groundEnd = 0f
    /** a dim light behind the figure, the emblem's own frame around it */
    private fun ground(c: Canvas, r: RectF) {
        if (groundTop != r.top || groundEnd != r.bottom) { groundTop = r.top; groundEnd = r.bottom; pGround.shader = LinearGradient(0f, r.top, 0f, r.bottom, intArrayOf(0xFF14110D.toInt(), 0xFF2A231A.toInt(), 0xFF100D0A.toInt()), floatArrayOf(0f, 0.72f, 1f), Shader.TileMode.CLAMP) }
        c.drawRect(r, pGround)
        c.drawRect(r, pFrame)
    }

    companion object {
        /** under a picture that shows an older look, here and in the face picker: the new one is coming, or why not yet */
        val UPDATES: String get() = FigureSays.old
        const val CHOOSE = "Choose your look"               // the face picker's title
        private const val LOOK = 76f                        // the look button, [EDGE] in from the corner, [TOUCH] more for a finger all round
        private const val EDGE = 12f
        private const val TOUCH = 14f
        private const val FADE_MS = 250f
        private const val LINE = 40f
        private val pUnder = Paint().apply { color = 0xB0100D0A.toInt() }
        private val pBmp = Paint(Paint.FILTER_BITMAP_FLAG)
        private val pFrame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 1.5f; color = android.graphics.Color.rgb(60, 48, 26) }
    }
}

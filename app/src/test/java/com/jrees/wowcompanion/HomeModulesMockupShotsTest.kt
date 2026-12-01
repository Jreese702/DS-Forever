package com.jrees.wowcompanion

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.widget.FrameLayout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.annotation.LooperMode
import org.robolectric.shadows.ShadowLooper
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * HOME MODULES - DESIGN MOCKUPS ONLY (docs/HOME_MODULES_DESIGN.md; the user on test build 1550, 2026-12-01: "maybe we should change the
 * buffs to be movable kind of like the quests bar, and make it so that I can move it to be embedded in the party bar, or the chat bar, or
 * even have it as its own standalone module ... to the right and left of the combat bar we add a + button and a garbage can to drage
 * modules up into ... then we can add more custom modules for things like DPS meters").
 *
 * NOTHING HERE IS A FEATURE: the real Home ([HomeView], edit mode as it is on int/1550) is drawn, and the proposed pieces (the "+" and
 * the trash beside the Combat bars, the module picker, the Buffs module in its three homes, the damage meter, single mode's docks) are
 * painted OVER it with the kit's own pieces (UiKit.module / menu / seeThroughPlate / closeX, the gold box, the game's fonts and icons as
 * Home draws them). Runs only with MODULES_SHOTS set (an output folder) - and HOME_LAYOUT_ART for the art, as the other shots tests.
 * Writes 01..08 *.png and modules_sheet.png.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeModulesMockupShotsTest {
    private val out: File? = System.getenv("MODULES_SHOTS")?.let { File(it).apply { mkdirs() } }
    private val app get() = RuntimeEnvironment.getApplication()
    private val W = 1240
    private val H = 1080 - Strip.HEIGHT
    private val homes = ArrayList<HomeView>()

    @After fun down() {
        for (h in homes) runCatching { h.editCancel() }
        setField(PartyModel.live, "party", null); HomeLayoutStore.character(null); HomeLayoutStore.set(HomeLayout())
    }

    // ---------------------------------------------------------------- the real page (as EditTabsShotsTest / PartyPetBuffsShotsTest lay it)

    private fun lay(v: View, w: Int = W, h: Int = H) {
        v.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        v.layout(0, 0, w, h)
    }
    private fun settle(n: Int = 30) { for (i in 0 until n) { ShadowSystemClock.advanceBy(Duration.ofMillis(16)); ShadowLooper.idleMainLooper() } }
    private fun setField(o: Any, name: String, v: Any?) { o.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(o, v) }
    private fun field(o: Any, name: String): Any? = o.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(o)

    private val castDoc = JSONObject("""{"type":"castbar","v":"cb6","n":8,"pick":8,"pp":[39,19],"e":[
        {"s":1,"id":13165,"i":136076,"c":0},{"s":2,"id":883,"i":132161,"c":1},{"s":3,"id":1978,"i":132204,"c":2},
        {"s":4,"id":3044,"i":132218,"c":3},{"s":5,"id":136,"i":132179,"c":4},{"s":6,"id":5384,"i":132293,"c":5},
        {"s":7,"id":781,"i":132294,"c":6},{"s":8,"id":19434,"i":135130,"c":7}]}""")
    private val PAD = JSONObject().put("v", "pad22").put("x", 0).put("y", 12).put("cw", 6).put("ch", 2).put("cols", 40).put("pw", 1920).put("ph", 1080)
        .put("rows", JSONObject().put("qpick", 3).put("qact", 4).put("pfocus", 9))
        .put("sizes", JSONObject().put("qpick", 40).put("qact", 40).put("pfocus", 31))
    private fun quests(): JSONObject {
        val focused = JSONObject().put("id", 60).put("title", "Kobold Candles").put("zone", "Elwynn Forest").put("lv", 7).put("slot", 1)
            .put("watch", 1).put("focus", true)
            .put("obj", JSONArray().put(JSONObject().put("t", "Wax Candles: 3/8").put("have", 3).put("need", 8)))
        return JSONObject().put("plv", 7).put("focus", 60).put("rwMode", "id").put("list", JSONArray().put(focused)).put("pad", PAD).put("cb", false)
    }
    private val chatLines = listOf("general" to "[General] Thornbrook: LF2M Deadmines", "guild" to "[Guild] Mirelle: grats on 12!",
        "say" to "Oswin says: anyone near Goldshire?", "loot" to "You receive loot: Broken Boar Tusk.",
        "whisper" to "Seraphine whispers: inv pls", "party" to "[Party] Brannoc: pulling next pack", "guild" to "[Guild] Aldric: gz on 20!",
        "say" to "Korvash says: on my way", "system" to "Quest accepted: Kobold Candles", "general" to "[Trade] Odwin: WTS Copper Bars")
    private val roster = listOf(
        """{"u":"player","i":0,"n":"Varrok","c":"HUNTER","role":"DAMAGER","pt":"MANA","lv":31,"dead":false,"off":false,"col":"ffaad372"}""",
        """{"u":"pet","i":5,"n":"Grimfang","role":"NONE","pt":"FOCUS","lv":31,"dead":false,"off":false,"ic":132266}""",
        """{"u":"party1","i":1,"n":"Brannoc","c":"WARRIOR","role":"TANK","pt":"RAGE","lv":31,"dead":false,"off":false,"col":"ffc69b6d"}""",
        """{"u":"party2","i":2,"n":"Seraphine","c":"PRIEST","role":"HEALER","pt":"MANA","lv":30,"dead":false,"off":false,"col":"ffffffff"}""")
    private fun partyDoc(group: Boolean): JSONObject {
        val m = JSONArray(); for (r in (if (group) roster else roster.take(2))) m.put(JSONObject(r))
        return JSONObject().put("type", "party").put("v", "m77").put("rs", 1)
            .put("p", JSONObject().put("on", false).put("box", 1).put("fight", false).put("grp", group).put("sel", "bound").put("m", m))
    }

    /** a hunter's buffs and debuffs: name, icon, seconds left (null = no end), debuff type */
    private data class B(val n: String, val i: Int, val left: Double?, val t: String? = null, val s: Int = 0)
    private val BUFFS = listOf(B("Aspect of the Hawk", 136076, null), B("Trueshot Aura", 132329, null), B("Power Word: Fortitude", 135987, 1700.0),
        B("Mark of the Wild", 136078, 1400.0), B("Well Fed", 136000, 800.0, s = 0), B("Rapid Fire", 132208, 12.0), B("Elixir of Agility", 134873, 3000.0),
        B("Divine Spirit", 135898, 1600.0), B("Blessing of Might", 135908, 420.0))
    private val DEBUFFS = listOf(B("Weakened Soul", 135871, 12.0, "Magic"), B("Rend", 132155, 9.0, null), B("Curse of Weakness", 136138, 95.0, "Curse"))

    private fun auraDoc(): JSONObject {
        val b = JSONArray()
        for ((k, a) in BUFFS.withIndex()) {
            val o = JSONObject().put("id", k + 1).put("n", a.n).put("i", a.i)
            a.left?.let { o.put("exp", 100.0 + it) }
            b.put(o)
        }
        val d = JSONArray()
        for ((k, a) in DEBUFFS.withIndex()) {
            val o = JSONObject().put("id", 90 + k).put("n", a.n).put("i", a.i).put("exp", 100.0 + (a.left ?: 0.0))
            a.t?.let { o.put("t", it) }
            d.put(o)
        }
        return JSONObject().put("type", "auras").put("now", 100.0).put("e", JSONArray()).put("b", b).put("d", d)
    }

    private class Page(val home: HomeView, val strip: Strip)

    private fun art() { System.getenv("HOME_LAYOUT_ART")?.let { root ->
        ArtHarvest::class.java.getDeclaredField("rootDir").apply { isAccessible = true }.set(null, File(root)) } }

    private fun page(layout: HomeLayout, group: Boolean = true, petBuffs: Boolean = false): Page {
        art()
        app.getSharedPreferences("home", 0).edit().clear().commit()
        HomeSettings.init(app); Settings.init(app); Tr.init(app)
        HomeLayoutStore.character(null)
        HomeLayoutStore.set(layout)
        HomeSettings.petBuffs = petBuffs
        CastStripModel.Live.pos = 0f; CastStripModel.Live.side = null
        setField(PartyModel.live, "party", null)
        PartyModel.live.onParty(PartyModel.parseParty(partyDoc(group))!!, true, System.currentTimeMillis())
        val holder = FrameLayout(app)
        val map = MapView(app); val cast = CastView(app) { }; val chat = ChatView(app) { }
        holder.addView(map); holder.addView(cast); holder.addView(chat)
        val home = HomeView(app, map, cast, chat) { }
        homes += home
        home.forceLive = true
        home.borrow()
        home.onPadMap(PadMapModel.parse(JSONObject("""{"type":"padmap","v":"m188","m":{"page":1,"sets":[],"dpad":{"on":true,"want":true,"ct":1,"cc":0,"gsw":1}}}"""))!!)
        lay(home)
        cast.roomBarOn = true
        cast.roomBar = HoldTalk.DEFAULT_DIRS
        cast.update(JSONObject().put("hud", JSONObject().put("ok", true).put("page", 1)
            .put("pages", JSONArray().put(true).put(true).put(true)).put("L", JSONObject().put("n", JSONArray()))))
        val bar = CastStripModel.parse(castDoc)!!
        CastStripModel.Live.set(bar); home.onCastBar(bar)
        val ab = JSONObject().put("hud", JSONObject().put("ok", true)).put("hudS", JSONObject().put("c", false).put("g", 5000.0))
        home.onFull(JSONObject().put("type", "full").put("map", JSONObject().put("zone", "Elwynn Forest").put("pvp", "contested"))
            .put("actionbar", ab), true)
        cast.update(ab)
        val q = quests()
        QuestItem.Cd.onQuests(q, true); map.onQuests(q); home.onQuests(q, true)
        val lines = JSONArray()
        for ((i, l) in chatLines.withIndex()) lines.put(JSONObject().put("i", i + 1).put("ch", l.first).put("text", l.second))
        home.onChat(JSONObject().put("v", "chat40").put("s", 1).put("n", chatLines.size).put("lines", lines))
        home.onAuras(auraDoc(), true)
        home.partyChanged()
        home.tick()
        ShadowLooper.idleMainLooper()
        lay(home)
        HomeView::class.java.getDeclaredMethod("changed").apply { isAccessible = true }.invoke(home)
        settle()
        lay(home)
        val strip = Strip(app) { }
        strip.active = Room.HOME
        home.onEditChrome = { v ->
            strip.editRibbon = v?.let { ev -> { c: Canvas, w: Float, top: Float, g0: Float, g1: Float -> ev.drawRibbon(c, w, top, g0, g1) } }
            strip.editTick = v != null
            strip.editBar = v?.let { ev -> { c: Canvas, layer: Int -> ev.drawBar(c, layer) } }
            strip.editPose = v?.let { ev -> { r: Room, o: FloatArray -> ev.roomPose(r, o) } }
            strip.editApps = v?.apps()
        }
        home.roomBar = strip
        strip.showOrder(RoomBar.shown(HomeSettings.layout), 0L)
        return Page(home, strip)
    }

    /** the screen as the Thor shows it (Home over the room bar's strip) */
    private fun screen(p: Page): Bitmap {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        for (pass in 0..1) {
            setField(p.home, "clockText", "10:07 AM"); setField(p.home, "batteryPct", 85)
            lay(p.home)
            val c = Canvas(b); c.drawColor(Theme.ink)
            p.home.draw(c)
            p.strip.measure(View.MeasureSpec.makeMeasureSpec(W, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(Strip.HEIGHT, View.MeasureSpec.EXACTLY))
            p.strip.layout(0, 0, W, Strip.HEIGHT)
            c.save(); c.translate(0f, H.toFloat()); p.strip.draw(c); c.restore()
            if (pass == 0) settle(10)
        }
        return b
    }

    @Suppress("UNCHECKED_CAST")
    private fun boxes(home: HomeView): Map<String, RectF> = (field(home, "now") as Map<Any, RectF>).entries.associate { it.key.toString() to RectF(it.value) }

    private fun save(b: Bitmap, name: String): File {
        val f = File(out!!, "$name.png")
        f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return f
    }

    // ---------------------------------------------------------------- the kit's pieces, as HomeEditView draws them (private there)

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pLine = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pGlow = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; maskFilter = android.graphics.BlurMaskFilter(14f, android.graphics.BlurMaskFilter.Blur.NORMAL) }
    private val pBmp = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val dash = DashPathEffect(floatArrayOf(14f, 10f), 0f)
    private val R = UiKit.MODULE_R

    private fun goldBox(c: Canvas, r: RectF) {
        val o = RectF(r).apply { inset(-4f, -4f) }
        pGlow.color = Theme.focusA(170); pGlow.strokeWidth = 16f
        c.drawRoundRect(o, R + 4f, R + 4f, pGlow)
        pLine.pathEffect = null; pLine.strokeWidth = 7f; pLine.color = Theme.focusA(255)
        c.drawRoundRect(o, R + 4f, R + 4f, pLine)
    }
    private fun well(c: Canvas, r: RectF, bad: Boolean) {
        pFill.style = Paint.Style.FILL; pFill.color = if (bad) Color.argb(70, 220, 40, 30) else Theme.focusA(60)
        c.drawRoundRect(r, R, R, pFill)
        pLine.pathEffect = dash; pLine.strokeWidth = 4f; pLine.color = if (bad) Color.rgb(220, 40, 30) else Theme.focusA(230)
        c.drawRoundRect(RectF(r).apply { inset(3f, 3f) }, R, R, pLine)
        pLine.pathEffect = null
    }
    /** the edit tag (a widget's terse name), top-right inside [r] */
    private fun tag(c: Canvas, r: RectF, t: String, gold: Boolean = true, left: Boolean = false) {
        val p = UiKit.bodyPaint(26f, Theme.text)
        val w = p.measureText(t) + 26f
        val x = if (left) r.left + 12f else r.right - 12f - w
        val b = RectF(x, r.top + 10f, x + w, r.top + 10f + 40f)
        pFill.style = Paint.Style.FILL; pFill.color = Theme.ink; pFill.alpha = 225
        c.drawRoundRect(b, 8f, 8f, pFill)
        pLine.strokeWidth = 2f; pLine.color = if (gold) Theme.gold else Theme.bronze
        c.drawRoundRect(b, 8f, 8f, pLine)
        c.drawText(t, b.left + 13f, b.centerY() - (p.ascent() + p.descent()) / 2f, p)
    }
    private fun pill(c: Canvas, r: RectF, word: String, red: Boolean = true) {
        pFill.style = Paint.Style.FILL; pFill.color = if (red) Color.rgb(120, 18, 12) else Theme.ink; pFill.alpha = 240
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, pFill)
        pLine.strokeWidth = 2.5f; pLine.color = Theme.gold
        c.drawRoundRect(r, r.height() / 2f, r.height() / 2f, pLine)
        val p = UiKit.bodyPaint(26f, Color.WHITE).apply { textAlign = Paint.Align.CENTER }
        c.drawText(word, r.centerX(), r.centerY() - (p.ascent() + p.descent()) / 2f, p)
    }
    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int = Theme.text, title: Boolean = false,
                     align: Paint.Align = Paint.Align.LEFT) {
        val p = (if (title) UiKit.titlePaint(size, col) else UiKit.bodyPaint(size, col)).apply { textAlign = align }
        c.drawText(s, x, y, p)
    }
    private fun num(c: Canvas, s: String, x: Float, y: Float, size: Float, col: Int = Theme.text, align: Paint.Align = Paint.Align.LEFT) {
        c.drawText(s, x, y, UiKit.numberPaint(size, col).apply { textAlign = align })
    }

    /** the edit-only "+" and trash beside the Combat bars: round kit buttons in the band's empty corners */
    private fun plusButton(c: Canvas, cx: Float, cy: Float, lit: Boolean = false) {
        val r = RectF(cx - 62f, cy - 62f, cx + 62f, cy + 62f)
        pFill.style = Paint.Style.FILL; pFill.color = Theme.ink; pFill.alpha = 235
        c.drawRoundRect(r, 30f, 30f, pFill)
        UiKit.module(c, r)
        pLine.strokeWidth = 12f; pLine.color = Theme.gold; pLine.strokeCap = Paint.Cap.ROUND
        c.drawLine(cx - 30f, cy - 8f, cx + 30f, cy - 8f, pLine); c.drawLine(cx, cy - 38f, cx, cy + 22f, pLine)
        pLine.strokeCap = Paint.Cap.BUTT
        text(c, "Add", cx, cy + 50f, 24f, Theme.text, align = Paint.Align.CENTER)
        if (lit) goldBox(c, r)
    }
    private fun trashButton(c: Canvas, cx: Float, cy: Float, open: Boolean = false, hot: Boolean = false) {
        val r = RectF(cx - 62f, cy - 62f, cx + 62f, cy + 62f)
        pFill.style = Paint.Style.FILL; pFill.color = if (hot) Color.argb(235, 90, 14, 10) else Theme.ink; pFill.alpha = 235
        c.drawRoundRect(r, 30f, 30f, pFill)
        UiKit.module(c, r)
        // the bin: a body narrowing to its foot, three ribs, the lid (tilted open while a widget hovers)
        val body = Path().apply { moveTo(cx - 28f, cy - 16f); lineTo(cx + 28f, cy - 16f); lineTo(cx + 22f, cy + 30f); lineTo(cx - 22f, cy + 30f); close() }
        pFill.color = if (hot) Color.rgb(220, 60, 40) else Theme.bronze; pFill.alpha = 255
        c.drawPath(body, pFill)
        pLine.strokeWidth = 4f; pLine.color = Theme.ink
        for (dx in listOf(-11f, 0f, 11f)) c.drawLine(cx + dx, cy - 8f, cx + dx * 0.85f, cy + 23f, pLine)
        c.save()
        if (open) c.rotate(-28f, cx - 30f, cy - 22f)
        pFill.color = if (hot) Color.rgb(240, 90, 60) else Theme.gold
        c.drawRoundRect(RectF(cx - 34f, cy - 28f, cx + 34f, cy - 20f), 3f, 3f, pFill)
        c.drawRoundRect(RectF(cx - 9f, cy - 36f, cx + 9f, cy - 28f), 3f, 3f, pFill)
        c.restore()
        text(c, if (hot) "Remove" else "Trash", cx, cy + 50f, 24f, if (hot) Color.WHITE else Theme.text, align = Paint.Align.CENTER)
        if (hot) { pGlow.color = Color.argb(200, 230, 50, 30); pGlow.strokeWidth = 16f; c.drawRoundRect(RectF(r).apply { inset(-4f, -4f) }, 34f, 34f, pGlow) }
    }

    /** the buffs (and the debuffs right of a divider) in [z]: the real strip's sizing (PartyLayout.buffStrip) and look */
    private fun buffLine(c: Canvas, z: RectF, list: List<B>, debuff: Boolean, plate: Boolean = true) {
        val st = PartyLayout.buffStrip(PartyLayout.Box(z.left, z.top, z.right, z.bottom), list.size)
        if (st.cells.isEmpty()) return
        if (plate) {
            val l0 = st.cells.minOf { it.l }; val r0 = st.cells.maxOf { it.r }; val t0 = st.cells.minOf { it.t }; val b0 = st.cells.maxOf { it.b } + st.time
            UiKit.seeThroughPlate(c, RectF(l0 - 4f, t0 - 3f, r0 + 4f, b0 + 2f), UiKit.CARD_OVER_MAP_ALPHA)
        }
        for ((k, b) in st.cells.withIndex()) {
            val rr = RectF(b.l, b.t, b.r, b.b)
            if (st.more > 0 && k == st.cells.size - 1) {
                num(c, "+${st.more}", rr.centerX(), rr.centerY() + st.icon * 0.18f, st.icon * 0.5f, Theme.text, Paint.Align.CENTER); continue
            }
            val a = list[k]
            Icons.get(a.i)?.let { c.drawBitmap(it, null, rr, pBmp) } ?: run { pFill.style = Paint.Style.FILL; pFill.color = Color.rgb(60, 90, 120); c.drawRect(rr, pFill) }
            if (debuff) { pLine.strokeWidth = 3f; pLine.color = UiKit.debuffColour(a.t); c.drawRect(rr, pLine) }
            a.left?.let { s -> num(c, PartyLayout.buffTime(s.toInt()), rr.centerX(), rr.bottom + st.time - 2f, st.time * 0.95f,
                if (s < 60) Color.WHITE else Theme.gold, Paint.Align.CENTER) }
        }
    }

    /** the Buffs module's inside: buffs from the left, debuffs from the right, a divider between (the top screen's rule: buffs left,
     *  debuffs right), [lines] the most rows of icons */
    private fun buffsInside(c: Canvas, r: RectF, nb: Int = BUFFS.size, nd: Int = DEBUFFS.size) {
        val dW = (r.width() * 0.30f).coerceAtLeast(120f)
        val bz = RectF(r.left + 6f, r.top, r.right - dW - 14f, r.bottom)
        val dz = RectF(r.right - dW, r.top, r.right - 6f, r.bottom)
        buffLine(c, bz, BUFFS.take(nb), false, plate = false)
        pLine.strokeWidth = 2f; pLine.color = Theme.bronzeDim
        c.drawLine(dz.left - 7f, r.top + 8f, dz.left - 7f, r.bottom - 8f, pLine)
        buffLine(c, dz, DEBUFFS.take(nd), true, plate = false)
    }

    /** ink over a part of the page (a module's place given to something else in the mockup) */
    private fun cover(c: Canvas, r: RectF) { pFill.style = Paint.Style.FILL; pFill.color = Theme.ink; pFill.alpha = 255; c.drawRect(r, pFill) }

    /** words wrapped to [maxW] px at [p] */
    private fun wrap(s: String, p: Paint, maxW: Float): List<String> {
        val out = ArrayList<String>(); var line = ""
        for (w in s.split(" ")) {
            val t = if (line.isEmpty()) w else "$line $w"
            if (p.measureText(t) > maxW && line.isNotEmpty()) { out += line; line = w } else line = t
        }
        if (line.isNotEmpty()) out += line
        return out
    }

    /** the shot with its caption band UNDER the screen (never over it): [lines] wrapped, the first gold; [inset] a picture at the
     *  band's right with its own words [insetWords] */
    private fun captioned(b: Bitmap, lines: List<String>, inset: Bitmap? = null, insetWords: String? = null): Bitmap {
        val p = UiKit.bodyPaint(27f, Theme.text)
        val insetW = if (inset != null) 430f else 0f
        val maxW = W - 60f - insetW
        // the lines are one paragraph (they were split only to keep the source short)
        val wrapped = wrap(lines.joinToString(" "), p, maxW).map { it to false }
        val insetH = inset?.let { it.height * (insetW - 20f) / it.width + 40f } ?: 0f
        val capH = maxOf(30f + 38f * wrapped.size, insetH + 20f).toInt()
        val o = Bitmap.createBitmap(W, b.height + capH, Bitmap.Config.ARGB_8888)
        val c = Canvas(o); c.drawColor(Color.rgb(12, 10, 8))
        c.drawBitmap(b, 0f, 0f, null)
        pLine.strokeWidth = 4f; pLine.color = Theme.gold; c.drawLine(0f, b.height + 2f, W.toFloat(), b.height + 2f, pLine)
        for ((i, l) in wrapped.withIndex()) text(c, l.first, 24f, b.height + 44f + 38f * i, 27f, if (l.second) Theme.gold else Theme.text)
        if (inset != null) {
            val x0 = W - insetW + 0f; val y0 = b.height + 14f
            insetWords?.let { text(c, it, x0, y0 + 22f, 22f, Theme.textDim) }
            val r = RectF(x0, y0 + 32f, W - 20f, y0 + 32f + inset.height * (insetW - 20f) / inset.width)
            c.drawBitmap(inset, null, r, pBmp)
            pLine.strokeWidth = 2f; pLine.color = Theme.bronze; c.drawRect(r, pLine)
        }
        b.recycle()
        return o
    }

    // ---------------------------------------------------------------- the shots

    private val REC = HomeLayout(cast = HomeLayout.CastDock.ACROSS)
    private val PLUS_X = 112f
    private val TRASH_X = W - 112f
    private val BAND_Y = 176f

    private fun ready(): Boolean = out != null

    @Test fun modulesSheet() {
        assumeTrue("MODULES_SHOTS not set: the design mockups are drawn only on request", ready())
        val tiles = ArrayList<Pair<File, String>>()
        tiles += shot1EditPlusTrash() to "1  Edit Home: \"+\" and the trash beside the Combat bars"
        tiles += shot2DragToTrash() to "2  A widget carried onto the trash: off Home"
        tiles += shot3Picker() to "3  \"+\": the module picker (catalogue, sizes)"
        tiles += shot4BuffsStandalone() to "4  Buffs: its own module (size M, foot of the map)"
        tiles += shot5BuffsInParty() to "5  Buffs: docked in Party (a line under your row)"
        tiles += shot6BuffsInChat() to "6  Buffs: docked in Chat (its top line, size S)"
        tiles += shot7Meter() to "7  Damage meter: after / in a fight / group / in Party"
        tiles += shot8Single() to "8  One screen: modules as dock cards on the top screen"
        sheet(tiles)
    }

    private fun shot1EditPlusTrash(): File {
        val p = page(REC)
        p.home.editOpen(EditStop.CHAT); settle(40)
        val b = screen(p)
        val c = Canvas(b)
        plusButton(c, PLUS_X, BAND_Y, lit = true)
        trashButton(c, TRASH_X, BAND_Y)
        return save(captioned(b, listOf(
            "Edit mode only: \"+\" in the band's empty left corner, the trash in its right corner. The band itself stays still (ruling 11-22).",
            "Pad: Up from the top widget reaches the band's row: Left = \"+\", Right = the trash. A on \"+\" opens the picker.",
            "Touch: tap \"+\"; drag any removable widget onto the trash.")), "01_edit_plus_trash")
    }

    private fun shot2DragToTrash(): File {
        val p = page(REC)
        p.home.editOpen(EditStop.CHAT); settle(40)
        val b = screen(p)
        val bx = boxes(p.home)
        val chat = RectF(bx["CHAT"] ?: RectF(70f, 390f, 600f, 790f))
        val snap = Bitmap.createBitmap(b, chat.left.toInt(), chat.top.toInt(), chat.width().toInt(), chat.height().toInt())
        val c = Canvas(b)
        val place = RectF(chat).apply { inset(10f, 10f) }
        cover(c, place); well(c, place, false)
        text(c, "Chat's place", place.centerX(), place.centerY(), 30f, Theme.textDim, align = Paint.Align.CENTER)
        plusButton(c, PLUS_X, BAND_Y)
        trashButton(c, TRASH_X, BAND_Y, open = true, hot = true)
        val k = 0.42f
        val lw = chat.width() * k; val lh = chat.height() * k
        val lr = RectF(TRASH_X - lw + 30f, BAND_Y + 20f, TRASH_X + 30f, BAND_Y + 20f + lh)
        pFill.style = Paint.Style.FILL; pFill.color = Color.argb(150, 0, 0, 0); c.drawRoundRect(RectF(lr).apply { offset(10f, 16f) }, R, R, pFill)
        c.save(); c.rotate(-4f, lr.centerX(), lr.centerY())
        c.drawBitmap(snap, null, lr, pBmp)
        pLine.strokeWidth = 6f; pLine.color = Color.rgb(220, 50, 30); c.drawRoundRect(lr, R, R, pLine)
        c.restore()
        pill(c, RectF(TRASH_X - 420f, BAND_Y - 30f, TRASH_X - 150f, BAND_Y + 22f), "Let go: off Home")
        return save(captioned(b, listOf(
            "Finger: hold a widget (it shrinks and follows), drag it up onto the trash: the bin opens red; let go = off Home.",
            "Pad: A lifts, Up carries it to the band's row, Right onto the trash, A drops. B puts it back. Discard (hold Done) undoes all.",
            "The page re-lays without it at once (the other modules take the room); \"+\" brings it back to its default dock.")), "02_drag_to_trash")
    }

    private data class Cat(val name: String, val sizes: String, val pick: Int, val state: String, val docks: String, val new: Boolean = false)
    private val CATALOGUE = listOf(
        Cat("Party list", "S M L", 1, "On Home", "Top / foot of a column"),
        Cat("Chat", "M L", 1, "Off Home", "A column"),
        Cat("Quest card", "S", 0, "On Home", "Over the map / top of chat"),
        Cat("Tap-to-cast bar", "S M", 0, "On Home", "Under / above a column, across"),
        Cat("Buffs", "S M L", 1, "New", "Own / in Party / in Chat", new = true),
        Cat("Damage meter", "S M L", 1, "New", "Foot of a column, in Party", new = true),
        Cat("Swing timer", "S", 0, "Later", "Under the band"),
        Cat("Cooldowns", "S M", 0, "Later", "Foot of a column"))

    private fun shot3Picker(): File {
        val p = page(REC)
        p.home.editOpen(EditStop.CHAT); settle(40)
        val b = screen(p)
        val c = Canvas(b)
        plusButton(c, PLUS_X, BAND_Y, lit = true)
        trashButton(c, TRASH_X, BAND_Y)
        val panel = RectF(40f, 260f, W - 40f, 920f)
        pFill.style = Paint.Style.FILL; pFill.color = Theme.ink; pFill.alpha = 248; c.drawRoundRect(panel, R, R, pFill)
        UiKit.module(c, panel)
        text(c, "Add a module", panel.left + 28f, panel.top + 56f, 42f, Theme.gold, title = true)
        text(c, "A Add   Y Size   X Where   B Back", panel.right - 28f, panel.top + 52f, 26f, Theme.textDim, align = Paint.Align.RIGHT)
        val cw = (panel.width() - 28f * 2 - 20f) / 2f
        val ch = 132f
        for ((i, m) in CATALOGUE.withIndex()) {
            val col = i % 2; val row = i / 2
            val x = panel.left + 28f + col * (cw + 20f); val y = panel.top + 84f + row * (ch + 16f)
            val r = RectF(x, y, x + cw, y + ch)
            val later = m.state == "Later"
            pFill.color = if (later) Color.argb(120, 30, 26, 22) else Color.argb(230, 30, 26, 22); c.drawRoundRect(r, 10f, 10f, pFill)
            pLine.strokeWidth = 2f; pLine.color = if (m.new) Theme.gold else Theme.bronzeDim; c.drawRoundRect(r, 10f, 10f, pLine)
            val pic = RectF(r.left + 14f, r.top + 16f, r.left + 14f + 140f, r.bottom - 16f)
            miniature(c, pic, m.name)
            text(c, m.name, pic.right + 18f, r.top + 42f, 32f, if (later) Theme.textDim else Theme.text)
            text(c, m.docks, pic.right + 18f, r.top + 78f, 22f, Theme.textDim)
            var sx = pic.right + 18f
            for ((k, s) in m.sizes.split(" ").withIndex()) {
                val sr = RectF(sx, r.bottom - 44f, sx + 44f, r.bottom - 12f)
                pFill.color = if (k == m.pick && !later) Theme.gold else Color.argb(200, 50, 44, 36); c.drawRoundRect(sr, 6f, 6f, pFill)
                text(c, s, sr.centerX(), sr.bottom - 8f, 22f, if (k == m.pick && !later) Theme.ink else Theme.text, align = Paint.Align.CENTER)
                sx += 52f
            }
            val stCol = when (m.state) { "On Home" -> Theme.ok; "New" -> Theme.gold; "Off Home" -> Theme.text; else -> Theme.textDim }
            text(c, m.state, r.right - 16f, r.top + 40f, 24f, stCol, align = Paint.Align.RIGHT)
            if (i == 4) goldBox(c, r)
        }
        return save(captioned(b, listOf(
            "The picker rises from \"+\": every module, on Home or not. A on one off Home adds it at its default dock, LIFTED, so the next D-pad",
            "presses place it (A drops). Y steps its size (S / M / L) here or on Home; X picks where (its docks). An \"On Home\" card: A jumps the",
            "cursor to it. \"Later\" = room kept in the catalogue for the next modules (not part of this round).")), "03_plus_picker")
    }

    /** a module's shape in miniature for its picker card (kit ink, bronze, the gold of its key piece) */
    private fun miniature(c: Canvas, r: RectF, name: String) {
        pFill.style = Paint.Style.FILL; pFill.color = Color.argb(255, 14, 12, 10); c.drawRoundRect(r, 8f, 8f, pFill)
        pLine.strokeWidth = 2f; pLine.color = Theme.bronze; c.drawRoundRect(r, 8f, 8f, pLine)
        val bar = { l: Float, t: Float, rr: Float, bb: Float, col: Int -> pFill.color = col; c.drawRoundRect(RectF(l, t, rr, bb), 3f, 3f, pFill) }
        when (name) {
            "Party list" -> for (k in 0..2) { bar(r.left + 10f, r.top + 10f + k * 30f, r.right - 10f, r.top + 34f + k * 30f, Color.rgb(40, 36, 30))
                bar(r.left + 10f, r.top + 10f + k * 30f, r.left + 16f, r.top + 34f + k * 30f, listOf(Theme.classColourOf("HUNTER"), Theme.classColourOf("WARRIOR"), Theme.classColourOf("PRIEST"))[k]) }
            "Chat" -> for (k in 0..4) bar(r.left + 10f, r.top + 12f + k * 18f, r.right - 10f - (k % 3) * 22f, r.top + 20f + k * 18f, Theme.textDim)
            "Quest card" -> { bar(r.left + 10f, r.top + 14f, r.right - 10f, r.top + 44f, Color.rgb(60, 50, 30)); bar(r.left + 16f, r.top + 22f, r.left + 36f, r.top + 38f, Theme.gold) }
            "Tap-to-cast bar" -> for (k in 0..3) bar(r.left + 10f + k * 31f, r.top + 30f, r.left + 36f + k * 31f, r.top + 56f, Color.rgb(70, 90, 120))
            "Buffs" -> { for (k in 0..3) { val ic = Icons.get(BUFFS[k].i); val br = RectF(r.left + 8f + k * 28f, r.top + 26f, r.left + 32f + k * 28f, r.top + 50f)
                    if (ic != null) c.drawBitmap(ic, null, br, pBmp) else bar(br.left, br.top, br.right, br.bottom, Color.rgb(60, 90, 120)) }
                pLine.color = Color.rgb(200, 40, 40); c.drawRect(RectF(r.right - 30f, r.top + 26f, r.right - 8f, r.top + 50f), pLine) }
            "Damage meter" -> for (k in 0..2) bar(r.left + 10f, r.top + 14f + k * 28f, r.left + 10f + (r.width() - 20f) * (1f - k * 0.28f), r.top + 34f + k * 28f,
                listOf(Theme.classColourOf("HUNTER"), Theme.classColourOf("WARRIOR"), Theme.classColourOf("PRIEST"))[k])
            "Swing timer" -> { bar(r.left + 10f, r.centerY() - 6f, r.right - 10f, r.centerY() + 6f, Color.rgb(40, 36, 30)); bar(r.left + 10f, r.centerY() - 6f, r.centerX(), r.centerY() + 6f, Theme.gold) }
            else -> for (k in 0..2) { pLine.color = Theme.textDim; c.drawCircle(r.left + 30f + k * 40f, r.centerY(), 14f, pLine) }
        }
    }

    @Suppress("UNCHECKED_CAST")
    private fun views(home: HomeView): Map<String, View> = (field(home, "views") as Map<Any, View>).entries.associate { it.key.toString() to it.value }

    /** the small map's buff row as drawn now, in Home's px (empty = none) */
    private fun mapBuffRow(home: HomeView): RectF {
        val pane = views(home).getValue("AURAS")
        val r = RectF(field(pane, "buffBox") as RectF)
        r.offset(pane.left + pane.translationX, pane.top + pane.translationY)
        return r
    }

    private fun shot4BuffsStandalone(): File {
        val p = page(REC)
        val b = screen(p)
        val row = mapBuffRow(p.home)
        val bx = boxes(p.home)
        val map = bx["MAP"] ?: RectF(640f, 300f, 1170f, 790f)
        val c = Canvas(b)
        // the map's own buff row is gone (the module has them)
        if (!row.isEmpty) cover(c, RectF(row).apply { inset(-6f, -6f) })
        // the map's foot given to the module (the map shortens, as PR 627's meter widget does: never under MAP_MIN)
        val mod = RectF(map.left, map.bottom - 150f, map.right, map.bottom)
        cover(c, RectF(map.left - 6f, mod.top - 14f, map.right + 6f, map.bottom + 6f))
        UiKit.module(c, mod)
        buffsInside(c, RectF(mod.left + 10f, mod.top + 10f, mod.right - 10f, mod.bottom - 10f))
        pLine.strokeWidth = 3f; pLine.color = Theme.bronze; c.drawLine(map.left + 8f, mod.top - 14f, map.right - 8f, mod.top - 14f, pLine)
        return save(captioned(b, listOf(
            "Buffs as its own module, size M (two lines of icons, times under them). Buffs from the left, debuffs right of the bar",
            "(edge colour = the dispel type). S = one line and \"+N\"; L = two lines with the names beside the icons.",
            "A tap opens today's buff list on that buff (Remove, out of combat). The map draws no buff row while Buffs is elsewhere.",
            "In a fight: hidden as today (the a8 rule); the module keeps its place, empty - or the owner's pick (see the doc).")), "04_buffs_standalone")
    }

    private fun shot5BuffsInParty(): File {
        // today's experiment (feat/party-pet-buffs), the real PartyModuleView: 9 buffs squeezed between a hunter and the pet
        val t = page(REC, group = true, petBuffs = true)
        val tb = screen(t)
        val tp = views(t.home).getValue("PARTY") as PartyModuleView
        val tm = tp.module()
        val y0t = (tp.top + tp.translationY).toInt()
        val today = Bitmap.createBitmap(tb, 0, y0t, (tp.left + tp.translationX + tm.well.r).toInt().coerceAtMost(W), (tm.cells[0].b + 16f).toInt())
        tb.recycle()
        // the proposal on a non-hunter-specific rule: a line UNDER your row, the well's width; the rows under it move down
        val p = page(REC, group = true, petBuffs = false)
        val b = screen(p)
        val pv = views(p.home).getValue("PARTY") as PartyModuleView
        val m = pv.module()
        val ox = pv.left + pv.translationX; val oy = pv.top + pv.translationY
        val lineH = 66f
        val y0 = oy + m.cells[0].b + 4f
        val colR = (ox + m.well.r + 6f).toInt().coerceAtMost(W)
        val chatB = (boxes(p.home)["CHAT"]?.bottom ?: 790f)
        // shift the column under your row down by the line (the chat gives up its last line)
        val moving = Bitmap.createBitmap(b, 0, y0.toInt(), colR, (chatB - y0 - lineH).toInt())
        val c = Canvas(b)
        c.drawBitmap(moving, 0f, y0 + lineH, null)
        val band = RectF(ox + m.cells[0].l, y0, ox + m.cells[1].r, y0 + lineH)
        pFill.style = Paint.Style.FILL; pFill.color = Theme.ink; c.drawRect(RectF(ox + m.well.l + 4f, y0, ox + m.well.r - 4f, y0 + lineH), pFill)
        pFill.color = Color.argb(230, 14, 12, 10); c.drawRoundRect(band, 6f, 6f, pFill)
        buffsInside(c, RectF(band.left + 6f, band.top + 2f, band.right - 6f, band.bottom - 2f))
        // the well's edge redrawn round the taller module
        val well = RectF(ox + m.well.l, oy + m.well.t, ox + m.well.r, oy + m.well.b + lineH)
        goldBox(c, well)
        return save(captioned(b, listOf(
            "Docked in Party: a buff line UNDER your row, the module's full width (every class; solo too - your row is always there). The",
            "party list grows by one line; the chat under it gives up that height. Pet out: its cell keeps its name (no squeeze).",
            "Why not inside the row: today's hunter strip (right) gets ~1/4 of the row - 9 buffs fall to 14 px icons on two lines."),
            today, "Today (1550, hunter strip, 9 buffs):"), "05_buffs_in_party")
    }

    private fun shot6BuffsInChat(): File {
        val p = page(REC)
        val b = screen(p)
        val row = mapBuffRow(p.home)
        val bx = boxes(p.home)
        val chat = bx["CHAT"] ?: RectF(70f, 390f, 600f, 790f)
        val c = Canvas(b)
        if (!row.isEmpty) cover(c, RectF(row).apply { inset(-6f, -6f) })
        val z = RectF(chat.left + 14f, chat.top + 12f, chat.right - 14f, chat.top + 84f)
        pFill.style = Paint.Style.FILL; pFill.color = Theme.ink; c.drawRect(RectF(chat.left + 8f, chat.top + 8f, chat.right - 8f, z.bottom + 6f), pFill)
        buffsInside(c, z)
        pLine.strokeWidth = 2f; pLine.color = Theme.bronzeDim; c.drawLine(chat.left + 16f, z.bottom + 4f, chat.right - 16f, z.bottom + 4f, pLine)
        goldBox(c, chat)
        return save(captioned(b, listOf(
            "Docked in Chat: one line across the chat's top (size S only: ~72 px, two chat lines), the chat's lines start under it.",
            "Too many buffs: \"+N\" at the line's end; a tap on the line opens the buff list over the chat (B closes it).",
            "The chat module's own tap (open the Chat room) still works everywhere below the line.")), "06_buffs_in_chat")
    }

    private fun shot7Meter(): File {
        val b = Bitmap.createBitmap(W, 1080, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Theme.ink)
        text(c, "Damage meter: the game's own C_DamageMeter (as PR 627), never the screen", 30f, 50f, 27f, Theme.gold)
        val a = RectF(30f, 80f, 610f, 520f)
        UiKit.module(c, a)
        text(c, "Damage", a.left + 22f, a.top + 46f, 32f, Theme.gold, title = true)
        text(c, "Healing", a.left + 160f, a.top + 46f, 26f, Theme.textDim)
        num(c, "1:42", a.right - 22f, a.top + 44f, 30f, Theme.text, Paint.Align.RIGHT)
        val rows = listOf(Triple("Varrok", "HUNTER", 312f), Triple("Brannoc", "WARRIOR", 244f), Triple("Grimfang (pet)", "HUNTER", 121f),
            Triple("Seraphine", "PRIEST", 58f))
        val top = 312f
        for ((i, rw) in rows.withIndex()) {
            val y = a.top + 70f + i * 72f
            val rr = RectF(a.left + 16f, y, a.right - 16f, y + 60f)
            pFill.style = Paint.Style.FILL; pFill.color = Color.rgb(28, 24, 20); c.drawRoundRect(rr, 6f, 6f, pFill)
            val col = Theme.classColourOf(rw.second)
            pFill.color = Color.argb(110, Color.red(col), Color.green(col), Color.blue(col))
            c.drawRoundRect(RectF(rr.left, rr.top, rr.left + rr.width() * rw.third / top, rr.bottom), 6f, 6f, pFill)
            UiKit.classIcon(rw.second)?.let { c.drawBitmap(it, null, RectF(rr.left + 8f, rr.top + 10f, rr.left + 48f, rr.top + 50f), pBmp) }
            text(c, "${i + 1}. ${rw.first}", rr.left + 58f, rr.centerY() + 10f, 28f, Theme.text)
            num(c, "${(rw.third * 100).toInt() / 1000.0}k  ${rw.third.toInt()}/s", rr.right - 12f, rr.centerY() + 10f, 26f, Theme.text, Paint.Align.RIGHT)
        }
        text(c, "After the fight (M): everyone, total and per second.", a.left + 18f, a.bottom - 20f, 22f, Theme.textDim)
        val bb = RectF(640f, 80f, 1210f, 190f)
        UiKit.module(c, bb)
        text(c, "In a fight  0:34", bb.left + 22f, bb.top + 52f, 32f, Theme.text)
        text(c, "you: 2nd of 4", bb.right - 18f, bb.top + 52f, 30f, Theme.gold, align = Paint.Align.RIGHT)
        text(c, "In a fight (S): its length and your place only.", bb.left + 22f, bb.bottom - 16f, 22f, Theme.textDim)
        val cc = RectF(640f, 210f, 1210f, 320f)
        UiKit.module(c, cc)
        text(c, "Last fight 0:51   18.4k   361/s", cc.left + 22f, cc.top + 50f, 28f, Theme.text)
        text(c, "Solo / folded (S): one line.", cc.left + 22f, cc.bottom - 16f, 22f, Theme.textDim)
        val rules = listOf("WHAT IT MAY READ (PR 627's probe on a Thor, 2026-11-28):",
            "In a fight every row's name, total and per-second is SECRET, your own row's too; the fight's length and which row is you are plain. So: no live numbers, and never read off the screen (ToS rule).",
            "Out of a fight the whole list reads plain a moment after it ends.",
            "Combat-log events (CLEU): the repo reads none; whether this client gives them to add-ons is unmeasured - a probe before any design leans on them.")
        var y = 356f
        val rp = UiKit.bodyPaint(20f, Theme.text)
        for ((i, l) in rules.withIndex()) for (s in wrap(l, rp, 565f)) { text(c, s, 640f, y, 20f, if (i == 0) Theme.gold else Theme.text); y += 26f }
        val d = RectF(30f, 660f, 1210f, 860f)
        UiKit.module(c, d)
        text(c, "Docked in Party (an option): after a fight each plate carries its share; gone at the next pull", d.left + 22f, d.top + 42f, 25f, Theme.gold)
        for ((i, rw) in rows.filter { !it.first.contains("pet") }.withIndex()) {
            val x = d.left + 22f + i * 390f
            val pr = RectF(x, d.top + 66f, x + 370f, d.top + 150f)
            pFill.color = Color.argb(230, 14, 12, 10); c.drawRoundRect(pr, 6f, 6f, pFill)
            pFill.color = Theme.classColourOf(rw.second); c.drawRect(RectF(pr.left, pr.top, pr.left + 6f, pr.bottom), pFill)
            UiKit.classIcon(rw.second)?.let { c.drawBitmap(it, null, RectF(pr.left + 16f, pr.top + 22f, pr.left + 56f, pr.top + 62f), pBmp) }
            text(c, rw.first, pr.left + 66f, pr.top + 52f, 28f, Theme.classColourOf(rw.second))
            num(c, "${rw.third.toInt()}/s", pr.right - 12f, pr.top + 52f, 26f, Theme.gold, Paint.Align.RIGHT)
        }
        text(c, "Group view: the M list holds 5 rows (a party); L holds 10 and scrolls (raids: 20 / 40).", 30f, 910f, 25f, Theme.text)
        text(c, "Tap: Damage -> Healing -> folded (PR 627's step). X in Edit Home: what it shows, its size.", 30f, 950f, 25f, Theme.text)
        return save(captioned(b, listOf(
            "Sizes: S one line (a fight, folded, solo), M the list (5 rows), L the list with Healing beside Damage (10 rows, scrolls).",
            "Docks: the foot of either column (as PR 627's widget), its own module anywhere a module goes, or the Party option.")), "07_damage_meter")
    }

    private fun shot8Single(): File {
        val b = Bitmap.createBitmap(W, 1000, Bitmap.Config.ARGB_8888)
        val c = Canvas(b); c.drawColor(Color.rgb(24, 30, 22))
        val k = 0.62f
        val sx = (W - 1920f * k) / 2f; val sy = 70f
        val scr = RectF(sx, sy, sx + 1920f * k, sy + 1080f * k)
        pFill.style = Paint.Style.FILL; pFill.color = Color.rgb(52, 66, 42); c.drawRect(scr, pFill)
        pLine.strokeWidth = 3f; pLine.color = Theme.bronze; c.drawRect(scr, pLine)
        text(c, "Top screen in One screen mode (1920 x 1080, schematic: no game capture)", scr.left, sy - 20f, 26f, Theme.gold)
        fun box(l: Float, t: Float, r: Float, bt: Float) = RectF(scr.left + l * k, scr.top + t * k, scr.left + r * k, scr.top + bt * k)
        val left = box(24f, 300f, 470f, 760f)
        val right = box(1450f, 420f, 1896f, 760f)
        val map = box(1500f, 24f, 1896f, 380f)
        val chat = box(24f, 780f, 560f, 1056f)
        for (r in listOf(left, right, map, chat)) UiKit.dockWell(c, r)
        for (i in 0..2) {
            val r = RectF(left.left + 12f, left.top + 14f + i * 52f, left.right - 12f, left.top + 58f + i * 52f)
            pFill.color = Color.argb(SinglePlayLayout.PLATE_ALPHA, 14, 12, 10); c.drawRoundRect(r, 5f, 5f, pFill)
            pFill.color = listOf(Theme.classColourOf("HUNTER"), Theme.classColourOf("WARRIOR"), Theme.classColourOf("PRIEST"))[i]
            c.drawRect(RectF(r.left, r.top, r.left + 4f, r.bottom), pFill)
            if (i == 0) buffLine(c, RectF(left.left + 12f, r.bottom + 2f, left.right - 12f, r.bottom + 40f), BUFFS.take(7), false)
        }
        text(c, "Party card + its buff line", left.left + 10f, left.bottom - 12f, 20f, Theme.text)
        for (i in 0..3) {
            val r = RectF(right.left + 12f, right.top + 14f + i * 34f, right.left + 12f + (right.width() - 24f) * (1f - i * 0.22f), right.top + 40f + i * 34f)
            val col = listOf(Theme.classColourOf("HUNTER"), Theme.classColourOf("WARRIOR"), Theme.classColourOf("HUNTER"), Theme.classColourOf("PRIEST"))[i]
            pFill.color = Color.argb(140, Color.red(col), Color.green(col), Color.blue(col)); c.drawRoundRect(r, 4f, 4f, pFill)
        }
        text(c, "Damage meter card", right.left + 10f, right.bottom - 12f, 20f, Theme.text)
        text(c, "Map (today's dock)", map.left + 10f, map.bottom - 12f, 20f, Theme.text)
        text(c, "Chat (today's dock)", chat.left + 10f, chat.bottom - 12f, 20f, Theme.text)
        pLine.pathEffect = dash; pLine.strokeWidth = 2f; pLine.color = Theme.textDim
        c.drawRect(box(600f, 160f, 1320f, 860f), pLine); pLine.pathEffect = null
        text(c, "the game's centre: never a dock", scr.centerX(), scr.centerY(), 24f, Theme.textDim, align = Paint.Align.CENTER)
        return save(captioned(b, listOf(
            "One screen: a module that opts in gets a PIECE in SingleLayout (its own place per Home / Combat layout, sized in SingleEdit),",
            "drawn in the dock look (see-through plates, thinner text: dockGround) - never the bottom view as it is. The buffs ride the Party",
            "card's line or their own small piece by the HUD; the meter is folded to its one line in fights. Same catalogue and on / off as Home.")), "08_single_screen_docks")
    }

    /** the sheet: two columns of half-size shots, each under its title (a row as tall as its tallest tile) */
    private fun sheet(tiles: List<Pair<File, String>>) {
        val tw = 620; val cap = 50; val gap = 16; val cols = 2; val head = 90
        val bmps = tiles.map { android.graphics.BitmapFactory.decodeFile(it.first.path) }
        val hs = bmps.map { it.height * tw / it.width }
        val rowH = (0 until (tiles.size + 1) / 2).map { r -> maxOf(hs[r * 2], hs.getOrElse(r * 2 + 1) { 0 }) }
        val sw = cols * tw + (cols + 1) * gap; val sh = head + rowH.sumOf { it + cap + gap } + gap
        val s = Bitmap.createBitmap(sw, sh, Bitmap.Config.ARGB_8888)
        val c = Canvas(s); c.drawColor(Color.rgb(10, 9, 8))
        text(c, "Home modules - design mockups (docs/HOME_MODULES_DESIGN.md)", gap.toFloat(), 56f, 34f, Theme.gold, title = true)
        var y = head
        for (r in rowH.indices) {
            for (col in 0 until cols) {
                val i = r * 2 + col
                if (i >= tiles.size) continue
                val x = gap + col * (tw + gap)
                text(c, tiles[i].second, x.toFloat(), y + 34f, 24f, Theme.text)
                val dst = RectF(x.toFloat(), (y + cap).toFloat(), (x + tw).toFloat(), (y + cap + hs[i]).toFloat())
                c.drawBitmap(bmps[i], null, dst, pBmp)
                pLine.strokeWidth = 2f; pLine.color = Theme.bronze; c.drawRect(dst, pLine)
            }
            y += rowH[r] + cap + gap
        }
        File(out!!, "modules_sheet.png").outputStream().use { s.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}

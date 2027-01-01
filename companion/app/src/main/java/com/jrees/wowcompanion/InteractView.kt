package com.jrees.wowcompanion

import android.content.Context
import android.os.SystemClock
import android.graphics.*
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.text.TextUtils
import android.view.MotionEvent
import android.view.View
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import kotlin.math.*

/**
 * The INTERACTION OVERLAY: whatever NPC window the game has open -- a gossip list, a quest being
 * offered or turned in, a vendor -- takes over the whole bottom screen until it is closed or
 * answered. Fed by the WowCompanionInteract addon (`{"type":"interact"}`), one document that
 * carries up to three sections; the most specific one wins (quest > merchant > gossip), and when
 * none is present the overlay goes away and the room underneath is exactly as it was left.
 *
 * It is an INTERRUPT LAYER, not a room (the user's model, carried over from the Guild Wars
 * companion): it is not on the strip, it never changes the selected room, and it covers the strip
 * while it is up.
 *
 * THE LOOK is the game's own (user, 2026-09-28: the first build "looks like an AI interface
 * instead of a Vanilla wow interface"). The art session designed it and the kit draws it: the
 * game's window frame with a portrait ring, the NPC's name in the title bar and its red close
 * button; ONE parchment page for what is read, options as lines on that page; the vendor in the
 * same frame as a scrolling list with tabs on top and rows built like the game's (slot, name
 * plate, price under the name); a stone strip of red buttons along the bottom. The design is in
 * wow-companion-design/popups/SPEC.md. This file keeps the BEHAVIOUR the user approved and the
 * drawing is its last section, so the two change apart.
 *
 * GRAMMAR (the companion UI rules): nothing has a button on its row. A gossip option IS the action,
 * so a tap sends it. Everywhere else a tap SELECTS (a reward, a vendor item) and the one action bar
 * at the bottom acts on the selection.
 *
 * ACTIONS ARE ONE TAP EACH through TapBridge. The addon publishes the pad and the column of every
 * action it offers; the command ("accept 60", "buy 3 2512") is what its reply echoes. The addon
 * re-checks every command against the window that is open when the tap lands.
 *
 * HOW MANY TO BUY is chosen here, with the stepper, and costs nothing until Buy is pressed. A tap
 * carries no number, so a Buy of more than one sends TWO taps from that one touch: the count's
 * cell (row `iqty`), then the item's. The first changes nothing in the game; the second is the
 * one purchase. The limits are the game's own (steps of the vendor's stack, up to a full stack,
 * what the purse covers, what the vendor has left), and the reply says how many were bought.
 *
 * THE CONTROLLER: the highlight is the ADDON's. It takes the D-pad and the face buttons while a
 * window is open, moves its own cursor, acts on A by itself, and sends `nav` with every document:
 * what is highlighted (`cur`), the vendor's tab, picked item and quantity, the picked reward.
 * This view only DRAWS that, so what A does is always what the addon has highlighted; touch keeps
 * working beside it. `nav.n` counts the controller's presses: the view takes the addon's tab /
 * pick / quantity when it changes, and leaves what a finger chose alone in between.
 *
 * FRESHNESS comes from the game's own clock: LogTail stamps every message with the time the game
 * wrote it (`_gt`). LogTail replays megabytes of backlog on start, so a document that merely
 * ARRIVED says nothing about now; one written more than STALE_MS ago is not shown at all. The
 * addon re-sends every 15 s, so an open window never looks stale while the game runs.
 */
class InteractView(context: Context) : View(context) {

    // CRAFT (Interact i182, capture v23): Make Space before a craft, over the Professions room (doc.craft; no game window)
    private enum class Kind { NONE, GOSSIP, QUEST, MERCHANT, TRAINER, STABLE, MAIL, AUCTION, TAXI, BANK, LOOT, PETITION, BOOK, QTSETUP, TRADE, QFULL, CRAFT }
    private enum class Tab(val id: String) { BUY("buy"), SELL("sell"), BACK("back") }     // id: the add-on's word

    /** one tappable or selectable thing: the command is its identity and what a tap sends */
    private class Entry(val cmd: String, val slot: Int, val o: JSONObject, val kind: Int)

    // ---------------------------------------------------------------- state
    private var doc: JSONObject? = null
    private var docGt = -1L
    private var kind = Kind.NONE
    /** the window shown is the LOOT window (single screen mode leaves the game undimmed under it: SingleLook.DIM_LOOT) */
    fun looting(): Boolean = LootShown.alone(kind == Kind.LOOT, kind == Kind.NONE, lastLoot, qfOut != null)
    /** the last window there was is a loot window: with none open now, what this view still shows is that one's ending (its close, the
     *  taken cards' flash, the landing) - never read as an NPC window ("when i loot something the whole screen gets dimmed", 2026-12-22) */
    private var lastLoot = false
    private var sig = ""
    private var dismissedSig: String? = null
    private var dismissedAt = 0L                        // when close() hid this window (the game's own may refuse to close)

    private var tab = Tab.BUY
    private val tabTouch = VendorTabTouch()     // issue 748: a finger's tab on its way to the add-on
    private var selected: String? = null        // a command: the selected vendor row or reward
    private var qty = 1                         // how many purchases of the selected vendor item
    private var cur: String? = null             // what the controller has highlighted, or null
    private var navN = -1                       // the last controller press this view has taken in
    private var shownCur: String? = null        // the highlight the lists were last scrolled to
    private var askedQty = 1                    // what the pending Buy asked for
    private var scrollA = 0f                    // the list, or the quest's prose
    private var scrollB = 0f                    // the quest's rewards pane
    private var contentA = 0f
    private var contentB = 0f
    private var viewA = RectF()
    private var tiersOf = 0; private var tiersQty = 0        // the price tiers shown: whose, and the quantity they were scrolled to
    private var viewB = RectF()

    private var pendingCmd: String? = null
    private var pendingAt = 0L
    private var noteText: String? = null
    private var noteOk = true
    private var noteAt = 0L

    private var qtyMost = 1                     // the most purchases the stepper allows right now
    private val hits = ArrayList<Pair<RectF, String>>()      // "x", "tab:..", "do:<cmd>", "sel:<cmd>", "go"
    private var goCmd: Entry? = null
    private var goWhy: String? = null

    private val pFill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val pArt = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    /** a quest in progress when the kit has no grey ? of the game's: its gold ? with the colour taken out */
    private val pQuestGrey = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(0f) })
    }

    /**
     * The preview harness sets this: every action is shown and named, and NOTHING is sent to the
     * game. The companion never sets it.
     */
    var dryRun = false

    init { visibility = GONE }

    // ---------------------------------------------------------------- input from MainActivity

    /** {"type":"interact", gossip?, quest?, merchant?, act?, pad?, _gt} */
    /** false while the document is one replayed from the backlog (MainActivity's `current`): it may draw, never tap */
    private var docCurrent = true

    private var lastDocAt = 0L                  // when the last document arrived (app clock)

    fun update(msg: JSONObject, current: Boolean = true) {
        lastDocAt = System.currentTimeMillis()
        tradeStopSync(msg, current)
        if (current) SpokenRead.onDoc(msg, android.os.SystemClock.elapsedRealtime())
        if (current) spokenSync(msg)
        if (current) qtModeSync(msg)
        if (current) takeLootGone(msg, doc?.optJSONObject("loot"))
        petTrainSync(msg, current)
        prevLoot = doc?.optJSONObject("loot")
        val prevQf = doc?.optJSONObject("qfull")
        docCurrent = current
        doc = msg
        docGt = msg.optLong("_gt", -1L)
        if (current) fillSwitch(msg)
        // feat/text-input: the item names the auction house shows, kept for this session (the search box's suggestions; memory only)
        if (current) msg.optJSONObject("auction")?.let { au -> TypingWords.sawItems(arr(au, "results").map { it.optString("name") }) }
        val k = when {
            // the controller is LENT (Y at the trainer: the Spellbook room shows; addon i38 `lend`)
            msg.has("lend") -> Kind.NONE
            msg.has("qfull") -> Kind.QFULL                 // Interact i175: the quest log full screen, over the offer (or alone)
            msg.optJSONObject("craft")?.has("space") == true -> Kind.CRAFT     // i182: Make Space before a craft
            msg.has("trade") -> Kind.TRADE                 // i137: a trade (nothing else is open beside it)
            msg.has("quest") -> Kind.QUEST
            msg.has("merchant") -> Kind.MERCHANT
            msg.has("trainer") -> Kind.TRAINER
            msg.has("stable") -> Kind.STABLE
            msg.has("petition") -> Kind.PETITION
            msg.has("book") -> Kind.BOOK                   // a book, letter or plaque (the game's ItemTextFrame), mirrored
            msg.has("mail") -> Kind.MAIL
            msg.has("auction") -> Kind.AUCTION
            msg.has("taxi") -> Kind.TAXI
            msg.has("bank") -> Kind.BANK
            // fix/de-loot-once: a loot window with nothing left in it (the last slot cleared, LOOT_CLOSED on its way) is no window
            msg.has("loot") && LootShown.drawn(msg.optJSONObject("loot")) -> Kind.LOOT
            msg.has("gossip") -> Kind.GOSSIP
            msg.has("qtsetup") -> Kind.QTSETUP           // 1.0.9: QuestTrail's setup assistant / Shared Trail intro, mirrored
            else -> Kind.NONE
        }
        val s = signature(msg, k)
        if (s != sig) {
            // a different window: start at the top, with nothing selected
            scrollA = 0f; scrollB = 0f; selected = null; qty = 1
            // test50 (the user: "some quests are showing grey on accept and decline but they still accept the inputs"): a window
            // that opened from a tap in the last one (a quest picked from the gossip list) arrives before that tap's answer; the
            // wait for it greyed this window's buttons (blocked) for up to PENDING_TIMEOUT_MS, though the game - and the controller -
            // took them all along. The new window IS the answer: the wait ends here
            pendingCmd = null
            if (k != kind || k != Kind.MERCHANT) tab = Tab.BUY
            tabTouch.reset()
            if (dismissedSig != null && dismissedSig != s) dismissedSig = null
        }
        // LOOTWIN 7: the compact window GROWS into Make Space; Make Space's layout is kept for the landing; a new landing starts
        val qsp = msg.optJSONObject("quest")?.optJSONObject("space")
        if (qsp != null) {
            // a second refusal right after the retry keeps Make Space up: the lead-in plays only for a fresh one
            val nowMs = System.currentTimeMillis()
            if (qSpaceAt == 0L || (qSpaceGoneAt > 0L && nowMs - qSpaceGoneAt > 2000L)) qSpaceAt = nowMs
            qSpaceGoneAt = 0L
            lastSpace = questLt(msg.optJSONObject("quest")!!, qsp).also { warmIcons(it, msg.optJSONObject("landing")) }
        } else if (qSpaceAt > 0L && qSpaceGoneAt == 0L) qSpaceGoneAt = System.currentTimeMillis()
        msg.optJSONObject("craft")?.let { cr -> cr.optJSONObject("space")?.let { warmIcons(craftLt(cr, it), null) } }
        val lt0 = msg.optJSONObject("loot")
        if (lt0?.has("space") == true) {
            if (lootCompact) { growAt = System.currentTimeMillis(); growFrom = RectF(lootRect) }
            lastSpace = lt0
        }
        msg.optJSONObject("landing")?.let { ld ->
            val n = ld.optInt("n", 0)
            if (n != landN) {
                landN = n
                val frozen = lastSpace
                if (frozen != null && docCurrent) {
                    landing = ld; landAt = fxClock(); landLt = frozen
                    landHideFrom = ld.optInt("from", -1)
                }
                // fix/hold-delete-anim: the landing is the game's word that the item in that slot is gone (its break plays on); an
                // item that broke there as its delete went is not puffed again
                val fx = fxClock()
                ltEndConfirmAt(ld.optInt("bag"), ld.optInt("slot"), fx)
                landBroke = ltBroke["${ld.optInt("bag")} ${ld.optInt("slot")}"]?.let { fx - it in 0L..LAND_BROKE_MS } == true
            }
        }
        // the landed card never pops back: hidden until a doc no longer lists it (the game's own clear), at most 4 s
        if (landHideFrom >= 0) {
            val still = lt0 != null && arr(lt0, "items").any { it.optInt("i") == landHideFrom }
            if (!still || fxClock() - landAt > 4000L) landHideFrom = -1
        }
        if (lt0 != null) warmIcons(lt0, msg.optJSONObject("landing"))
        // the compact loot window's POP: when it opens (not when Make Space goes back to it), and its close kept on screen
        val compactNow = k == Kind.LOOT && msg.optJSONObject("loot")?.has("space") != true
        if (compactNow && !lootCompact) lootOpenAt = System.currentTimeMillis()
        if (!compactNow && lootCompact && k != Kind.LOOT) { lootCloseAt = System.currentTimeMillis(); lootLast = prevLoot }
        lootCompact = compactNow
        if (k != kind) wait.clear()             // another window (or none): every press-wait ends
        holdEndsOnDoc(prevQf, msg, k)
        kind = k; sig = s
        if (k != Kind.NONE) lastLoot = k == Kind.LOOT
        if (k == Kind.NONE) { pendingCmd = null; dismissedSig = null }
        takeNav(msg.optJSONObject("nav"), k)
        takeProof(msg)
        takeKbd(msg)
        if (current) takeSent(msg)
        if (selected != null && entries().none { it.cmd == selected }) selected = null
        refresh()
    }

    /** the vendor strip's bag / ammo figures (feat/vendor-bag-slots: used / total, ammo / what it fits), from the last Bags document */
    private var vendorSlots: VendorSlots.Slots? = null

    /**
     * The Bags document (`full.bags`; Bags.lua sends it at every BAG_UPDATE_DELAYED, so a purchase shows at once): the vendor's bag and
     * ammo figures ([VendorSlots]). Redrawn only when they changed while a vendor is up.
     */
    fun updateBags(bags: JSONObject) {
        if (!bags.has("freeGeneral") && !bags.has("bags")) return       // a bags section without the counts keeps what was said
        val s = VendorSlots.of(bags, vendorSlots)
        if (s == vendorSlots) return
        vendorSlots = s
        if (kind == Kind.MERCHANT) invalidate()
    }

    private var navSel: String? = null          // the add-on's last vendor selection, as last taken

    private fun tabOf(id: String): Tab = Tab.values().firstOrNull { it.id == id } ?: Tab.BUY

    /** the vendor's list shows tab [t] from its top, nothing selected */
    private fun showTab(t: Tab) {
        if (t == tab) return
        tab = t; selected = null; scrollA = 0f; qty = 1
    }

    /** issue 748: a finger's tab goes to the add-on, which moves the controller's cursor onto it (its own cell; nothing waits for it).
     *  No cell (an older add-on, the row full): the app's tab alone, as before */
    private fun tellTab(t: Tab) {
        val d = doc ?: return
        if (dryRun || !docCurrent || ageMs() > LIVE_MS) return
        val col = d.optJSONObject("merchant")?.optJSONObject("act")?.optJSONObject("tabs")?.let { slotOf(it, t.id) } ?: -1
        if (col < 0) return
        if (TapBridge.tap(context, d.optJSONObject("pad"), rowOf("mertab ${t.id}"), col) { }) tabTouch.sent(System.currentTimeMillis())
    }

    /** the addon's controller state: draw its highlight; take its picks when a press changed them */
    // i138: the trade's right stick (nav.bs: its steps, counted by the add-on) and the cursor last kept in view
    private var tradeBs = 0
    private var tradeBsSeen = 0
    private var tradeTipOver = false            // feat/tooltip-scroll: the trade's tooltip was cut last frame (the stick is its)
    private var tradeCurSeen: String? = null

    private fun takeNav(nav: JSONObject?, k: Kind) {
        val was = cur
        cur = if (nav != null && nav.optBoolean("on") && nav.has("cur")) nav.optString("cur") else null
        tradeBs = nav?.optInt("bs", 0) ?: 0
        if (k != Kind.TRADE) tradeBsSeen = tradeBs
        if (nav == null || k == Kind.NONE) { navN = -1; return }
        // THE VENDOR'S SELECTION follows the add-on's on EVERY document (the user, b139: "when I sell an Item it still shows the
        // grey sell button after on the new item that takes its spot"): a sale's result comes in a document AFTER the press's
        // echo, with the same nav.n, the sold item gone and sel already on the item now under the cursor. Taken unless a finger
        // chose something else meanwhile (then that stays)
        if (k == Kind.MERCHANT) {
            val ns = if (nav.has("sel") && !nav.isNull("sel")) nav.optString("sel") else null
            if (ns != navSel) {
                if (selected == null || selected == navSel || entries().none { it.cmd == selected }) selected = ns
                navSel = ns
            }
        }
        val n = nav.optInt("n", 0)
        // issue 748: the finger and the controller have ONE vendor tab, the add-on's
        if (k == Kind.MERCHANT) tabTouch.take(nav.optString("tab", "buy"), nav.optInt("tt", 0), n != navN, System.currentTimeMillis())?.let { showTab(tabOf(it)) }
        if (n == navN) return
        val first = navN < 0
        navN = n
        // the user, b120: "after selling, it goes to the next Item and shows the sell button grey": the add-on has handled the
        // press by the time its document shows it (its answer comes first), so a controller press's wait ends here at the latest,
        // and a moved cursor (the sold item's place taken by the next) ends it too
        if (!first) wait.answered(null)
        if (was != cur) wait.answered(null)
        val lk = if (nav.has("last") && !nav.isNull("last")) nav.optString("last") else null
        // the document's echo of a press the reader did not see: the pressed look only, never a wait (its answer is already in)
        if (!first && docCurrent && lk != null && lk in PAD_FACES &&
            System.currentTimeMillis() - (padEdgeAt[lk] ?: 0L) > PAD_ECHO_MS) padFlash(lk, startWait = false)
        fun str(key: String) = if (nav.has(key) && !nav.isNull(key)) nav.optString(key) else null
        tipTs = nav.optInt("ts", 0)             // the right stick's steps over a tall tooltip (addon i31)
        val hadX = tipCompare
        tipCompare = nav.optBoolean("xh")       // X held on a comparable item (addon i34)
        // issue 759: while X is held the D-pad and the left stick scroll the comparison too (that hand's thumb is on X)
        val td = nav.optInt("td", 0)
        if (tipCompare && hadX && td != tipTd) tipStack.scroll.nudge((td - tipTd) * TipStack.STEP)
        tipTd = td
        tipStack.scroll.leftToo = tipCompare && kind != Kind.TRADE
        when (k) {
            Kind.MERCHANT -> {
                selected = str("sel"); navSel = selected
                qty = nav.optInt("qty", 1)
            }
            Kind.STABLE -> {
                stInHand = if (nav.has("from")) nav.optInt("from") else -1
                stBox = nav.optBoolean("box")
            }
            Kind.TRAINER -> {
                val f = HashSet<Int>()
                nav.optJSONArray("folds")?.let { a -> for (i in 0 until a.length()) f.add(a.optInt(i)) }
                trFolds = f
                trMenu = nav.optBoolean("menu")
            }
            Kind.QUEST -> {
                if (doc?.optJSONObject("quest")?.optString("stage") == "complete") selected = str("pick")
                scrollA = nav.optInt("scroll", 0) * SCROLL_STEP
            }
            else -> {}
        }
        // the controller took over: a window the finger dismissed comes back
        if (cur != null && dismissedSig == sig) dismissedSig = null
    }

    // ---- THE KEYBOARD FOR A FIELD (1.0.8: Send Mail's To / Subject / letter / money, the auction house's search box and level range).
    // The add-on opens the field (doc.kbd: its name, its value then) on a press or a tap of ours; the Chat keyboard ([keyboard], the
    // host's, along the bottom) types it, and every letter goes at once into the field Chat.lua lent the add-on (chat22), with Chat's
    // own rows and hash check ([fieldStream]). Done (the keyboard's Send / Start) hands the text over and the add-on takes the field
    // down; B or its close taps the doc's "kbd off". Meanwhile the add-on stands still and the presses come from the app's own reader
    // ([onPadKey], the host's unclaimed route), so the keyboard is driven exactly as Chat's and Bags' are.

    /** the host's keyboard (a sibling over this view, along the bottom); null = none hosted */
    var keyboard: ChatKeyboard? = null
    /** the pad when a document brings none (the quests documents': the same shared grid) */
    var padSource: () -> JSONObject? = { null }
    private var kbField: String? = null
    private var kbText = ""
    private var kbOff = -1
    /** the field's own limit (the add-on's: To 48, Subject 64, a money box 2 or 7, ...): more is never typed */
    private var kbMax = ChatStream.MAX
    private val fieldStream = ChatStream({ cells, gap ->
        TapBridge.tapsSpaced(context, doc?.optJSONObject("pad") ?: padSource(), cells, gap) { why -> post { note(why, false) } }
    }, field = true).apply {
        onEvent = { e -> post { if (e is ChatStream.Event.Refused) { note(e.why, false); mailHandOverRefused() }; invalidate() } }
    }
    private val fieldTick = object : Runnable {
        override fun run() { fieldStream.tick(); if (fieldStream.sending) postDelayed(this, 500L) }
    }

    /** the field being typed shows this instead of its value in the document */
    private fun typedOr(field: String, value: String): String = if (kbField == field) kbText else value

    private fun takeKbd(msg: JSONObject) {
        val k = msg.optJSONObject("kbd")
        if (k == null) {
            if (docCurrent && kbField != null) hideKeyboard()
            if (docCurrent) {
                kbClosed = null
                // i167: a level box handed over by the red Search: now the Search itself
                if (searchAfterField) {
                    searchAfterField = false
                    val col = msg.optJSONObject("auction")?.optJSONObject("act")?.let { slotOf(it, "search") } ?: -1
                    if (col >= 0) send("ahsearch", col)
                }
                // i177: a mail box handed over before another box, Send or a tab: now that
                mailAfterField?.let { h -> mailAfterField = null; mailAfter(h, msg) }
            }
            return
        }
        kbOff = k.optInt("off", -1)
        val name = k.optString("name")
        // #536: a window hidden by X / the disc (the game keeping its own open) never opens the keyboard
        if (!InteractFieldKbd.mayOpen(docCurrent, name, kbField, dismissedSig != null && dismissedSig == sig)) return
        // i167: a field B just closed is not opened again by a document written before the add-on heard the "kbd off"
        if (InteractFieldKbd.justClosed(name, kbClosed, System.currentTimeMillis() - kbClosedAt)) return
        val kb = keyboard ?: return
        kbField = name
        kbMax = k.optInt("max", ChatStream.MAX).coerceIn(1, ChatStream.MAX)
        kbText = fieldStream.clean(k.optString("text", ""), kbMax)
        kbOpened = kbText
        mailAfterField = null
        fieldStream.startField(kbText)
        kb.sendWord = if (name == "ahtext") "Search" else "Done"
        kb.text = { kbText }
        kb.onText = { t -> kbText = fieldStream.clean(t, kbMax); fieldStream.setBody(kbText); invalidate() }
        kb.onSend = { if (fieldStream.send()) { removeCallbacks(fieldTick); postDelayed(fieldTick, 500L) } }
        kb.onClose = {
            // i177: B on a mail box with changed words hands them over (the add-on takes the box down); otherwise "kbd off" as before
            if (InteractFieldKbd.mailCloseCommits(kbField, kbText, kbOpened, kb.closingFromVoice)) mailHandOver(MAIL_CLOSE)
            else closeField()
        }
        // VOICE (the user's pick 2026-11-16; Interact i161): on the words fields only (Subject, the letter, the search); the letter adds
        // to its words, the others are replaced; the words copy into the add-on's field at Chat's pace (the finish button's gold fill)
        kb.voiceBox = name in VOICE_FIELDS
        kb.voiceAppend = name == "mailbody"
        kb.voiceMax = kbMax
        kb.copyLeftMs = { fieldStream.copyLeftMs() }
        // feat/text-input: the strip and autocorrect on the words boxes (not the money / level numbers, not To: its own name chips); the
        // search box's best picks are the item names the app knows; it opens again with its words selected (the first key replaces them)
        kb.typing = name in TYPING_FIELDS
        kb.phrases = { if (name == "ahtext") ahNames() else emptyList() }
        kb.words = { emptyList() }
        kb.spaceAfterPick = name != "ahtext"
        kb.open(selectAll = name == "ahtext"); kb.visibility = VISIBLE
        // X on the field (doc.kbd.v), or a finger on its microphone a moment ago: the keyboard opens on its voice page
        val wanted = voiceWanted == name && System.currentTimeMillis() - voiceWantedAt < VOICE_WANT_MS
        voiceWanted = null
        if (kb.voiceBox && (k.optInt("v", 0) == 1 || wanted)) kb.startVoice(fromKeys = false)
    }

    /** feat/text-input: the item names the app knows, for the search box's strip: this window's results and the item open, then this
     *  session's earlier auction house names, then the bags' (TypingWords) */
    private fun ahNames(): List<String> {
        val au = doc?.optJSONObject("auction")
        val here = arr(au, "results").map { it.optString("name") } + listOfNotNull(au?.optJSONObject("item")?.optString("name"))
        return (here + TypingWords.seenItems() + runCatching { TypingWords.game() }.getOrDefault(emptyList())).filter { it.isNotBlank() }.distinct()
    }

    /** a finger on a words field's microphone: the field's own cell (as A), and its voice page when the field opens */
    private var voiceWanted: String? = null
    private var voiceWantedAt = 0L

    /** i167: the field B closed and when (see [InteractFieldKbd.justClosed]); the red Search's level box waiting for its Search */
    private var kbClosed: String? = null
    private var kbClosedAt = 0L
    private var searchAfterField = false

    /**
     * Interact i177 (issue 606: "when I type in a characters name, it disappears when I move to the subject line"): what waits for a
     * mail box's hand-over ([InteractFieldKbd.mailCommits]): the hit itself (another box, Send, a tab, a microphone), or [MAIL_CLOSE]
     * (B). It runs when the add-on's document no longer names the box ([mailAfter]); a refused hand-over keeps the box open
     * ([mailHandOverRefused]).
     */
    private var mailAfterField: String? = null
    /** the open box's words when it opened (B keeps only a change) */
    private var kbOpened = ""

    private fun mailHandOver(after: String) {
        mailAfterField = after
        if (fieldStream.send()) { removeCallbacks(fieldTick); postDelayed(fieldTick, 500L) }
    }

    /** the hand-over was refused (a money box's "numbers only", no answer): the box stays open with its words, B closes it as before */
    private fun mailHandOverRefused() {
        val a = mailAfterField ?: return
        mailAfterField = null
        if (a == MAIL_CLOSE && kbField != null) closeField()
    }

    /** the box handed over (the add-on's document [msg] without it): the hit waiting for it, on that document's cells */
    private fun mailAfter(h: String, msg: JSONObject) {
        val ml = msg.optJSONObject("mail") ?: return
        val act = ml.optJSONObject("act")
        when {
            h == MAIL_CLOSE -> {}
            h.startsWith("act:mailsend|") -> {
                // the Send the player pressed: only if the letter can go now (the name handed over), else the game's reason
                val sd = ml.optJSONObject("send")
                val why = if (sd?.has("why") == true) sd.optString("why") else null
                val col = act?.let { slotOf(it, "send") } ?: -1
                if (why != null) note(why, false) else if (col >= 0) send("mailsend", col)
            }
            h.startsWith("act:") -> {
                val parts = h.substring(4).split('|')
                send(parts[0], parts.getOrNull(1)?.toIntOrNull() ?: -1)
            }
            h.startsWith("voice:") -> {
                val parts = h.substring(6).split('|')
                voiceWanted = parts[0]; voiceWantedAt = System.currentTimeMillis()
                send(parts[1], parts.getOrNull(2)?.toIntOrNull() ?: -1)
            }
        }
    }

    // ---- SEND MAIL'S TO SUGGESTIONS (issue 606's feature, the owner's pick 2026-12-01: "To suggestions: friends, guild and recent mail
    // names as tappable chips"). While the To box is typed, a row of chips under it: the names a letter went to (kept per character,
    // here, on the device: [MailNames]), the add-on's recent mail names, friends and guild (doc.mail.send.names), filtered by what is
    // typed. A finger on a chip (or X on the controller's chosen one; LB / RB choose) spells that name into the box and hands it over (the
    // keyboard's own Done). The names are never logged.

    /** the chips as last drawn */
    private var nameChips: List<MailNames.Name> = emptyList()
    /** the controller's chosen chip */
    private var nameAt = 0
    private var nameLastTyped: String? = null
    /** the last letter recorded among the recent names (its add-on count and character), once */
    private var sentSeen: String? = null

    /** the chips for the To box now (none unless it is typed) */
    private fun namesNow(): List<MailNames.Name> {
        if (kbField != "mailto" || keyboard?.voiceShown == true) return emptyList()
        val sd = doc?.optJSONObject("mail")?.optJSONObject("send") ?: return emptyList()
        val stored = MailNames.prefKey(sd.optString("ck").ifEmpty { null } ?: lastCk)?.let { MailNames.decode(prefs.getString(it, null)) } ?: emptyList()
        return MailNames.filter(MailNames.merge(stored, MailNames.parse(sd.optJSONArray("names"))), kbText)
    }
    /** the character key the add-on last named (a sent letter's document carries it) */
    private var lastCk: String? = null

    /** a letter the game sent: its name kept first among this character's recent names (once per letter) */
    private fun takeSent(msg: JSONObject) {
        val sd = msg.optJSONObject("mail")?.optJSONObject("send") ?: return
        val ck = sd.optString("ck").ifEmpty { null }
        if (ck != null) lastCk = ck
        val to = sd.optString("sentTo").ifEmpty { return }
        val mark = "${sd.optInt("sentN")}|$ck"
        if (mark == sentSeen) return
        sentSeen = mark
        val key = MailNames.prefKey(ck) ?: return
        prefs.edit().putString(key, MailNames.encode(MailNames.remember(MailNames.decode(prefs.getString(key, null)), to))).apply()
    }

    /** a chip picked: the name into the box (only what changed is typed), then the keyboard's Done hands it over */
    private fun pickName(n: String) {
        if (kbField != "mailto") return
        kbText = fieldStream.clean(n, kbMax)
        fieldStream.setBody(kbText)
        if (fieldStream.send()) { removeCallbacks(fieldTick); postDelayed(fieldTick, 500L) }
        invalidate()
    }

    /** LB / RB / X on the To box's chips (only while there are chips; otherwise the keyboard's as before) */
    private fun namesPad(k: String): Boolean {
        if (k != "PADLSHOULDER" && k != "PADRSHOULDER" && k != "PAD3") return false
        val l = namesNow()
        if (l.isEmpty()) return false
        if (keyboard?.accentPick != null) return false
        nameAt = nameAt.coerceIn(0, l.size - 1)
        when (k) {
            "PADLSHOULDER" -> nameAt = (nameAt - 1 + l.size) % l.size
            "PADRSHOULDER" -> nameAt = (nameAt + 1) % l.size
            else -> pickName(l[nameAt].n)
        }
        invalidate()
        return true
    }

    /** the chips in [row] (the line over the keyboard, drawn last: their touches win); false = no chips (the line as before) */
    private fun nameChipsRow(c: Canvas, row: RectF): Boolean {
        val l = namesNow()
        if (kbText != nameLastTyped) { nameLastTyped = kbText; nameAt = 0 }
        nameChips = l
        if (l.isEmpty()) return false
        nameAt = nameAt.coerceIn(0, l.size - 1)
        val h = row.height() - 16f; val gap = 10f
        UiKit.menu(c, row, solid = true)
        val p = UiKit.bodyPaint(27f, Color.WHITE)
        val glyph = 40f
        var x = row.left + 12f
        // LB / RB choose, X puts it in (the controller's way; a finger just taps the chip)
        if (l.size > 1) { UiKit.pad(c, "rev_lshoulder", x + glyph / 2f, row.centerY(), glyph); x += glyph + 8f }
        val rbW = if (l.size > 1) glyph + 12f else 0f
        for ((i, e) in l.withIndex()) {
            val tag = when (e.src) { 'f' -> "Friend"; 'g' -> "Guild"; else -> "" }
            val tp = UiKit.bodyPaint(20f, Theme.dim)
            val sel = i == nameAt
            val xg = if (sel) glyph + 6f else 0f
            val w = 28f + xg + p.measureText(e.n) + (if (tag.isNotEmpty()) 10f + tp.measureText(Tr.t(tag)) else 0f)
            if (x + w > row.right - 12f - rbW) break
            val r = RectF(x, row.top + 8f, x + w, row.top + 8f + h)
            UiKit.keyCap(c, r, "", ChatKeyboard.LOOK, down = sel)
            var tx = r.left + 14f
            if (sel) { UiKit.pad(c, "rev_x", tx + glyph / 2f, r.centerY(), glyph); tx += xg }
            val by = r.centerY() - (p.ascent() + p.descent()) / 2f
            c.drawText(e.n, tx, by, p)
            if (tag.isNotEmpty()) c.drawText(Tr.t(tag), tx + p.measureText(e.n) + 10f, by, tp)
            if (sel) UiKit.focus(c, r)
            hits.add(r to "mname:$i")
            x += w + gap
        }
        if (l.size > 1) UiKit.pad(c, "rev_rshoulder", row.right - 12f - glyph / 2f, row.centerY(), glyph)
        return true
    }

    /** B / the keyboard's close: the add-on drops the field (the value stays as it was), the keyboard goes */
    private fun closeField() {
        if (kbOff >= 0 && !dryRun) TapBridge.tap(context, doc?.optJSONObject("pad") ?: padSource(), "iact", kbOff) { }
        kbClosed = kbField; kbClosedAt = System.currentTimeMillis()
        searchAfterField = false
        mailAfterField = null
        hideKeyboard()
    }

    private fun hideKeyboard() {
        // the field is gone (the add-on closed it): a voice page on it stops without copying anything back (no taps into Chat's own buffer)
        keyboard?.stopVoice(restore = false)
        kbField = null; kbRepeat = null
        removeCallbacks(kbTick); removeCallbacks(fieldTick)
        keyboard?.visibility = GONE
        invalidate()
    }

    /** the keyboard is up: Start is its Done (the host asks before the pause wheel takes Start) */
    fun ownsStart(): Boolean = (kbField != null && visibility == VISIBLE) || sellOwnsStart()

    /** i168: the auction house's Sell form with an item in it: Start is its Post (the add-on keeps Start then), never the pause wheel */
    private fun sellOwnsStart(): Boolean {
        if (visibility != VISIBLE || kind != Kind.AUCTION) return false
        val d = doc ?: return false
        val au = d.optJSONObject("auction") ?: return false
        return AhSellGrid.ownsStart(d.optJSONObject("nav")?.optBoolean("on") == true, au.optString("tab"),
            au.optJSONObject("sell")?.optJSONObject("item") != null)
    }

    private var kbRepeat: String? = null
    private val kbTick = object : Runnable {
        override fun run() { val k = kbRepeat ?: return; keyboard?.press(k); postDelayed(this, KB_REPEAT_MS) }
    }

    /** a controller key from the host's own reader (only while the keyboard is up; the add-on stands still meanwhile) */
    fun onPadKey(k: String, down: Boolean) {
        if (kbField == null || visibility != VISIBLE) return
        val dpad = k == "PADDUP" || k == "PADDDOWN" || k == "PADDLEFT" || k == "PADDRIGHT"
        // issue 606's feature: A's release decides tap or hold on a letter with accents (the keyboard's picker)
        if (!down) { if (kbRepeat == k) { kbRepeat = null; removeCallbacks(kbTick) }; keyboard?.release(k); invalidate(); return }
        // the To box's names: LB / RB move over its chips, X puts the chosen one in (the keyboard does not use them on this box)
        if (namesPad(k)) return
        keyboard?.press(k, holdable = true)
        if (dpad && kbField != null) { kbRepeat = k; removeCallbacks(kbTick); postDelayed(kbTick, KB_REPEAT_FIRST_MS) }
    }

    /** Chat.lua's answers ({"type":"chatt"}): the field's check and its hand-over */
    fun onChatAnswer(msg: JSONObject) {
        if (kbField == null || msg.optString("type") != "chatt") return
        fieldStream.heard(ChatStream.Heard("chatt", msg.optString("op"), msg.optBoolean("ok"),
            if (msg.has("why")) msg.optString("why") else null, msg.optString("ty", ""),
            msg.optInt("len", -1), msg.optInt("h", -1), msg.optInt("tlen", -1), msg.optInt("th", -1), msg.optString("into")))
    }

    // ---- the remembered proof (user, 2026-09-28: "Remember the proof")
    // The addon could not keep anything between loads on this client then, so the app does: "on this game
    // build, with this capture code, the addon's frame heard the controller". After every load the
    // app says so with ONE tap on the addon's `trust` cell, and the game's own windows are hidden
    // from then on. The addon's watchdog takes it back (`bad`), and then it is forgotten.
    // Interact i203 (the user, 2026-12-18: "Why is tapping on rooms also opening it up top?" ... "on the first tap?"): this tap came
    // 15 - 30 s after a login, so the addon keeps the proof in its own saved table too and uses it from the session's hello on.

    private val prefs by lazy { context.getSharedPreferences("interact", Context.MODE_PRIVATE) }
    private var trustBoot = -1L
    private var trustTries = 0
    private var trustAt = 0L

    /** one log line per load and state: since when the game's own windows stay hidden behind the rooms, or why they do not (i203) */
    private var proofSaid = ""
    private fun sayProof(p: JSONObject, kept: Boolean, mode: Boolean) {
        val state = when {
            p.optBoolean("seen") -> "hidden, a press was heard" + if (p.has("bad")) " again after the watchdog's ${p.optString("bad").take(20)}" else ""
            p.has("bad") -> "NOT hidden, the add-on's watchdog: ${p.optString("bad").take(20)}"
            p.optBoolean("trusted") -> "hidden, remembered"
            else -> "not hidden yet"
        }
        val said = "${p.optLong("boot", 0L)} $state"
        if (said == proofSaid) return
        proofSaid = said
        android.util.Log.i("WCHOME", "the game's windows behind the rooms: $state (${System.currentTimeMillis() / 1000L - p.optLong("boot", 0L)} s after the " +
            "add-ons' start; kept in the app: $kept; NPC windows on this screen: $mode)")
    }

    /** {"proof":{"gb":..,"cv":..,"boot":..,"col":..,"seen"?,"trusted"?,"bad"?}} */
    private fun takeProof(msg: JSONObject) {
        val p = msg.optJSONObject("proof") ?: return
        val gb = p.optString("gb", "")
        if (gb.isEmpty() || dryRun) return
        val key = gb + "|" + p.optInt("cv", 0)
        val stored = prefs.getString("proof", null)
        if (docCurrent) sayProof(p, stored == key, msg.optBoolean("mode"))
        if (p.has("bad")) { if (stored != null) prefs.edit().remove("proof").apply(); return }
        if (p.optBoolean("seen")) { if (stored != key) prefs.edit().putString("proof", key).apply(); return }
        if (p.optBoolean("trusted") || stored != key) return
        // only into a game that is running NOW: a document replayed from the backlog taps nothing
        if (!docCurrent || !msg.optBoolean("mode") || ageMs() > LIVE_MS) return
        val pad = msg.optJSONObject("pad") ?: return
        val col = p.optInt("col", -1)
        if (col < 0) return
        val boot = p.optLong("boot", 0L)
        val now = System.currentTimeMillis()
        if (boot != trustBoot) { trustBoot = boot; trustTries = 0 }
        if (trustTries >= TRUST_TRIES || now - trustAt < TRUST_GAP_MS) return
        if (pendingCmd != null || now - lastTapAt < LOCKOUT_MS) return
        trustTries++; trustAt = now
        TapBridge.tap(context, pad, "iact", col) { }
    }

    /**
     * THE TOOLTIP FOR A FINGER'S SELECTION (LATER 1 + 2, user 2026-09-30: "Always, for the highlighted item").
     * The controller's highlight needs nothing: the addon sends the tooltip of what it highlights. A finger's
     * selection is the app's, so the app taps that item's `look` cell on the ipick row once: the addon then
     * sends its tooltip. A look changes nothing in the game (the lock allows a no-action pick tap).
     */
    private var lookedAt: String? = null
    private fun look(cmd: String) {
        if (dryRun || cmd == lookedAt) return
        val d = doc ?: return
        if (!docCurrent || ageMs() > LIVE_MS) return
        val col = lookCol(d, cmd)
        if (col < 0) return
        lookedAt = cmd
        TapBridge.tap(context, d.optJSONObject("pad"), "ipick", col) { }
    }

    /**
     * The addon's tooltip for [cmd], or null. The controller's highlight and the vendor's rows use the same key
     * as the command ("buy 1 159"); a finger's quest reward ("reward <qid> <i>") comes back as "qitem choice <i>".
     */
    private fun tipFor(cmd: String?): JSONObject? {
        val t = doc?.optJSONObject("tip") ?: return null
        if (cmd == null || t.optBoolean("none")) return null
        val k = t.optString("key")
        if (k == cmd) return t
        val m = Regex("""^reward \d+ (\d+)$""").find(cmd) ?: return null
        return if (k == "qitem choice " + m.groupValues[1]) t else null
    }

    /** the reward object behind a quest key ("reward <qid> <i>", "qitem choice|reward <i>"), for its name and quality */
    private fun rewardOf(q: JSONObject, cmd: String, tipKey: String): JSONObject? {
        val rew = q.optJSONObject("rewards") ?: return null
        val (kind, i) = Regex("""^qitem (choice|reward) (\d+)$""").find(tipKey)?.let { it.groupValues[1] to it.groupValues[2].toInt() }
            ?: (Regex("""^reward \d+ (\d+)$""").find(cmd)?.let { "choice" to it.groupValues[1].toInt() } ?: return null)
        val a = rew.optJSONArray(if (kind == "choice") "choices" else "items") ?: return null
        for (n in 0 until a.length()) { val o = a.optJSONObject(n) ?: continue; if (o.optInt("i", -1) == i) return o }
        return null
    }

    private fun str(o: JSONObject, key: String): String? = if (o.has(key) && !o.isNull(key)) o.optString(key) else null

    private fun colourOf(hex: String?, def: Int): Int = TipStack.colour(hex, def)

    // the right stick's steps and X held, from the addon's nav (the shared TipStack draws with them)
    private var tipTs = 0                       // nav.ts: the right stick's steps
    private var tipTd = 0                       // nav.td: the D-pad's steps while X is held (addon i208)
    private var tipCompare = false              // nav.xh: X held, "Currently Equipped" shown

    /**
     * THE TOOLTIP (UI Art's kit, 2026-09-30): it waits 250 ms after the highlight lands and fades in (user: "give them like a
     * quarter second of load time ... and fade them in nicely"); it starts level with the highlighted row ([yRow]), lifted only as
     * far as needed so that it (and its hint, or the comparison) fits above [bottom] ("as close to the cursor as possible").
     * A comparable item shows UI Art's "Compare" hint under it; while X is HELD the worn item(s) ("Currently Equipped") stand
     * SIDE BY SIDE at [cmpX], on the cursor's half (user: "showing the currently equipped on the half of the screen that my
     * cursor is on"; the picture SHEET_tooltip_side.png, "Yes, build it"), same width, same top.
     */
    private fun drawTip(c: Canvas, x: Float, yRow: Float, w: Float, name: String, q: Int, t: JSONObject,
                        top: Float, bottom: Float, cmpX: Float, takesTouch: Boolean = false, capped: Boolean = true): TipStack.Drawn =
        // issue 233 ([takesTouch]: the vendor's list): a finger on the tooltip reads it (drags scroll it), never the tile under it.
        // feat/tooltip-scroll: every other window's tooltip takes a finger only while it is capped and scrolls; the right stick
        // scrolls it smoothly (TipCap: the app reads the stick, the add-on's step count nav.ts is no longer used for a capped one).
        // [capped] = false: the old room-high stack scrolled by the add-on's steps (nothing passes it now: Trade is capped too)
        tipStack.draw(c, x, yRow, w, name, q, t, top, bottom, cmpX, tipCompare, steps = if (capped) 0 else tipTs,
            capped = capped, touch = takesTouch)

    // (hold = false: an NPC window's own add-on already keeps the right stick from the camera while it holds; Trade's scrolls its bags)
    private val tipStack by lazy { TipStack(this, hold = false) }

    /** the `look` column of the item behind [cmd]: vendor lists, or a quest reward ("reward <qid> <i>") */
    private fun lookCol(d: JSONObject, cmd: String): Int {
        entries().firstOrNull { it.cmd == cmd }?.let { e -> e.o.optInt("look", -1).let { if (it >= 0) return it } }
        val m = Regex("""^reward \d+ (\d+)$""").find(cmd) ?: return -1
        val i = m.groupValues[1].toInt()
        val ch = d.optJSONObject("quest")?.optJSONObject("rewards")?.optJSONArray("choices") ?: return -1
        for (n in 0 until ch.length()) {
            val o = ch.optJSONObject(n) ?: continue
            if (o.optInt("i", -1) == i) return o.optInt("look", -1)
        }
        return -1
    }

    /**
     * SELF-HEAL (Home's rule for every room, 2026-09-30): Home calls this when the documents say holder "npc" but no NPC
     * window has been open for a while. ONE no-action tap on the addon's `heal` cell ("release npc"), which lets go only
     * when no game window is open and no room holds. Returns false when there is nothing to tap.
     */
    /**
     * HOME'S DISC TAPPED while one of these windows shows (Home, 2026-10-01: the user's "B ... back to home and closing the
     * loot table", if a touch on the disc should do the same): the window closes as its own close does. False = none open.
     */
    fun closeByTouch(): Boolean {
        // the user's ruling, widened (2026-10-01): "Yes, everywhere it shows B". Any of these windows, but ONLY while its B would
        // go Home (the addon's bnext "home"); a sub-page, a box or a game dialog on top says "back" and a touch closes nothing
        if (kind == Kind.NONE || visibility != VISIBLE) return false
        if (doc?.optString("bnext") != "home" || !docCurrent || ageMs() > LIVE_MS) return false
        close()
        return true
    }

    /** the loot window is on screen (Home: the disc's touch closes it, the user's ruling) */
    fun lootShowing(): Boolean = kind == Kind.LOOT && visibility == VISIBLE

    fun freeAgain(): Boolean {
        val d = doc ?: return false
        if (!docCurrent || ageMs() > LIVE_MS) return false
        val col = if (d.has("heal") && !d.isNull("heal")) d.optInt("heal", -1) else -1
        if (col < 0 || dryRun) return false
        return TapBridge.tap(context, d.optJSONObject("pad"), "iact", col) { }
    }

    /** {"type":"interactack","cmd":..,"ok":..,"why":..} */
    fun ack(msg: JSONObject) {
        val cmd = msg.optString("cmd")
        // test50 (QuestTrail's setup: "Selecting world trail is not doing anything"): every press answered shows: the button flashes
        // gold and a line says it ("World Trail chosen"), even when it was already the choice
        if (msg.optBoolean("ok") && Regex("^qt \\d+$").matches(cmd)) {
            val id = cmd.substringAfter("qt ")
            val it = arr(doc?.optJSONObject("qtsetup"), "items").firstOrNull { it.optString("id") == id }
            if (it != null && it.optString("k") == "button") { qtFlashId = id; qtFlashAt = fxClock(); note(it.optString("t") + " chosen", true); postInvalidateOnAnimation() }
        }
        // f-loot-feedback: a loot the game refused (full bags, locked, ...) shakes its card red, fresh answers only
        if (cmd.startsWith("loot ") && !msg.optBoolean("ok") && abs(gameNow() - msg.optLong("_gt", gameNow())) < 5_000L) {
            shakes[cmd] = fxClock(); postInvalidateOnAnimation()
        }
        if (msg.optBoolean("ok")) wait.answered(cmd) else wait.refused(cmd)
        // fix/hold-delete-anim: an abandon / delete the add-on ran (the controller's release) starts its end; a refusal brings it back
        if (abs(gameNow() - msg.optLong("_gt", gameNow())) < 5_000L) holdAck(cmd, msg.optBoolean("ok"))
        if (pendingCmd == null || pendingCmd != cmd) {
            // not one the app sent: a CONTROLLER action (the addon ran it from a press). Its refusal is shown when it is FRESH
            // (the user, 2026-10-01: "the hold to delete is not doing anything": the addon had refused it, the screen said nothing);
            // a replayed ack from the backlog stays silent
            val gt = msg.optLong("_gt", -1L)
            if (!msg.optBoolean("ok") && gt >= 0 && abs(gameNow() - gt) < 5_000L)
                note(msg.optString("why", "Refused").replaceFirstChar { it.uppercase() }, false)
            return
        }
        pendingCmd = null
        if (cmd == SpokenAloud.PAGE) {                  // Read aloud / Stop: the button itself says it
            if (!msg.optBoolean("ok")) note(SpokenAloud.refused(msg.optString("why", "no reason given")), false)
            postInvalidate(); return
        }
        if (!msg.optBoolean("ok")) { note("Refused: " + msg.optString("why", "no reason given"), false); return }
        if (cmd.startsWith("mailonly") || cmd.startsWith("bklook")) return      // issues 781, 782: the list / the description says it
        if (cmd.startsWith("qf")) return            // Interact i175: the quest log screen's own state says what happened
        // fix/trade-currency (Interact i194): a currency purchase the game asks about first: its own question is up, nothing bought yet
        if (cmd.startsWith("buy ") && msg.optString("why") == "asks") { note("The game asks first", true); return }
        if (cmd.startsWith("buy ") && msg.has("n")) {
            // the addon says how many it bought: a lost count tap shows up here, not in the purse
            val n = msg.optInt("n")
            if (askedQty > 1 && n < askedQty) note("Bought only $n of $askedQty", false)
            else note(if (n > 1) "Bought $n" else "Bought", true)
            return
        }
        note(doneWord(cmd), true)
    }

    /** true while the overlay owns the screen */
    fun showing() = visibility == VISIBLE

    private fun doneWord(cmd: String) = when (cmd.substringBefore(' ')) {
        "buy" -> "Bought"; "sell" -> "Sold"; "back" -> "Bought back"; "repair" -> "Repaired"
        "junk" -> "Junk sold"; "accept" -> "Accepted"; "decline" -> "Declined"
        "reward" -> "Completed"; else -> "Done"
    }

    private fun note(s: String, ok: Boolean) {
        noteText = s; noteOk = ok; noteAt = System.currentTimeMillis(); postInvalidate()
    }

    /** which window this is, so that X can dismiss THIS one and the next one still appears */
    private fun signature(d: JSONObject, k: Kind): String = when (k) {
        Kind.NONE -> ""
        Kind.QFULL -> d.optJSONObject("qfull")!!.let { "qf|${it.optJSONObject("quest")?.optInt("id", 0)}|${it.optInt("k")}" }
        Kind.TRADE -> d.optJSONObject("trade")!!.let { "tr|${it.optString("who")}|${it.has("edit")}" }
        Kind.QUEST -> d.optJSONObject("quest")!!.let {
            "q|${it.optString("stage")}|${it.optInt("id", 0)}|${it.optJSONObject("npc")?.optInt("id", 0)}"
        }
        Kind.MERCHANT -> "m|${d.optJSONObject("merchant")!!.optJSONObject("npc")?.optString("name")}"
        Kind.TRAINER -> "t|${d.optJSONObject("trainer")!!.optJSONObject("npc")?.optString("name")}"
        Kind.STABLE -> "s|${d.optJSONObject("stable")!!.optJSONObject("npc")?.optString("name")}"
        Kind.PETITION -> "pe|${d.optJSONObject("petition")!!.optString("title")}"
        Kind.BOOK -> "it|${d.optJSONObject("book")!!.optString("title")}"
        Kind.QTSETUP -> "qt|${d.optJSONObject("qtsetup")!!.optString("kind")}|${d.optJSONObject("qtsetup")!!.optInt("i")}"
        Kind.MAIL -> d.optJSONObject("mail")!!.let { "ml|${it.optString("tab")}|${it.optJSONObject("send")?.has("bags") == true}" }
        Kind.TAXI -> "tx|${d.optJSONObject("taxi")!!.optInt("map")}"
        Kind.BANK -> d.optJSONObject("bank")!!.let { "bk|${it.optBoolean("acct")}|${it.optInt("page")}" }
        Kind.LOOT -> if (d.optJSONObject("loot")!!.has("space")) "lts" else "lt"
        Kind.CRAFT -> "cs|${d.optJSONObject("craft")!!.optString("title")}"
        Kind.AUCTION -> d.optJSONObject("auction")!!.let { a ->
            "ah|${a.optString("tab")}|${a.optJSONArray("path")?.join(".")}|${a.optJSONObject("item")?.optInt("id")}"
        }
        Kind.GOSSIP -> d.optJSONObject("gossip")!!.let { g ->
            val ids = StringBuilder()
            g.optJSONArray("options")?.let { a -> for (i in 0 until a.length()) ids.append(a.optJSONObject(i)?.optInt("id")).append(',') }
            "g|${g.optJSONObject("npc")?.optString("name")}|$ids"
        }
    }

    // ---------------------------------------------------------------- freshness

    /** the same clock LogTail stamps messages with: ms into the year, in the device's local time */
    private fun gameNow(): Long {
        val c = Calendar.getInstance()
        val doy = DAYS_BEFORE[c.get(Calendar.MONTH)] + c.get(Calendar.DAY_OF_MONTH)
        return ((doy * 24L + c.get(Calendar.HOUR_OF_DAY)) * 60L + c.get(Calendar.MINUTE)) * 60_000L +
            c.get(Calendar.SECOND) * 1000L + c.get(Calendar.MILLISECOND)
    }

    private fun ageMs(): Long = if (docGt < 0) Long.MAX_VALUE else abs(gameNow() - docGt)

    private val ticker = object : Runnable {
        override fun run() { refresh() }
    }

    /** decide whether the overlay is up, and keep checking while a window is open */
    private fun refresh() {
        removeCallbacks(ticker)
        val now0 = System.currentTimeMillis()
        // the user, 2026-10-07: "I dont like when the context menu stays open after making a selection": an action that got no
        // document at all for PENDING_FOLD_MS (the top screen is loading) folds the window away; the next document brings it back
        val silent = pendingCmd != null && now0 - pendingAt > PENDING_FOLD_MS && lastDocAt < pendingAt
        // NEVER A HIDDEN WINDOW HOLDING THE CONTROLLER (the user, 10-22: "I've soft locked myself inside of the AH twice"): B hid
        // ours, but the game's window (dimmed on the top screen, holding the controller) is still open DISMISS_BACK_MS later: ours
        // comes back so the player can see it and close it again
        if (dismissedSig != null && dismissedSig == sig && kind != Kind.NONE && now0 - dismissedAt > DISMISS_BACK_MS && lastDocAt > dismissedAt) {
            dismissedSig = null
            note(Glyphs.say("The game kept this window open: %s closes it", "b"), false)
        }
        val want = (kind != Kind.NONE && sig != dismissedSig && ageMs() < STALE_MS && !silent) || lootClosing() || landing != null ||
            qfOut != null
        // #536: Mail / the auction house keep the field's keyboard at a refresh, but never over a window that is not shown
        if (kbField != null && !InteractFieldKbd.stays(kind == Kind.MAIL || kind == Kind.AUCTION, want)) hideKeyboard()
        val v = if (want) VISIBLE else GONE
        if (visibility != v) visibility = v
        padSubSync(want && (doc?.optJSONObject("nav")?.optBoolean("on") == true || doc?.optJSONObject("nav")?.optJSONObject("fight") != null))
        if (kind != Kind.NONE) postDelayed(ticker, 1000)
        if (lootClosing()) postDelayed(ticker, Motion.MODULE_CLOSE + 20)
        if (landing != null) postDelayed(ticker, LAND_ALL + 40 + landExtra(landing))
        if (qfOut != null) postDelayed(ticker, QuestBurn.FX_MS + 40)
        invalidate()
    }

    /** why actions are unavailable right now, or null if they are available */
    private fun blocked(now: Long): String? = when {
        ageMs() > LIVE_MS -> "Waiting for the game"
        doc?.optJSONObject("pad") == null -> "The game has not published its tap pad"
        pendingCmd != null -> "Waiting for the game to answer"
        now - lastTapAt < LOCKOUT_MS -> "One moment"
        else -> null
    }

    // ---------------------------------------------------------------- the document as entries

    private fun arr(o: JSONObject?, key: String): List<JSONObject> {
        val a: JSONArray = o?.optJSONArray(key) ?: return emptyList()
        return (0 until a.length()).mapNotNull { a.optJSONObject(it) }
    }

    private fun slotOf(o: JSONObject, key: String = "slot") =
        if (o.has(key) && !o.isNull(key)) o.optInt(key, -1) else -1

    /** everything in the current window that can be tapped or selected, in display order */
    private fun entries(): List<Entry> {
        val d = doc ?: return emptyList()
        val out = ArrayList<Entry>()
        when (kind) {
            Kind.GOSSIP -> {
                val g = d.optJSONObject("gossip")
                // b-npc-quest-order: ready to turn in, then new, then in progress (the add-on's cursor walks the same order)
                val (ready, going) = arr(g, "active").partition { it.optBoolean("done", false) }
                for (q in ready) out.add(Entry("turnin ${q.optInt("id")}", slotOf(q), q, K_ACTIVE))
                for (q in arr(g, "available")) out.add(Entry("take ${q.optInt("id")}", slotOf(q), q, K_AVAIL))
                for (q in going) out.add(Entry("turnin ${q.optInt("id")}", slotOf(q), q, K_ACTIVE))
                for (o in arr(g, "options")) out.add(Entry("opt ${o.optInt("id")}", slotOf(o), o, K_OPTION))
            }
            Kind.QUEST -> {
                val q = d.optJSONObject("quest")
                if (q?.optString("stage") == "greeting") {
                    val (ready, going) = arr(q, "active").partition { it.optBoolean("done", false) }
                    for (e in ready) out.add(Entry("pick active ${e.optInt("i")}", slotOf(e), e, K_ACTIVE))
                    for (e in arr(q, "available")) out.add(Entry("pick avail ${e.optInt("i")}", slotOf(e), e, K_AVAIL))
                    for (e in going) out.add(Entry("pick active ${e.optInt("i")}", slotOf(e), e, K_ACTIVE))
                } else if (q?.optString("stage") == "complete") {
                    for (c in arr(q.optJSONObject("rewards"), "choices"))
                        out.add(Entry("reward ${q.optInt("id")} ${c.optInt("i")}", slotOf(c), c, K_CHOICE))
                }
            }
            Kind.MERCHANT -> {
                val m = d.optJSONObject("merchant")
                when (tab) {
                    Tab.BUY -> for (i in arr(m, "items"))
                        out.add(Entry("buy ${i.optInt("i")} ${i.optInt("id")}", slotOf(i), i, K_BUY))
                    Tab.SELL -> for (i in arr(m, "sell"))
                        out.add(Entry("sell ${i.optInt("bag")} ${i.optInt("s")} ${i.optInt("id")}", slotOf(i), i, K_SELL))
                    Tab.BACK -> for (i in arr(m, "buyback"))
                        out.add(Entry("back ${i.optInt("i")} ${i.optInt("id")}", slotOf(i), i, K_BACK))
                }
            }
            Kind.STABLE -> {
                for (pt in arr(d.optJSONObject("stable"), "pets")) out.add(Entry("pet ${pt.optInt("i")}", slotOf(pt), pt, K_PET))
            }
            Kind.TRAINER -> {
                for (sv in arr(d.optJSONObject("trainer"), "services"))
                    if (sv.optString("cat") != "header") out.add(Entry(trCmd(sv), slotOf(sv), sv, K_TRAIN))
            }
            Kind.TAXI -> {
                for (n in arr(d.optJSONObject("taxi"), "nodes")) out.add(Entry("taxi ${n.optInt("i")}", slotOf(n), n, K_TAXI))
            }
            Kind.BANK -> {}
            Kind.LOOT -> for (it in arr(d.optJSONObject("loot"), "items")) out.add(Entry("loot ${it.optInt("i")}", slotOf(it), it, K_LOOT))
            Kind.AUCTION -> {
                val au = d.optJSONObject("auction")
                for (cat in arr(au, "cats")) out.add(Entry("ahcat ${cat.optString("i")}", slotOf(cat), cat, K_AH))
                val rowCol = au?.optJSONObject("act")?.let { slotOf(it, "rowCell") } ?: -1        // Interact i211: the shared row cell
                for (r in arr(au, "results")) out.add(Entry("ahres ${r.optInt("i")}", AhList.resultCell(slotOf(r), rowCol, r.optInt("i")), r, K_AH))
                // Interact i174: a listing's own cell (an older add-on), else the AH's one listing cell (AhList)
                val listCol = au?.optJSONObject("act")?.let { slotOf(it, "list") } ?: -1
                au?.optJSONObject("item")?.let { it ->
                    if (!it.optBoolean("commodity")) for (r in arr(it, "rows"))
                        out.add(Entry("ahrow ${r.optInt("i")}", AhList.cell(slotOf(r), listCol, r.optInt("i")), r, K_AH))
                }
                au?.optJSONObject("act")?.let { a -> out.add(Entry("ahbuy", slotOf(a, "buy"), a, K_AH)) }
            }
            Kind.MAIL -> {
                val ml = d.optJSONObject("mail")
                // Interact i180: a letter's own cell (an older add-on), else the mailbox's low / high letter cell (MailRow)
                val ma = ml?.optJSONObject("act")
                val lo = ma?.let { slotOf(it, "rowLo") } ?: -1
                val hi = ma?.let { slotOf(it, "rowHi") } ?: -1
                for (l in arr(ml, "mails")) out.add(Entry("mail ${l.optInt("i")}", MailRow.cell(slotOf(l), lo, hi, l.optInt("i")), l, K_MAIL))
                ml?.optJSONObject("open")?.let { o ->
                    val i = o.optInt("i")
                    for (it in arr(o, "items")) out.add(Entry("mailtake $i ${it.optInt("a")}", slotOf(it), it, K_MAIL))
                    o.optJSONObject("act")?.let { a ->
                        out.add(Entry("mailmoney $i", slotOf(a, "money"), o, K_MAIL))
                        out.add(Entry("mailall $i", slotOf(a, "all"), o, K_MAIL))
                    }
                }
            }
            Kind.NONE, Kind.PETITION, Kind.BOOK, Kind.QTSETUP, Kind.TRADE, Kind.QFULL, Kind.CRAFT -> {}
        }
        return out
    }

    // ---- SPOKEN'S STOP OPTIONS (1.0.9, Settings > Add-ons): the add-on says the values it has (doc.spoken, Interact i120); one that
    // differs from the player's setting is put right with its cell, at most every SPK_EVERY_MS (a fresh game starts on the defaults)
    private var spkTapAt = 0L
    private fun spokenSync(msg: JSONObject) {
        val sp = msg.optJSONObject("spoken") ?: return
        val cells = sp.optJSONObject("cells") ?: return
        ThirdPartyAddons.init(context)
        val a = ThirdPartyAddons.SPOKEN
        fun want(id: String) = a.options.firstOrNull { it.id == id }?.let { ThirdPartyAddons.option(a, it) } ?: false
        val (k, v) = when {
            sp.optBoolean("close") != want("stopClose") -> "close" to want("stopClose")
            sp.optBoolean("accept") != want("stopAccept") -> "accept" to want("stopAccept")
            else -> return
        }
        val col = cells.optInt(k + if (v) "On" else "Off", -1)
        val now = android.os.SystemClock.uptimeMillis()
        if (col < 0 || dryRun || now - spkTapAt < SPK_EVERY_MS) return
        spkTapAt = now
        TapBridge.tap(context, msg.optJSONObject("pad"), "iact", col) { }
    }

    // ---- QUESTTRAIL MODE (test61): the add-on touches QuestTrail only while the app says "Quest tracking: QuestTrail" (Interact i126,
    // doc.questtrail.on); a difference is put right with its cell, at most every SPK_EVERY_MS. Held back in 1.0.9: never on.
    /**
     * Interact i141 (issue 90, the player: "Pet training causes an addon error and requires a restart"): at a PET trainer the add-on only
     * SELECTS the service (its own buy is forbidden there) and counts each select in `trainer.ptc`, a finger's or the controller's A; each
     * new count here is ONE tap on the secure "itrain" cell, which presses the game's own Train button a moment later (the game's
     * selection event lands first). The first count seen (a replay, a new window) is only remembered.
     */
    private var petTrainSeen: Int? = null
    private var petDropSeen: Int? = null
    private var petScrollSeen: Int? = null
    private fun petTrainSync(msg: JSONObject, current: Boolean) {
        val tr = msg.optJSONObject("trainer")
        if (tr == null) { petTrainSeen = null; petDropSeen = null; petScrollSeen = null; return }
        // Interact i170: a counted press the add-on dropped (the list changed, the game kept its own selection, a timeout ...): its reason
        val dn = tr.optInt("ptwn", 0)
        val dwas = petDropSeen
        petDropSeen = dn
        if (current && dwas != null && dn > dwas) str(tr, "ptw")?.let { note(it, false) }
        // Interact i170b: a service off the game's visible page - the add-on asks for ONE real click on the game's own scroll arrow or
        // track (trainer.pts: its point in game px; ptsn counts the asks). The game's scroll bar acts on a real mouse-down, so its own
        // code scrolls (no taint); local and stream alike through tapGame. The add-on looks again and asks for the next (at most 8)
        val sn = tr.optInt("ptsn", 0)
        val swas = petScrollSeen
        petScrollSeen = sn
        val pts = tr.optJSONObject("pts")
        if (current && swas != null && sn > swas && pts != null && pts.optInt("n") == sn && tr.optBoolean("pet") && !dryRun
            && pts.has("x") && pts.has("y"))
            TapBridge.tapGame(context, msg.optJSONObject("pad"), pts.optDouble("x"), pts.optDouble("y"),
                "the game's trainer scroll (${pts.optString("step")} ${pts.optString("dir")})") { why -> post { note(why, false) } }
        val n = tr.optInt("ptc", 0)
        val was = petTrainSeen
        petTrainSeen = n
        if (!current || was == null || n <= was || !tr.optBoolean("pet") || dryRun) return
        // i170: only a press whose row the add-on found (ptr 1) is tapped; the add-on refuses the rest (the old select-then-Train
        // bought the game window's OWN selection). The Train cell is armed by the add-on only after the game took the row's selection.
        if (tr.optInt("ptr", 0) != 1) return
        val pad = msg.optJSONObject("pad")
        // i142: the game's own row click first (its selection, by its own code), then its Train button
        postDelayed({ TapBridge.tap(context, pad, "itrain", 1) { why -> post { note(why, false) } } }, PET_TRAIN_MS)
        postDelayed({ TapBridge.tap(context, pad, "itrain", 0) { why -> post { note(why, false) } } }, PET_TRAIN_MS + PET_ROW_MS)
    }

    /** Interact i170: a trainer service's command and cursor id, "train <i> <k>" (k = the add-on's identity of the service: its index
     *  moves when the list changes); an add-on before i170 sends no k: "train <i>" */
    private fun trCmd(sv: JSONObject) = "train ${sv.optInt("i")}" + (str(sv, "k")?.let { " $it" } ?: "")

    private var qtModeTapAt = 0L
    private fun qtModeSync(msg: JSONObject) {
        val q = msg.optJSONObject("questtrail") ?: return
        val cells = q.optJSONObject("cells") ?: return
        val want = Settings.questTracking == "questtrail"
        if (q.optBoolean("on") == want) return
        val col = cells.optInt(if (want) "on" else "off", -1)
        val now = android.os.SystemClock.uptimeMillis()
        if (col < 0 || dryRun || now - qtModeTapAt < SPK_EVERY_MS) return
        qtModeTapAt = now
        TapBridge.tap(context, msg.optJSONObject("pad"), "iact", col) { }
    }

    private fun rowOf(cmd: String) = InteractRows.of(cmd)

    private var lastTapAt = 0L

    /**
     * One tap on the pad: [cmd] is what the addon will run and what its reply will echo.
     * [count] > 1 (a vendor purchase only) sends the count's own cell first, from the same touch.
     * [pick] > 0 (i172, the auction house's star on a result row) sends the count cell pick-1 first ALWAYS (row 1 too): the row it names.
     */
    /** the tap for [cmd]; true when it went out (fix/hold-delete-anim: a hold's end plays only for a tap that went; a dry run counts) */
    private fun send(cmd: String, slot: Int, count: Int = 1, pick: Int = 0, row: String = rowOf(cmd)): Boolean {
        // Interact i174: an AH listing with no cell of its own is pressed on the one listing cell, its row number first (AhList)
        if (kind == Kind.AUCTION && cmd.startsWith("ahrow ")) {
            val au = doc?.optJSONObject("auction")
            val own = arr(au?.optJSONObject("item"), "rows").firstOrNull { "ahrow ${it.optInt("i")}" == cmd }?.let { slotOf(it) } ?: -1
            val p = AhList.press(cmd, own, au?.optJSONObject("act")?.let { slotOf(it, "list") } ?: -1)
            if (p != null && p.cmd != cmd) return send(p.cmd, p.slot, pick = p.pick)
        }
        // Interact i211 (issue 772): an AH command or result with no cell of its own (right after the mailbox) on the shared cells, its number first
        if (kind == Kind.AUCTION) {
            val au = doc?.optJSONObject("auction"); val a = au?.optJSONObject("act")
            val n = AhList.number(slot)
            if (n > 0) return send(AhList.DO, a?.let { slotOf(it, "doCell") } ?: -1, pick = n)
            if (cmd.startsWith("ahres ")) {
                val own = arr(au, "results").firstOrNull { "ahres ${it.optInt("i")}" == cmd }?.let { slotOf(it) } ?: -1
                AhList.result(cmd, own, a?.let { slotOf(it, "rowCell") } ?: -1)?.let { return send(it.cmd, it.slot, pick = it.pick) }
            }
        }
        // Interact i180: a letter with no cell of its own is pressed on the mailbox's letter cell, its number first (MailRow)
        if (kind == Kind.MAIL && cmd.startsWith("mail ")) {
            val ml = doc?.optJSONObject("mail")
            val own = arr(ml, "mails").firstOrNull { "mail ${it.optInt("i")}" == cmd }?.let { slotOf(it) } ?: -1
            val ma = ml?.optJSONObject("act")
            val p = MailRow.press(cmd, own, ma?.let { slotOf(it, "rowLo") } ?: -1, ma?.let { slotOf(it, "rowHi") } ?: -1)
            if (p != null && p.cmd != cmd) return send(p.cmd, p.slot, pick = p.pick)
        }
        val now = System.currentTimeMillis()
        blocked(now)?.let { note(it, false); return false }
        if (slot < 0) { note("The game gave this no tap cell", false); return false }
        if (dryRun) {
            lastTapAt = now
            note(if (count > 1) "Preview: qty $count, then $cmd" else "Preview: $cmd", true)
            return true
        }
        if (count > 1 || pick > 0) {
            // same serial worker as the purchase, so the count always lands first
            val sent = TapBridge.tap(context, doc?.optJSONObject("pad"), "iqty", (if (pick > 0) pick else count) - 1) { why ->
                post { pendingCmd = null; note(why, false); holdTapFailed(cmd) }
            }
            if (!sent) { note("The game cannot take a quantity yet: reload the game UI", false); return false }
        }
        askedQty = count
        val ok = TapBridge.tap(context, doc?.optJSONObject("pad"), row, slot) { why ->
            post { pendingCmd = null; note(why, false); holdTapFailed(cmd) }
        }
        if (!ok) { note("The game has not published its tap pad", false); return false }
        pendingCmd = cmd; pendingAt = now; lastTapAt = now
        postDelayed(ticker, PENDING_FOLD_MS + 50L)
        postInvalidate()
        return true
    }

    // ---------------------------------------------------------------- touch

    private var downX = 0f; private var downY = 0f; private var lastY = 0f
    private var dragging = false; private var dragB = false
    private var pressed = ""                    // the hit a finger is on, for the pressed look

    override fun onTouchEvent(e: MotionEvent): Boolean {
        // feat/text-input: a finger on the box being typed (or its line over the keys) places the caret, nothing else
        if (kbField != null && keyboard?.fieldTouch(e) == true) { pressed = ""; invalidate(); return true }
        if (e.actionMasked == MotionEvent.ACTION_DOWN && (lootCompact || lootClosing()) && !lootRect.contains(e.x, e.y)
            && hits.none { it.first.contains(e.x, e.y) }) return false
        // issue #233: a finger on a shown tooltip is the tooltip's - a drag scrolls it, a tap selects nothing under it
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> if (tipStack.scroll.down(e.x, e.y)) { pressed = ""; dragging = false; invalidate(); return true }
            MotionEvent.ACTION_MOVE -> if (tipStack.scroll.move(e.y)) { invalidate(); return true }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (tipStack.scroll.up()) { pressed = ""; invalidate(); return true }
        }
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = e.x; downY = e.y; lastY = e.y; dragging = false
                dragB = viewB.contains(e.x, e.y)
                msDrag = System.currentTimeMillis() - msPaneAt < 400L && msPane.contains(e.x, e.y)
                pressed = hits.lastOrNull { it.first.contains(e.x, e.y) }?.second ?: ""
                if (pressed == "lt:hold") {
                    ltTouchHoldAt = System.currentTimeMillis(); ltTouchFired = false
                    removeCallbacks(ltTouchFire); postDelayed(ltTouchFire, 1000L)
                }
                if (kind == Kind.QFULL && (pressed.startsWith("qf:row ") || pressed == "qf:hold")) qfTouchDown(pressed)    // i176
                petDrag = if (kind == Kind.STABLE && pressed.startsWith("sel:pet ")) pressed.substringAfter("sel:pet ").toIntOrNull() ?: -1 else -1
                invalidate()
            }
            MotionEvent.ACTION_MOVE -> {
                if (petDrag > 0) {
                    if (abs(e.x - downX) + abs(e.y - downY) > 24f) { dragging = true; pressed = "" }
                    petDragX = e.x; petDragY = e.y
                    invalidate()
                    return true
                }
                if (!dragging && abs(e.y - downY) > 18f) { dragging = true; pressed = ""; qfTouchHoldAt = 0L; removeCallbacks(qfTouchFire) }
                if (dragging) {
                    if (msDrag) { msScrollTo += lastY - e.y; msScroll = msScrollTo }
                    else if (dragB) scrollB += lastY - e.y else scrollA += lastY - e.y
                    invalidate()
                }
                lastY = e.y
            }
            MotionEvent.ACTION_UP -> {
                val was = pressed
                if (was == "lt:hold") { pressed = ""; lootHoldEnd(); invalidate(); return true }
                if (kind == Kind.QFULL && (was.startsWith("qf:row ") || was == "qf:hold")) { pressed = ""; qfTouchUp(was); return true }    // i176
                pressed = ""
                val from = petDrag; petDrag = -1
                if (from > 0 && dragging) {
                    val to = hits.lastOrNull { it.first.contains(e.x, e.y) }?.second
                        ?.takeIf { it.startsWith("sel:pet ") }?.substringAfter("sel:pet ")?.toIntOrNull() ?: -1
                    if (to > 0 && to != from) petMove(from, to)
                    invalidate()
                } else if (!dragging) {
                    if (!wait.accept(was)) { invalidate(); return true }      // still waiting for the game: a second tap is ignored
                    tap(e.x, e.y)
                    lingerPress(was)
                    val pc = pendingCmd
                    if (pc != null && System.currentTimeMillis() - pendingAt < 100L) wait.begin(was, pc)
                } else invalidate()
            }
            MotionEvent.ACTION_CANCEL -> { pressed = ""; invalidate() }
        }
        return true       // the overlay owns every touch: nothing reaches the room underneath
    }

    private fun tap(x: Float, y: Float) {
        val hit = hits.lastOrNull { it.first.contains(x, y) }?.second ?: return
        when {
            hit == "x" && kind == Kind.TRADE -> {
                // i137: X closes a trade the way the game does - its Cancel, pressed by the dialogs' secure cell
                val cell = doc?.optJSONObject("trade")?.optJSONObject("cells")?.optInt("cancel", -1) ?: -1
                if (cell >= 0 && !dryRun) TapBridge.tap(context, doc?.optJSONObject("pad"), "idlg", cell) { why -> post { note(why, false) } }
                else note("Press Cancel with the controller", false)
            }
            hit == "x" -> close()
            hit.startsWith("pet:") -> {
                // the charter's own button, pressed by its secure cell on the dialogs' row (Dialogs d18)
                val cell = hit.substring(4).toIntOrNull() ?: return
                if (dryRun) { note("Preview: charter cell $cell", true); return }
                val ok = TapBridge.tap(context, doc?.optJSONObject("pad"), "idlg", cell) { why -> post { note(why, false) } }
                if (!ok) note("The game has not published its tap pad", false)
            }
            hit.startsWith("tab:") -> {
                val t = Tab.valueOf(hit.substring(4))
                val moved = t != tab
                showTab(t)
                if (moved || tabTouch.differs(t.id)) tellTab(t)
            }
            hit.startsWith("sel:ahrow ") || hit.startsWith("sel:taxi ") -> selected = hit.substring(4)
            hit.startsWith("tier:") -> hit.substring(5).split('|').let { p -> send(AhList.CMD, p[1].toInt(), pick = p[0].toInt()) }
            hit.startsWith("bk:") -> bankTap(hit.substring(3))
            hit.startsWith("sel:loot ") -> { selected = hit.substring(4); look(selected!!) }
            hit.startsWith("lt:card ") -> {
                val cmd = hit.substring(8)
                if (selected == cmd || cur == cmd) entries().firstOrNull { it.cmd == cmd }?.let { send(it.cmd, it.slot) }
                else { selected = cmd; look(cmd) }
            }
            hit.startsWith("lt:bag ") -> lootPickBag(hit.substring(7))
            hit.startsWith("lt:yes ") -> hit.substring(7).split(' ').let { p -> send("lootdelr ${p[0]}", p[2].toInt(), p[1].toInt()) }
            hit.startsWith("sel:mail ") -> {
                val cmd = hit.substring(4)
                if (selected == cmd) entries().firstOrNull { it.cmd == cmd }?.let { send(it.cmd, it.slot) }
                selected = cmd
            }
            hit.startsWith("sel:") -> {
                val cmd = hit.substring(4)
                selected = if (selected == cmd && kind == Kind.MERCHANT) null else cmd
                qty = 1
                selected?.let { look(it) }
            }
            hit.startsWith("do:") -> {
                val cmd = hit.substring(3)
                val e = entries().firstOrNull { it.cmd == cmd }
                if (e != null) send(e.cmd, e.slot)
            }
            hit == "go" -> {
                val g = goCmd
                if (g != null) send(g.cmd, g.slot, if (g.kind == K_BUY) qty else 1)
                else goWhy?.let { note(it, false) }
            }
            hit == "mp:-" -> { mailPage = max(0, mailPage - 1); mailPageCur = cur }
            hit == "mp:+" -> { mailPage += 1; mailPageCur = cur }
            hit == "qty:-" -> qty = max(1, qty - 1)
            hit == "qty:+" -> qty = min(qtyMost, qty + 1)
            // the number itself jumps between one and the most that can be bought
            hit == "qty:max" -> qty = if (qty < qtyMost) qtyMost else 1
            // issue 606's feature: a To suggestion's chip
            hit.startsWith("mname:") -> nameChips.getOrNull(hit.substring(6).toIntOrNull() ?: -1)?.let { pickName(it.n) }
            InteractFieldKbd.mailCommits(kbField, kbText, hit) -> {
                // i177 (issue 606): the open mail box's words are handed over first (the keyboard's Done), then this hit (mailAfter)
                mailHandOver(hit)
            }
            hit.startsWith("act:mailsend|") && InteractFieldKbd.mailSendClosesFirst(kbField, kbText) -> {
                // i177: an empty box open: it goes first (the add-on refuses a Send while a box is open), then the Send
                closeField()
                send("mailsend", hit.substringAfter('|').toIntOrNull() ?: -1)
            }
            hit.startsWith("act:ahsearch|") && InteractFieldKbd.searchCommits(kbField) -> {
                // i167 (the user 2026-11-19: "pressing the red search button does not accept what I typed"): the add-on's Search drops the
                // field (kbdClose) and searched with the word it HAD; the typed text is handed over first, as the keyboard's own Search
                // does (the word's Done searches; a level box's Done is followed by the Search itself)
                if (kbField != "ahtext") searchAfterField = true
                if (fieldStream.send()) { removeCallbacks(fieldTick); postDelayed(fieldTick, 500L) }
            }
            hit.startsWith("sec:") -> {
                // a cell of one of the add-on's SECURE rows (issue 667: the bank's Purchase, a click of the game's own button)
                val parts = hit.substring(4).split('|')
                TapBridge.tap(context, doc?.optJSONObject("pad"), parts[0], parts[1].toInt()) { why -> post { note(why, false) } }
            }
            hit.startsWith("act:") -> {
                // a fixed action of the window: accept, decline, continue, repair, junk
                val parts = hit.substring(4).split('|')
                send(parts[0], parts[1].toInt())
            }
            hit.startsWith("mailonly:") -> {
                // issue 782: the letter's number first, then the cell (Interact i212)
                val ml = doc?.optJSONObject("mail")
                MailRow.only(ml?.optJSONObject("act"), hit.substring(9).toIntOrNull() ?: -1, ml?.has("only") == true)?.let { send(it.cmd, it.slot, pick = it.pick) }
            }
            hit.startsWith("bag2:") -> {
                // Interact i209 (issue 763): a bag item past the ibuy row's 40 columns, on the row the add-on named ("bag2:<row>|<col>|<cmd>")
                val parts = hit.substring(5).split('|', limit = 3)
                send(parts[2], parts[1].toInt(), row = parts[0])
            }
            hit.startsWith("why:") -> note(hit.substring(4), false)
            hit.startsWith("fav:") -> {
                // i172: a result row's star: the row's number through the count cell, then the star's cell ("fav:<row>|<col>")
                val parts = hit.substring(4).split('|')
                send("ahfav", parts[1].toInt(), pick = parts[0].toInt())
            }
            hit.startsWith("voice:") -> {
                // i161: the field opens (its own cell, as A) and the app opens its voice page on it
                val parts = hit.substring(6).split('|')
                voiceWanted = parts[0]; voiceWantedAt = System.currentTimeMillis()
                send(parts[1], parts[2].toInt())
            }
        }
        invalidate()
    }

    /**
     * X: the overlay goes away at once, and the game is asked to close its window too. When the
     * game cannot be reached the overlay still goes, and it stays away for THIS window only.
     */
    private fun close() {
        // #536 (1.0.34: "AH room keeps reopening with a price text field focused and the keyboard open"): the field being typed goes
        // with the window (its "kbd off", tapped first), so a window the game keeps open comes back without the field focused or the keyboard up
        if (InteractFieldKbd.closeWithWindow(kbField)) closeField()
        val d = doc
        val slot = d?.optJSONObject("act")?.let { slotOf(it, "close") } ?: -1
        if (!dryRun && slot >= 0 && ageMs() < LIVE_MS && d?.optJSONObject("pad") != null) {
            TapBridge.tap(context, d.optJSONObject("pad"), "iact", slot)
            lastTapAt = System.currentTimeMillis()
        }
        dismissedSig = sig
        dismissedAt = System.currentTimeMillis()
        pendingCmd = null
        refresh()
    }

    // ================================================================ DRAWING
    // Everything below only DRAWS the state above and fills `hits`. The design is the art
    // session's (wow-companion-design/popups/SPEC.md, user's pick 2026-09-28): the game's own
    // window for quests and gossip (frame, portrait ring, the NPC's name in the title bar, ONE
    // parchment page, options as lines on the page), and the vendor in that frame as a scrolling
    // list with the tabs on top and rows built like the game's. No state is decided down here.

    private fun fit(p: TextPaint, s: String, w: Float): String =
        TextUtils.ellipsize(Tr.t(s), p, max(w, 10f), TextUtils.TruncateAt.END).toString()

    private fun layout(s: String, p: TextPaint, w: Int, gap: Float = 5f): StaticLayout =
        StaticLayout.Builder.obtain(Tr.span(s), 0, Tr.span(s).length, p, max(w, 10))
            .setAlignment(Layout.Alignment.ALIGN_NORMAL).setLineSpacing(gap, 1f).build()

    /** the game writes "\r\n" and a player-name token into its prose */
    private fun prose(s: String) = s.replace("\r", "").replace("\$N", "adventurer").replace("\$n", "adventurer").trim()

    /** draws [l] at (x, y) and returns the y under it */
    private fun drawLayout(c: Canvas, l: StaticLayout, x: Float, y: Float): Float {
        c.save(); c.translate(x, y); l.draw(c); c.restore()
        return y + l.height
    }

    private fun itemIcon(o: JSONObject): Bitmap? =
        Icons.getOrUnknown(o.optInt("icon", 0).takeIf { it > 0 })

    /** keep the highlighted row of a list on screen: called once per highlight, not per frame */
    private fun follow(row: Int, rowH: Float, viewH: Float) {
        // i186: the highlight in no row (the list empty a moment, the add-on holding the cursor): followed again once its row is back
        if (row < 0) { shownCur = null; return }
        if (cur == shownCur) return
        shownCur = cur
        val top = row * rowH
        if (top < scrollA) scrollA = top
        else if (top + rowH > scrollA + viewH) scrollA = top + rowH - viewH
    }

    // ---- PRESS FEEDBACK (the user, 2026-10-07: "the buttons don't really look like they are always getting pressed"): a tap's
    // button stays DOWN at least PRESS_MIN_MS after the finger lifts, and the controller's A / B (the addon's nav.last, the press
    // that reached it) shows the cursor's button / the close DOWN the same way
    private fun lingerPress(hit: String) {
        if (hit.isEmpty() || hit == "lt:hold") return
        pressed = hit
        lingerUntil = System.currentTimeMillis() + PRESS_MIN_MS
        invalidate()
        postDelayed({ if (pressed == hit && System.currentTimeMillis() >= lingerUntil) { pressed = ""; invalidate() } }, PRESS_MIN_MS + 10L)
    }
    private var lingerUntil = 0L
    private fun padFlash(key: String, startWait: Boolean = true) {
        val c0 = cur
        // the button that carries the pressed key's glyph in the strip is the one the press does (Buy, Sell, Repair, Take, ...)
        val byGlyph = glyphHits[Glyphs.keyOfPad(key)]
        val curHit = if (c0 == null) null else hits.lastOrNull { h -> h.second == c0 || h.second == "do:$c0" || h.second == "lt:$c0" ||
            h.second.endsWith(" $c0") || h.second.endsWith(":$c0") }?.second
        val set = when (key) {
            "PAD2" -> listOfNotNull(byGlyph ?: hits.lastOrNull { it.second == "x" }?.second)
            "PAD1" -> listOfNotNull(curHit, byGlyph)       // the cursor's thing AND the button A does (a vendor's Buy / Sell)
            "PAD3", "PAD4" -> listOfNotNull(byGlyph)
            else -> emptyList()
        }
        if (set.isEmpty()) return
        if (key != "PAD2" && startWait) {
            byGlyph?.let { wait.begin(it) }
            curHit?.takeIf { it.startsWith("do:") }?.let { wait.begin(it) }
        }
        flashHits = set.toSet()
        flashUntil = System.currentTimeMillis() + PRESS_MIN_MS
        invalidate()
        postDelayed({ invalidate() }, PRESS_MIN_MS + 10L)
    }
    // THE PRESS IN ITS OWN FRAME (the user, b116: "the button push is delayed a moment after I push it ... feels slow and laggy"):
    // nav.last comes back through the game (a round trip). While the window holds the controller, the app's own shared reader
    // (PadHub, one su for every view) gives the face buttons' edges at once; the press is drawn then (display only: what it
    // does still comes from the addon), and the document's nav.last for the same key does not flash it again.
    private var padSub: PadInput? = null
    private var padSubMask = 0
    private val padEdgeAt = HashMap<String, Long>()
    private fun padSubSync(on: Boolean) {
        if (!on) { padSub?.stop(); padSubMask = 0; return }
        val p = padSub ?: PadInput({ _, _, _, _ -> }, { _, _ -> }, { m -> padSubHeld(m) }).also { padSub = it }
        p.start()
    }
    // the loot window's cards and Loot All cell as last drawn, for the controller in a fight (compactLoot)
    private var fightLootCmds: List<String> = emptyList()
    private var fightLootAll = -1
    /** a press read by the app in a fight while the loot window shows: true = handled here */
    private fun fightLootPress(down: Int): Boolean {
        // combat_nav Step 3: only while the game has the pad (fightMode "game"); in room mode the add-on's own N.move drives the loot
        if (kind != Kind.LOOT || !PadOwnerSync.appReadsLoot(doc?.optJSONObject("nav")?.optJSONObject("fight") != null, doc?.optString("fightMode"))
            || fightLootCmds.isEmpty()) return false
        val i = fightLootCmds.indexOf(selected).coerceAtLeast(0)
        when {
            PadInput.isHeld(down, PadInput.SLOT_DPAD_UP) -> selected = fightLootCmds[max(0, i - 1)]
            PadInput.isHeld(down, PadInput.SLOT_DPAD_DOWN) -> selected = fightLootCmds[min(fightLootCmds.size - 1, i + 1)]
            PadInput.isHeld(down, PadInput.SLOT_FACE_BOTTOM) -> entries().firstOrNull { it.cmd == selected }?.let { send(it.cmd, it.slot) }
            PadInput.isHeld(down, PadInput.SLOT_FACE_LEFT) -> if (fightLootAll >= 0) send("lootall", fightLootAll)
            PadInput.isHeld(down, PadInput.SLOT_FACE_RIGHT) -> close()
            else -> return false
        }
        selected?.let { look(it) }
        invalidate()
        return true
    }
    private fun padSubHeld(mask: Int) {
        val down = mask and padSubMask.inv()
        padSubMask = mask
        if (down != 0 && fightLootPress(down)) return
        if (down == 0 || doc?.optJSONObject("nav")?.optBoolean("on") != true) return
        for ((slot, key) in FACE_SLOTS) if (PadInput.isHeld(down, slot)) {
            padEdgeAt[key] = System.currentTimeMillis()
            padFlash(key)
        }
    }
    override fun onDetachedFromWindow() { padSubSync(false); super.onDetachedFromWindow() }
    private val wait = PressWait(this)                  // the game's spinner on a pressed action until the add-on's answer
    private var flashHits: Set<String> = emptySet()
    private var flashUntil = 0L
    /** a finger on it (or its linger), or a controller press flashing it */
    private fun isPressed(hit: String) = pressed == hit || (hit in flashHits && System.currentTimeMillis() < flashUntil)
    private val ownPress = HashSet<String>()            // hits drawn pushed in by their own draw this frame (the kit, a wrapped tile)
    private val ownPrefix = HashSet<String>()           // the same, by the prefix of a hit whose slot is added after the draw
    /** the state of a kit button drawn directly, whose hit starts with [prefix] (a press pushes it in; the overlay leaves it) */
    private fun kitState(prefix: String, base: UiKit.Button = UiKit.Button.UP): UiKit.Button {
        ownPrefix.add(prefix)
        if (base == UiKit.Button.DISABLED) return base
        val now = System.currentTimeMillis()
        val down = pressed.startsWith(prefix) || (now < flashUntil && flashHits.any { it.startsWith(prefix) })
        return if (down) UiKit.Button.DOWN else base
    }
    private val glyphHits = HashMap<String, String>()   // glyph (Glyphs.key: whatever set named it) -> the strip button drawn with it this frame

    private fun state(enabled: Boolean, hit: String, busy: Boolean) = when {
        !enabled -> UiKit.Button.DISABLED
        busy || isPressed(hit) -> UiKit.Button.DOWN
        else -> UiKit.Button.UP
    }

    /** one of the game's red buttons in the strip; [glyph] is the controller button that does the same */
    private fun stripButton(c: Canvas, r: RectF, label: String, hit: String, enabled: Boolean, busy: Boolean,
                            glyph: String? = null, id: String? = null, always: Boolean = false) {
        val st = state(enabled, hit, busy)
        // a glyph says "this controller button does it": true while the controller is ours, and
        // always on an offer's two answers (user, 2026-09-28); the kit pushes a DOWN button in itself (UiKit.pressed)
        val w = wait.isWaiting(hit)
        if (glyph != null && (always || cur != null)) UiKit.button(c, r, label, glyph, st, waiting = w)
        else UiKit.button(c, r, label, st, waiting = w)
        if (glyph != null && enabled) glyphHits[Glyphs.key(glyph)] = hit
        ownPress.add(hit)
        hits.add(r to hit)
        if (id != null && cur == id) UiKit.focus(c, r)
    }

    /** the page of a quest or of a gossip: paper from edge to edge of the window, no border of its own */
    private fun page(c: Canvas, inner: RectF, bottom: Float): RectF {
        val r = RectF(inner.left, inner.top, inner.right, bottom)
        val paper = UiKit.tex("parchment")
        if (paper != null) c.drawBitmap(paper, null, r, pArt)
        else { pFill.color = Theme.parchment; c.drawRect(r, pFill) }
        return r
    }

    /** what an action answered, or why nothing can be done: the strip's free space, for 4 s */
    /**
     * i184 (the user 2026-12-07: "when buying something on the AH sometimes I think someone else buys the same thing so it just kinda sits
     * there and looks like you buy something when you dont"): the game's answer to the last buy (the add-on's buyMsg: "Already sold",
     * "Bought", "No answer from the game" ...) on the strip a moment, gold when it bought; otherwise the usual result line
     */
    private fun buyLine(c: Canvas, au: JSONObject, left: Float, right: Float, cy: Float, now: Long) {
        val bm = au.optJSONObject("buyMsg")
        if (bm == null || (noteText != null && now - noteAt < NOTE_MS) || right - left < 60f) { resultLine(c, left, right, cy, now); return }
        val p = UiKit.bodyPaint(24f, if (bm.optBoolean("ok")) Theme.gold else Theme.unusable)
        c.drawText(Tr.t(fit(p, bm.optString("words"), right - left)), left, cy + 8f, p)
    }

    /** the words of the last action now, and their colour; null = nothing to say */
    private fun resultWords(now: Long): Pair<String, Int>? = when {
        noteText != null && now - noteAt < NOTE_MS -> noteText!! to (if (noteOk) Theme.gold else Theme.unusable)
        pendingCmd != null -> "Waiting for the game" to Theme.dim
        ageMs() > LIVE_MS -> "Waiting for the game" to Theme.dim
        else -> null
    }

    /**
     * issue 756: the vendor's result line, beside its buttons and never in their place: in [free] (the strip's free place, VendorStrip)
     * when the words fit there in two lines, else on a bar of their own right above the strip. The bar takes no touch
     */
    private fun vendorResult(c: Canvas, strip: RectF, free: VendorStrip.Span?, now: Long) {
        val (s, col) = resultWords(now) ?: return
        val p = UiKit.bodyPaint(24f, col)
        if (free != null) {
            val l = layout(s, p, free.width.toInt(), 2f)
            if (l.lineCount <= 2) { drawLayout(c, l, free.left, strip.centerY() + 2f - l.height / 2f); return }
        }
        val l = layout(s, p, (strip.width() - 48f).toInt(), 2f)
        val w = (0 until l.lineCount).maxOf { l.getLineWidth(it) }
        val bar = RectF(strip.left + 8f, strip.top - 6f - l.height - 16f, strip.left + 40f + w, strip.top - 6f)
        pFill.color = Theme.bronzeDim; c.drawRoundRect(bar, 8f, 8f, pFill)
        bar.inset(2f, 2f)
        pFill.color = Theme.panel; c.drawRoundRect(bar, 6f, 6f, pFill)
        drawLayout(c, l, strip.left + 24f, bar.centerY() - l.height / 2f)
    }

    private fun resultLine(c: Canvas, left: Float, right: Float, cy: Float, now: Long): Boolean {
        val (s, col) = resultWords(now) ?: return false
        val p = UiKit.bodyPaint(24f, col)
        if (right - left < 60f) return false
        val l = layout(s, p, (right - left).toInt(), 2f)
        if (l.lineCount <= 2) drawLayout(c, l, left, cy - l.height / 2f)
        else c.drawText(Tr.t(fit(p, s, right - left)), left, cy + 8f, p)
        return true
    }

    // EVERY NPC WINDOW'S PRESS (the user, b114: "are all the NPC menus completed as well?"): whatever a finger or the controller
    // presses that did not push itself in (a gossip / quest / trainer row, a mail or auction row, a loot card, a bank slot, a
    // flight point, a pet, Repair / Junk) gets the pressed look over it: darker, with a pressed-in edge, for PRESS_MIN_MS
    override fun draw(c: Canvas) {
        super.draw(c)
        val now = System.currentTimeMillis()
        val want = HashSet<String>()
        if (pressed.isNotEmpty() && pressed != "lt:hold") want.add(pressed)
        if (now < flashUntil) want.addAll(flashHits)
        for (h in want) {
            if (h in ownPress || ownPrefix.any { h.startsWith(it) } || h == "x" || h.startsWith("why:") || h.startsWith("tab:") ||
                h.startsWith("qty:")) continue
            val r = hits.lastOrNull { it.second == h }?.first ?: continue
            pressShade.color = Color.argb(84, 0, 0, 0)
            c.drawRoundRect(r, 10f, 10f, pressShade)
            pressEdge.color = Color.argb(150, 0, 0, 0)
            c.drawRoundRect(RectF(r).apply { inset(2f, 2f) }, 10f, 10f, pressEdge)
        }
        if (want.isNotEmpty()) postInvalidateOnAnimation()
        // a waiting piece that is not a kit button (a row, a tile): the kit's spinner over it
        for (k in wait.keys()) {
            if (k in ownPress) continue
            val r = hits.lastOrNull { it.second == k }?.first ?: continue
            UiKit.waitOverlay(c, r)
        }
    }
    private val pressShade = Paint(Paint.ANTI_ALIAS_FLAG)
    private val pressEdge = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 5f }

    override fun onDraw(c: Canvas) {
        val now = fxClock()
        val r = RectF(0f, 0f, width.toFloat(), height.toFloat())
        val growing = kind == Kind.LOOT && growAt > 0L && now - growAt < LOOT_GROW
        // the user, RC3: "When looting that animation freezes and makes the screen kind of flash black": after the loot window's
        // close animation the view stayed VISIBLE for a frame with nothing open and painted the whole screen ink. Nothing open,
        // nothing closing, nothing landing: hide at once instead
        if (kind == Kind.NONE && !lootClosing() && landing == null && qfOut == null) { refresh(); return }
        if (!(lootCompact || growing || landing != null || (kind == Kind.NONE && lootClosing()))) c.drawColor(Theme.ink)
        hits.clear(); glyphHits.clear(); ownPress.clear(); ownPrefix.clear(); goCmd = null; goWhy = null
        tipStack.scroll.clear()                           // issue 233: only a tooltip drawn this frame takes a touch
        if (landing != null) {
            if (drawLanding(c, r, now)) { postInvalidateOnAnimation(); return }
            refresh()
        }
        // fix/hold-delete-anim: the Quest log full screen closed (the game took the quest, the offer is taken again) while its burn still
        // plays: the screen as it last stood, frozen (no touch), until the burn and the gap's close are over; then what is open now
        qfOut?.let { o ->
            if (qfEndPlaying(now)) {
                viewA = RectF(); viewB = RectF()
                questFull(c, r, o, now, frozen = true)
                hits.clear(); ownPress.clear(); ownPrefix.clear()
                postInvalidateOnAnimation()
                return
            }
            qfOut = null; qfEnd.clear(); qfEndRows.clear()
            refresh()
            if (kind == Kind.NONE) return
        }
        if (kind == Kind.NONE && lootClosing()) {
            lootLast?.let { compactLoot(c, r, it, now, closing = true) }
            postInvalidateOnAnimation()
            return
        }
        viewA = RectF(); viewB = RectF()
        val d = doc ?: return
        if (pendingCmd != null && now - pendingAt > PENDING_TIMEOUT_MS) {
            pendingCmd = null
            note("No answer from the game", false)
        }
        when (kind) {
            Kind.GOSSIP -> {
                val g = d.optJSONObject("gossip") ?: return
                pageOfLines(c, r, g.optJSONObject("npc")?.optString("name", "") ?: "",
                    prose(g.optString("text", "")), "portrait_gossip", now)
            }
            Kind.QUEST -> {
                val q = d.optJSONObject("quest") ?: return
                val npc = q.optJSONObject("npc")?.optString("name", "") ?: ""
                val qs = q.optJSONObject("space")
                if (q.optString("stage") == "greeting") pageOfLines(c, r, npc, prose(q.optString("text", "")), "portrait_quest", now)
                else if (qs != null) questSpace(c, r, q, qs, npc, now)
                else questWindow(c, r, q, npc, now)
            }
            Kind.MERCHANT -> {
                val m = d.optJSONObject("merchant") ?: return
                vendorWindow(c, r, m, now)
            }
            Kind.TRAINER -> {
                val t = d.optJSONObject("trainer") ?: return
                trainerWindow(c, r, t, now)
            }
            Kind.STABLE -> {
                val st = d.optJSONObject("stable") ?: return
                stableWindow(c, r, st, now)
            }
            Kind.PETITION -> {
                val pe = d.optJSONObject("petition") ?: return
                petitionWindow(c, r, pe)
            }
            Kind.BOOK -> {
                val bk = d.optJSONObject("book") ?: return
                bookWindow(c, r, bk)
            }
            Kind.QTSETUP -> {
                val q = d.optJSONObject("qtsetup") ?: return
                qtWindow(c, r, q, now)
            }
            Kind.MAIL -> {
                val ml = d.optJSONObject("mail") ?: return
                mailWindow(c, r, ml, now)
            }
            Kind.TRADE -> {
                val td = d.optJSONObject("trade") ?: return
                tradeWindow(c, r, td, now)
            }
            Kind.AUCTION -> {
                val au = d.optJSONObject("auction") ?: return
                auctionWindow(c, r, au, now)
            }
            Kind.TAXI -> {
                val tx = d.optJSONObject("taxi") ?: return
                taxiWindow(c, r, tx, now)
            }
            Kind.BANK -> {
                val bk = d.optJSONObject("bank") ?: return
                bankWindow(c, r, bk, now)
            }
            Kind.LOOT -> {
                val lt = d.optJSONObject("loot") ?: return
                lootWindow(c, r, lt, now)
            }
            Kind.QFULL -> {
                val qf = d.optJSONObject("qfull") ?: return
                questFull(c, r, qf, now)
            }
            Kind.CRAFT -> {
                val cr = d.optJSONObject("craft") ?: return
                val sp = cr.optJSONObject("space") ?: return
                makeSpace(c, r, craftLt(cr, sp), sp, now)
            }
            Kind.NONE -> {}
        }
        // the close button is the frame's; its touch area is grown to the touch floor. Gossip, the quest-giver list
        // and a quest offer have no X (Goodbye / Decline close them), so no touch box either
        val q = d.optJSONObject("quest")
        val noX = kind == Kind.GOSSIP || kind == Kind.LOOT || kind == Kind.QFULL || kind == Kind.CRAFT || (kind == Kind.QUEST && (q?.optString("stage") == "greeting" || q?.optString("stage") == "detail"))
        if (!noX) hits.add(UiKit.windowClose(r) to "x")
        if (pendingCmd != null || (noteText != null && now - noteAt < NOTE_MS)) redrawIn(250)
        typingLine(c, r, now)
        fightLine(c, r, d)
    }

    /**
     * i136 (test76, the user: "Hide the game's"): a window that opened in a fight is dimmed on the top screen while the controller is
     * still the game's (bindings are locked until the fight ends or the ENTER tap lands), so the game's A acts on its invisible window:
     * the line says what it will do (the add-on reads the game's own selection: nav.fight.a). Gone once the controller is ours.
     */
    private fun fightLine(c: Canvas, r: RectF, d: JSONObject) {
        val f = d.optJSONObject("nav")?.optJSONObject("fight") ?: return
        val a = f.optString("a", "")
        val text = if (a.isNotEmpty()) "${Glyphs.name("a")}: $a" else Glyphs.say("%s acts on the game's selection", "a")
        val lp = UiKit.bodyPaint(26f, Theme.gold)
        val tp = UiKit.bodyPaint(26f, Color.WHITE)
        val lab = "In combat"
        val w = minOf(r.width() - 40f, lp.measureText(lab) + tp.measureText(text) + 90f)
        val box = RectF(r.centerX() - w / 2f, r.top + 10f, r.centerX() + w / 2f, r.top + 66f)
        UiKit.menu(c, box, solid = true)
        c.drawText(Tr.t(lab), box.left + 24f, box.centerY() + 9f, lp)
        val x = box.left + 48f + lp.measureText(lab)
        val maxW = box.right - 20f - x
        val drawn = if (tp.measureText(text) > maxW) text.take(tp.breakText(text, true, maxW - 24f, null)) + "…" else text
        c.drawText(Tr.t(drawn), x, box.centerY() + 9f, tp)
    }

    /** the field each keyboard field types, by the add-on's name: its words over the keyboard */
    private val fieldWords = mapOf("mailto" to "To", "mailsubject" to "Subject", "mailbody" to "Letter", "mailgold" to "Gold",
        "mailsilver" to "Silver", "mailcopper" to "Copper", "ahtext" to "Search", "ahmin" to "Level from", "ahmax" to "Level to")

    /**
     * THE LINE OVER THE KEYBOARD (f-mailbox-look): the keyboard covers the window's lower half, where some fields stand (the money,
     * the level range), so what is typed always shows just above it, as Chat's message bar: the field's name in gold, the text, the
     * caret. Touches above the keyboard still reach the window.
     */
    private fun typingLine(c: Canvas, r: RectF, now: Long) {
        val field = kbField ?: return
        val kh = keyboard?.let { if (it.height > 0) it.height else it.boardHeight() } ?: return
        val box = RectF(r.left + 8f, r.bottom - kh - 86f, r.right - 8f, r.bottom - kh - 6f)
        // issue 606's feature: while To is typed (its words show in the To box itself) the line holds the To box's names instead
        if (field == "mailto" && kind == Kind.MAIL && nameChipsRow(c, box)) return
        UiKit.menu(c, box, solid = true)
        val lab = (fieldWords[field] ?: "Text") + ":"
        val lp = UiKit.bodyPaint(26f, Theme.gold)
        c.drawText(Tr.t(lab), box.left + 22f, box.centerY() + 9f, lp)
        val x = box.left + 40f + lp.measureText(lab)
        val tp = UiKit.bodyPaint(28f, Color.WHITE)
        val maxW = box.right - 24f - x
        // feat/text-input: the caret where the keys go, the selection; a finger here places the caret too
        keyboard?.drawField(c, "line", kbText, x, box.centerY() + 10f, tp, maxW, box, box.top + 18f, box.bottom - 18f)
        redrawIn(500L)
    }

    /**
     * B ON THE CLOSE X (user, 2026-09-29 11:00: "with vendors I cant see the home bar, so the B
     * should be on the X on the top"; 11:23 picked look 1, the small B on the X's corner). This window
     * covers the bottom bar, so Home's B cannot be seen here: the frame's close X carries it while the
     * addon says the next B closes the window and goes Home (`bnext` = "home"); whenever B would do
     * something else first ("back", e.g. a game dialog on top), the plain X. The look is UI Art's kit
     * (`windowFrame(closeB)`).
     */
    private fun closeB(): Int = if (doc?.optString("bnext") == "home") CLOSE_B_LOOK else 0

    // ---- gossip, and the old-style quest list: what the NPC says, then LINES ON THE PAGE

    private fun pageOfLines(c: Canvas, r: RectF, npc: String, said: String, portrait: String, now: Long) {
        val inner = UiKit.windowGround(c, r)
        val strip = UiKit.strip(c, inner)
        val paper = page(c, inner, strip.top - 6f)

        var y = inner.top + 36f
        if (said.isNotEmpty()) {
            val l = layout(said, UiKit.inkPaint(29f), (inner.width() - 200f).toInt())
            c.save(); c.clipRect(paper.left, paper.top, paper.right, paper.top + paper.height() * 0.42f)
            y = drawLayout(c, l, inner.left + 150f, y)
            c.restore()
            y = min(y, paper.top + paper.height() * 0.42f)
        }
        y = max(y + 22f, r.top + UiKit.WINDOW_UNDER_RING + 10f)

        // column-major: one column up to 4 entries, two above
        val list = entries()
        val cols = if (list.size > 4) 2 else 1
        val rows = if (cols == 2) (list.size + 1) / 2 else list.size
        val colw = (inner.width() - 60f) / 2f
        viewA = RectF(paper.left, y, paper.right, paper.bottom - 8f)
        contentA = rows * LINE_H + 8f
        val at = list.indexOfFirst { it.cmd == cur }
        follow(if (at < 0) -1 else at % max(1, rows), LINE_H, viewA.height())
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - viewA.height()))
        c.save(); c.clipRect(viewA)
        for ((i, e) in list.withIndex()) {
            val col = i / max(1, rows); val row = i % max(1, rows)
            val x = inner.left + 30f + col * colw
            val ry = y + row * LINE_H - scrollA
            val line = RectF(x, ry + 6f, x + (if (cols == 2) colw - 10f else inner.width() - 70f), ry + 105f)
            if (line.bottom < viewA.top || line.top > viewA.bottom) continue
            val usable = e.kind != K_OPTION || e.o.optInt("status", 0) == 0
            val hit = if (usable) "do:${e.cmd}" else "why:Not available"
            // the gold selection with the A glyph (user, 2026-09-30: "Menu's with a single option aren't always obvious
            // that I need to press A" / "a golden highlight in most selection scenarios"); UI Art's paperGold
            if (cur == e.cmd) UiKit.paperGold(c, line, look = PAPER_GOLD, glyph = "rev_a")
            else if (pendingCmd == e.cmd || pressed == hit && usable) UiKit.paperGlow(c, line)
            val pic = RectF(x + 18f, ry + 31f, x + 66f, ry + 79f)
            pArt.alpha = if (usable) 255 else 110
            UiKit.pixel.alpha = pArt.alpha
            when (e.kind) {
                K_AVAIL -> UiKit.tex("icon_quests")?.let { c.drawBitmap(it, null, pic, pArt) }
                // b-npc-quest-icons: the gold ? only when it is ready to turn in; in progress, the game's grey ?
                // (GossipFrame's IncompleteQuestIcon, fid 365195 in the kit), else the gold one with its colour taken out
                K_ACTIVE -> if (e.o.optBoolean("done", false)) UiKit.tex("icon_turnin")?.let { c.drawBitmap(it, null, pic, pArt) }
                    else UiKit.icon(365195)?.let { c.drawBitmap(it, null, pic, pArt) }
                        ?: UiKit.tex("icon_turnin")?.let { pQuestGrey.alpha = pArt.alpha; c.drawBitmap(it, null, pic, pQuestGrey) }
                else -> {
                    val id = e.o.optInt("icon", 0)
                    val big = Icons.get(id.takeIf { it > 0 })
                    if (big != null) c.drawBitmap(big, null, pic, pArt)
                    else (UiKit.icon(id) ?: UiKit.icon(132053))?.let { c.drawBitmap(it, null, pic, UiKit.pixel) }
                }
            }
            pArt.alpha = 255; UiKit.pixel.alpha = 255
            val p = UiKit.inkPaint(31f)
            if (!usable) p.color = Theme.parchmentInkDim
            val label = if (e.kind == K_OPTION) e.o.optString("name", "...") else e.o.optString("title", "Quest")
            c.drawText(Tr.t(fit(p, label, line.right - 12f - (x + 84f))), x + 84f, ry + 55f - (p.ascent() + p.descent()) / 2f, p)
            val clip = RectF(line.left, max(line.top, viewA.top), line.right, min(line.bottom, viewA.bottom))
            if (clip.height() > 0f) hits.add(clip to hit)
        }
        c.restore()
        if (contentA > viewA.height() + 2f)
            UiKit.scrollBar(c, RectF(inner.right - 40f, viewA.top, inner.right - 2f, viewA.bottom),
                scrollA / contentA, min(1f, (scrollA + viewA.height()) / contentA))

        // GOODBYE is back, with B (user, 2026-09-30: "I really want to re add the goodbye button and remove the x
        // for those"; this reverses their "Drop Goodbye" of the same day)
        val bt = strip.top + 13f
        val bye = RectF(inner.right - 338f, bt, inner.right - 8f, bt + 111f)
        stripButton(c, bye, "Goodbye", "x", enabled = true, busy = false, glyph = UiKit.backGlyph(), always = true)
        resultLine(c, inner.left + 24f, bye.left - 24f, strip.centerY() + 2f, now)
        // no X here: Goodbye (B) closes (user, 2026-09-30: "re add the goodbye button and remove the x"; art-kit f900e7a)
        UiKit.windowFrame(c, r, npc, UiKit.tex(portrait), close = false)
    }

    // ---- a quest being offered, asked about, or turned in: ONE page, two columns

    private fun questWindow(c: Canvas, r: RectF, q: JSONObject, npc: String, now: Long) {
        val stage = q.optString("stage")
        val id = q.optInt("id")
        val act = q.optJSONObject("act")
        val inner = UiKit.windowGround(c, r)
        val strip = UiKit.strip(c, inner)
        qStrip = RectF(strip)
        val paper = page(c, inner, strip.top - 6f)
        val ink = UiKit.inkPaint(25f)
        val dim = UiKit.inkPaint(22f).apply { color = Theme.parchmentInkDim }

        // ---- the left of the page: what is read. It starts under the ring and scrolls on its own.
        val lx = inner.left + 44f; val lw = 640f
        viewA = RectF(paper.left, paper.top, lx + lw + 24f, paper.bottom - 8f)
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - (viewA.bottom - (r.top + UiKit.WINDOW_UNDER_RING))))
        c.save(); c.clipRect(viewA)
        var y = r.top + UiKit.WINDOW_UNDER_RING - scrollA
        val y0 = y
        val title = layout(q.optString("title", "Quest"), UiKit.inkPaint(50f, heading = true), lw.toInt(), 0f)
        y = drawLayout(c, title, lx, y) + 10f
        val body = prose(q.optString("text", ""))
        if (body.isNotEmpty()) y = drawLayout(c, layout(body, ink, lw.toInt()), lx, y) + 20f
        val obj = prose(q.optString("objectives", ""))
        if (obj.isNotEmpty()) {
            c.drawText(Tr.t("Quest Objectives"), lx, y + 32f, UiKit.inkPaint(36f, heading = true)); y += 48f
            y = drawLayout(c, layout(obj, ink, lw.toInt()), lx, y) + 14f
        }
        contentA = y - y0 + 16f
        c.restore()

        // ---- the right of the page: what it takes and what it gives, in the game's words and order
        val rx = lx + lw + 50f; val rw = inner.right - 34f - rx
        viewB = RectF(rx - 12f, paper.top, paper.right, paper.bottom - 8f)
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - viewB.height()))
        c.save(); c.clipRect(viewB)
        var ry = inner.top + 34f - scrollB
        val ry0 = ry
        fun plate(o: JSONObject, hit: String?, sel: Boolean, idOf: String?) {
            val row = RectF(rx, ry, rx + rw, ry + 116f)
            val usable = !o.has("usable") || o.optBoolean("usable", true)
            UiKit.itemPlate(c, row, itemIcon(o), o.optString("name", "Item"), Theme.quality(o.optInt("q", 1)),
                o.optInt("n", 1), selected = sel, unusable = !usable)
            // the PICKED reward keeps its own gold mark, with no glyph (UI Art, b10 review: the A lives on Complete Quest
            // only once a reward is picked); the controller's cursor is the gold box; an A on the cursor's row only
            // while nothing is picked yet (A there picks it)
            // the picked reward: the game's own QuestInfoItemHighlight (art-kit 529ab73); the cursor stays the gold bar
            // wherever it is, over the outline on the picked one (UI Art's b11 re-shoot)
            val picked = sel && stage == "complete"
            if (picked) UiKit.rewardPicked(c, row)
            if (idOf != null && cur == idOf) {
                if (stage == "complete" && selected != null) UiKit.focus(c, row, onPaper = true)
                else UiKit.paperGold(c, row, look = PAPER_GOLD, glyph = "rev_a")
            }
            if (hit != null) {
                val clip = RectF(row.left, max(row.top, viewB.top), row.right, min(row.bottom, viewB.bottom))
                if (clip.height() > 0f) hits.add(clip to hit)
            }
            ry += 124f
        }
        if (stage == "progress") {
            val req = arr(q, "required")
            val cost = q.optLong("money", 0)
            if (req.isNotEmpty() || cost > 0) {
                c.drawText(Tr.t("Required"), rx, ry + 32f, UiKit.inkPaint(36f, heading = true)); ry += 50f
                for (o in req) plate(o, null, false, null)
                if (cost > 0) { UiKit.money(c, cost, rx, ry + 18f, 28f, Theme.parchmentInk, shadow = false); ry += 46f }
            }
            if (!q.optBoolean("completable", true))
                ry = drawLayout(c, layout("You do not have everything yet.", ink, rw.toInt()), rx, ry + 6f) + 10f
        } else {
            val rew = q.optJSONObject("rewards")
            val choices = arr(rew, "choices"); val items = arr(rew, "items")
            val coin = rew?.optLong("money", 0) ?: 0
            val xp = rew?.optInt("xp", 0) ?: 0
            if (choices.isNotEmpty() || items.isNotEmpty() || coin > 0 || xp > 0) {
                c.drawText(Tr.t("Rewards"), rx, ry + 32f, UiKit.inkPaint(36f, heading = true)); ry += 50f
            }
            if (choices.isNotEmpty()) {
                val pick = stage == "complete" && choices.size > 1
                val words = when {
                    pick -> "Choose one of these rewards:"
                    choices.size > 1 -> "You will be able to choose one of these rewards:"
                    else -> "You will receive:"
                }
                ry = drawLayout(c, layout(words, dim, rw.toInt(), 2f), rx, ry) + 8f
                for (ch in choices) {
                    val cmd = "reward $id ${ch.optInt("i")}"
                    plate(ch, if (pick) "sel:$cmd" else null, stage == "complete" && selected == cmd, cmd)
                }
                ry += 8f
            }
            if (items.isNotEmpty()) {
                c.drawText(Tr.t(if (choices.isNotEmpty()) "You will also receive:" else "You will receive:"), rx, ry + 20f, dim); ry += 36f
                for (o in items) plate(o, null, false, null)
            }
            if (xp > 0 || coin > 0) {
                if (xp > 0) {
                    c.drawText(Tr.t("Experience:"), rx, ry + 32f, UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim })
                    c.drawText(Tr.t(xp.toString()), rx + 140f, ry + 34f, UiKit.numberPaint(28f, Theme.parchmentInk, false))
                }
                if (coin > 0) UiKit.money(c, coin, inner.right - 40f, ry + 26f, 28f, Theme.parchmentInk, fromRight = true, shadow = false)
                ry += 50f
            }
        }
        contentB = ry - ry0 + 16f
        c.restore()

        // ---- the strip, as the game's own quest window has it (user, 2026-09-28: "like how the wow UI has it
        // for everything"): the answer that goes on in the bottom LEFT corner, Decline in the bottom RIGHT one
        val bt = strip.top + 13f
        val go = RectF(inner.left + 8f, bt, inner.left + 368f, bt + 111f)
        val other = RectF(inner.right - 8f - 340f, bt, inner.right - 8f, bt + 111f)
        val block = blocked(now)
        fun fixed(rc: RectF, label: String, cmd: String, slot: Int, enabled: Boolean, why: String,
                  glyph: String?, idOf: String) {
            val on = enabled && slot >= 0
            val hit = when {
                !on -> "why:" + (if (enabled) "The game gave this no tap cell" else why)
                else -> "act:$cmd|$slot"
            }
            // at an offer the two glyphs say it all, so nothing is framed there
            stripButton(c, rc, label, hit, on && (block == null || pendingCmd == cmd), pendingCmd == cmd, glyph,
                if (stage == "detail") null else idOf, always = stage == "detail")
        }
        var left = go.right + 24f
        var right = inner.right - 24f
        when (stage) {
            "detail" -> {
                fixed(other, "Decline", "decline $id", act?.let { slotOf(it, "decline") } ?: -1, true, "", "rev_b", "decline $id")
                fixed(go, "Accept", "accept $id", act?.let { slotOf(it, "accept") } ?: -1, true, "", "rev_a", "accept $id")
                right = other.left - 24f
            }
            // Continue is never the gold focus either, just the A glyph (user, 2026-09-30: "The continue button before
            // completing quest still highlights")
            "progress" -> fixed(go, "Continue", "continue $id", act?.let { slotOf(it, "continue") } ?: -1,
                q.optBoolean("completable", true), "You do not have everything yet", "rev_a", "")
            "complete" -> {
                val choices = arr(q.optJSONObject("rewards"), "choices")
                if (choices.size == 1 && selected == null) selected = "reward $id ${choices[0].optInt("i")}"
                // Complete is never the gold focus (user, 2026-09-30: "highlighting the complete quest button is ugly
                // ... after selecting it then the quest complete button should only have the A glyph"): the A glyph
                // says A completes now: no reward to choose, or the cursor on the reward picked
                if (choices.isEmpty()) fixed(go, "Complete Quest", "reward $id", act?.let { slotOf(it, "reward") } ?: -1, true, "",
                    "rev_a", "")
                else {
                    val e = entries().firstOrNull { it.cmd == selected }
                    goCmd = e; goWhy = "Choose a reward first"
                    stripButton(c, go, "Complete Quest", "go", e != null && (block == null || pendingCmd == e.cmd),
                        e != null && pendingCmd == e.cmd, "rev_a".takeIf { e != null && cur == selected })
                }
            }
        }
        // READ ALOUD (Y; [SpokenAloud]): the right end of the strip's free middle, only while Spoken has this page
        val aloud = SpokenAloud.state(q)
        val aloudSlot = act?.let { slotOf(it, SpokenAloud.PAGE) } ?: -1
        if (aloud != SpokenAloud.State.NONE && aloudSlot >= 0) {
            val rc = RectF(right - ALOUD_W, bt + 8f, right, bt + 103f)
            val hit = "act:${SpokenAloud.PAGE}|$aloudSlot"
            val busy = pendingCmd == SpokenAloud.PAGE
            val on = block == null || busy
            SpokenAloud.button(c, rc, aloud == SpokenAloud.State.READING, state(on, hit, busy),
                "rev_y".takeIf { stage == "detail" || cur != null }, waiting = wait.isWaiting(hit))
            if (on) glyphHits["rev_y"] = hit
            ownPress.add(hit)
            hits.add(rc to hit)
            right = rc.left - 16f
        }
        resultLine(c, left, right, strip.centerY() + 2f, now)
        // ---- THE TOOLTIP of the highlighted / selected reward (user, 2026-09-30: "on quest rewards, I need a
        // tooltip to see what my reward choices actually are"), over the NPC's words (UI Art's placement)
        (cur ?: selected)?.let { k ->
            val t = tipFor(k) ?: return@let
            val o = rewardOf(q, k, t.optString("key"))
            drawTip(c, lx - 10f, inner.top + 150f, 560f, o?.optString("name", "Item") ?: "Item", o?.optInt("q", 1) ?: 1, t,
                    inner.top + 140f, inner.bottom - 12f, lx - 10f + 560f + 12f)
        }
        // a quest OFFER has no X: Decline (B) is its close (user, 2026-09-30: "the decline button is enough")
        UiKit.windowFrame(c, r, npc, UiKit.tex("portrait_quest"), closeDown = pressed == "x", closeB = closeB(), close = stage != "detail")
    }

    // ---- the TRAINER (UI Art's TRAINER_SPEC.md, the user's "Yes, build it", 2026-09-30): the game's ClassTrainerFrame
    // (camelot): the next rank first, the game's groups across both columns (they fold), services two to a line,
    // the Settings menu (the game's filters), A Train, Y Spellbook (the user: "Y opens the Spellbook room; B comes back").

    private var trFolds: Set<Int> = emptySet()
    private var trMenu = false

    private class TRow(val id: String, val y: Float, val x: Float, val w: Float, val o: JSONObject, val head: Boolean)

    private fun trainerWindow(c: Canvas, r: RectF, t: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val block = blocked(now)
        val act = t.optJSONObject("act")
        val purse = t.optLong("money", 0)
        // i142: a PET trainer's costs are the pet's training points (the doc's tp), not money
        val petTr = t.optBoolean("pet")
        val tp = if (t.has("tp")) t.optLong("tp", 0) else -1L
        val ty = r.top + 94f; val th = 108f
        // a profession trainer: its rank bar
        val maxRank = t.optInt("maxRank", 0)
        if (maxRank > 0) {
            val rk = t.optInt("rank", 0)
            UiKit.skillBar(c, RectF(186f, ty + 30f, 546f, ty + 78f), rk.toFloat() / maxRank, "$rk/$maxRank")
        }
        // the Settings drop-down, on SELECT (the user, 2026-10-09: Start opens the pause wheel from every room and pop-up)
        val dd = RectF(inner.right - 290f, ty + 8f, inner.right - 6f, ty + 100f)
        UiKit.dropDown(c, dd, "Settings", open = trMenu)
        UiKit.pad(c, "rev_minus", dd.left - 34f, dd.centerY(), 50f)
        act?.let { slotOf(it, "menu") }?.let { if (it >= 0) hits.add(dd to "act:trmenu|$it") }
        val lp = Paint().apply { color = Color.rgb(96, 80, 50) }
        c.drawRect(RectF(inner.left - 6f, ty + th, inner.right + 6f, ty + th + 2f), lp)

        // ---- the list: built as the addon's controller lines (addon i37), so the cursor and the rows agree
        val ly0 = ty + th + 8f; val ly1 = inner.bottom - UiKit.STRIP - 4f
        val lw = inner.width() - 50f
        val cw = (lw - 14f) / 2f
        viewA = RectF(inner.left - 6f, ly0, inner.right + 6f, ly1)
        val services = arr(t, "services")
        val step = t.optInt("step", -1)
        val rows = ArrayList<TRow>()
        var y = 4f
        if (step > 0) services.firstOrNull { it.optInt("i") == step && it.optString("cat") != "header" }?.let {
            rows.add(TRow(trCmd(it), y, 0f, lw, it, false)); y += 132f
        }
        var col = 0; var folded = false
        for (sv in services) {
            if (sv.optString("cat") == "header") {
                if (col == 1) { y += 132f; col = 0 }
                val i = sv.optInt("i")
                folded = i in trFolds
                rows.add(TRow("trhead $i", y, 0f, lw, sv, true)); y += 72f
                continue
            }
            if (sv.optInt("i") == step || folded) continue
            rows.add(TRow(trCmd(sv), y, col * (cw + 14f), cw, sv, false))
            if (col == 1) { y += 132f; col = 0 } else col = 1
        }
        if (col == 1) y += 132f
        contentA = y + 8f
        val vh = ly1 - ly0
        rows.firstOrNull { it.id == cur }?.let { rw ->
            val bottom = rw.y + if (rw.head) 62f else 124f
            if (rw.y < scrollA) scrollA = rw.y
            if (bottom > scrollA + vh) scrollA = bottom - vh
        }
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - vh))
        val level = t.optInt("level", 0)
        fun rectOf(rw: TRow) = RectF(inner.left + 4f + rw.x, ly0 + rw.y - scrollA,
                                     inner.left + 4f + rw.x + rw.w, ly0 + rw.y - scrollA + if (rw.head) 62f else 124f)
        c.save(); c.clipRect(viewA)
        if (rows.isEmpty()) c.drawText(Tr.t("This trainer has nothing to teach you."), inner.left + 24f, ly0 + 56f, UiKit.bodyPaint(27f, Theme.dim))
        for (rw in rows) {
            val rr = rectOf(rw)
            if (rr.bottom < ly0 || rr.top > ly1) continue
            val o = rw.o
            val clip = RectF(rr.left, max(rr.top, ly0), rr.right, min(rr.bottom, ly1))
            if (rw.head) {
                UiKit.recipeHeader(c, rr, o.optString("name", ""), o.optInt("i") in trFolds)
                val sl = o.optInt("slot", -1)
                if (sl >= 0 && clip.height() > 0f) hits.add(clip to "act:trhead ${o.optInt("i")}|$sl")
            } else {
                val cat = o.optString("cat")
                val cost = o.optLong("cost", 0)
                val needs = ArrayList<UiKit.Need>()
                val lvl = o.optInt("lvl", 0)
                // met: the player's level when known; without it, a learnable ("available") row meets every need
                if (lvl > 1) needs.add(UiKit.Need("Level ", "$lvl", met = if (level > 0) level >= lvl else cat != "unavailable"))
                if (petTr && cost > 0) needs.add(UiKit.Need("Training points ", "$cost", met = tp < 0 || cost <= tp))
                str(o, "skill")?.let { needs.add(UiKit.Need("$it (", "${o.optInt("rank")}", ")", met = o.optBoolean("skillOk", true))) }
                o.optJSONArray("abil")?.let { a ->
                    for (n in 0 until a.length()) a.optJSONObject(n)?.let { needs.add(UiKit.Need("", it.optString("n"), met = it.optBoolean("ok", true))) }
                }
                UiKit.servicePlate(c, rr, Icons.get(o.optInt("icon", 0).takeIf { it > 0 }), o.optString("name", ""),
                    str(o, "sub")?.takeIf { it.isNotBlank() }, needs, known = cat == "used", cost = if (petTr) 0L else cost,
                    affordable = if (petTr) true else cost <= purse, unavailable = cat == "unavailable")
                if (clip.height() > 0f) hits.add(clip to "sel:${rw.id}")
            }
            if (cur == rw.id || (cur == null && selected == rw.id)) UiKit.focus(c, rr)
        }
        c.restore()
        UiKit.scrollBar(c, RectF(inner.right - 40f, ly0, inner.right - 2f, ly1),
            if (contentA > 0f) scrollA / contentA else 0f,
            if (contentA > 0f) min(1f, (scrollA + vh) / contentA) else 1f)

        // ---- the tooltip: the spell's own words, two thirds wide on the other half, level with the row
        val shownCmd = cur ?: selected
        rows.firstOrNull { it.id == shownCmd && !it.head }?.let { rw ->
            tipFor(shownCmd)?.let { tp ->
                val tw = cw * 2f / 3f
                val inLeft = rw.x == 0f
                val otherLeft = inner.left + 4f + if (inLeft) cw + 14f else 0f
                val tx = if (inLeft) otherLeft else otherLeft + cw - tw
                val rowTop = ly0 + rw.y - scrollA
                drawTip(c, tx, rowTop.coerceIn(ly0, max(ly0, ly1 - TIP_MIN_ROOM)), tw, rw.o.optString("name", ""), 1, tp, ly0, ly1, tx)
            }
        }

        // ---- the strip: your money; A Train; Y Spellbook
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        val e = entries().firstOrNull { it.cmd == shownCmd }
        if (petTr) {
            c.drawText(Tr.t("Training points"), inner.left + 24f, cy - 14f, UiKit.bodyPaint(22f, Theme.dim))
            c.drawText(if (tp >= 0) "$tp" else "?", inner.left + 24f, cy + 26f, UiKit.bodyPaint(30f, Theme.gold))
        } else {
            c.drawText(Tr.t("Your money"), inner.left + 24f, cy - 14f, UiKit.bodyPaint(22f, Theme.dim))
            UiKit.money(c, purse, inner.left + 24f, cy + 20f, 30f)
        }
        val cat = e?.o?.optString("cat")
        val ecost = e?.o?.optLong("cost", 0) ?: 0L
        val trainable = e != null && cat == "available" && (if (petTr) tp < 0 || ecost <= tp else ecost <= purse) && e.slot >= 0
        if (trainable) goCmd = e else goWhy = when {
            e == null -> "Choose a skill first"
            cat == "used" -> "Already known"
            cat == "unavailable" -> "Not yet: see what it requires"
            e.slot < 0 -> "The game gave this no tap cell"
            petTr -> "Not enough training points"
            else -> "Not enough money"
        }
        stripButton(c, RectF(bx - 250f, cy - 55f, bx, cy + 56f), "Train", "go",
            trainable && (block == null || pendingCmd == e?.cmd), pendingCmd == e?.cmd,
            glyph = "rev_a".takeIf { cur != null }, id = "go")
        // a profession trainer: no Spellbook and nothing on Y (the user, 2026-09-30); a class trainer keeps it
        // (addon i49 `prof`: holds without the skill too; the user's Blacksmith visit had no rank bar)
        val profTrainer = t.optBoolean("prof") || maxRank > 0
        if (!profTrainer) {
            val hl = UiKit.hints(c, bx - 270f, cy, "rev_y" to "Spellbook")
            act?.let { slotOf(it, "spell") }?.let { if (it >= 0) hits.add(RectF(hl, cy - 44f, bx - 262f, cy + 44f) to "act:trspell|$it") }
        }

        // ---- the Settings menu (the game's, flattened): the three filters and Categorize
        if (trMenu) {
            val f = t.optJSONObject("filters")
            val rowsM = listOf(
                Triple("available", "Available", Color.rgb(32, 255, 32)),
                Triple("unavailable", "Unavailable", Color.rgb(255, 32, 32)),
                Triple("used", "Already Known", Color.rgb(160, 160, 160)))
            val mh = 60f + rowsM.size * 64f + 18f + 64f + 16f
            val m = UiKit.menu(c, RectF(dd.right - 440f, dd.bottom + 4f, dd.right, dd.bottom + 4f + mh), solid = true)
            c.drawText(Tr.t("Filters"), m.left + 28f, m.top + 42f, UiKit.bodyPaint(24f, Theme.gold))
            var my = m.top + 60f
            for ((k, label, colour) in rowsM) {
                val row = RectF(m.left + 6f, my, m.right - 6f, my + 64f)
                UiKit.menuRow(c, row, "      $label", cur == "trf $k", colour, size = 28f)
                UiKit.check(c, row.left + 44f, row.centerY(), 40f, f?.optBoolean(k) == true)
                act?.let { slotOf(it, k) }?.let { if (it >= 0) hits.add(row to "act:trf $k|$it") }
                my += 64f
            }
            UiKit.divider(c, m.left + 20f, my + 8f, m.right - 20f, my + 8f)
            my += 18f
            val row = RectF(m.left + 6f, my, m.right - 6f, my + 64f)
            UiKit.menuRow(c, row, "      Categorize", cur == "trf categorize", Theme.text, size = 28f)
            UiKit.check(c, row.left + 44f, row.centerY(), 40f, t.optBoolean("categorize"))
            act?.let { slotOf(it, "categorize") }?.let { if (it >= 0) hits.add(row to "act:trf categorize|$it") }
        }

        // the ring: a class trainer = the player's class; a profession trainer = its profession
        val ring = if (t.optBoolean("prof") || maxRank > 0) UiKit.tex("mm_prof_" + (str(t, "skillName") ?: str(t, "line") ?: "").lowercase().replace(" ", ""))
                   else UiKit.tex("classicon_" + (str(t, "class") ?: "").lowercase())
        UiKit.windowFrame(c, r, t.optJSONObject("npc")?.optString("name", "") ?: "Trainer", ring, Theme.gold,
            closeDown = pressed == "x", closeB = closeB())
    }

    // ---- the STABLE (UI Art's STABLE_SPEC.md, the user's "Yes, build it", 2026-09-30): the game's PetStableFrame (camelot):
    // the chosen pet on its stage, the slots (Current Pet + Stabled Pets), A picks / swaps, X Purchase = the game's box.

    private var stInHand = -1
    private var stBox = false
    private var stShown: JSONObject? = null       // the pet on the stage: an empty slot keeps the last one (as the game)
    private var petDrag = -1
    private var petDragX = 0f; private var petDragY = 0f

    /** a drag from slot [from] onto slot [to]: the addon's two pet cells, picked then put (ONE game action, SetPetSlot) */
    private fun petMove(from: Int, to: Int) {
        val d = doc ?: return
        if (dryRun) { note("Preview: move $from to $to", true); return }
        blocked(System.currentTimeMillis())?.let { note(it, false); return }
        val pets = arr(d.optJSONObject("stable"), "pets")
        val a = pets.firstOrNull { it.optInt("i") == from }?.optInt("slot", -1) ?: -1
        val b = pets.firstOrNull { it.optInt("i") == to }?.optInt("slot", -1) ?: -1
        if (a < 0 || b < 0) { note("The game gave this no tap cell", false); return }
        val pad = d.optJSONObject("pad")
        TapBridge.tap(context, pad, "ibuy", a) { why -> post { note(why, false) } }
        TapBridge.tap(context, pad, "ibuy", b) { why -> post { note(why, false) } }
        lastTapAt = System.currentTimeMillis()
    }

    // ---- THE GUILD CHARTER (the user, 2026-10-09: "Yes, next"; add-on i108 + Dialogs d18): the game's PetitionFrame, as its own
    // window shows it: the charter, the guild master, the signatures up to the minimum ("Not yet signed" after them), the
    // instructions. Its OWN buttons in the strip (Sign; or Request Signature + Rename for the one who bought it), each pressed by
    // a secure click: a tap on its cell, A on the one under the cursor. The game's confirm / rename boxes are its own. B / X: Close.
    /**
     * QUESTTRAIL'S SETUP ASSISTANT, MIRRORED (1.0.9; the user: "Shared trail has a UI pop-up right when the game starts ... remake it on
     * the bottom screen like other UI", all 12 steps in full). The add-on reads QuestTrail's own window (QuestTrailSetup, or the Shared
     * Trail intro QuestTrailSharedIntro) and every control on the step's page, generically: [items] in the game's reading order, each
     * { k: head | check | slider | color | drop | num | button | edit | text, t: its label, row: the game's line it sits on, its value,
     * en: usable, slot: its cell }. A touch or the controller's A presses QuestTrail's OWN widget (the add-on :Click()s it or sets its
     * slider), so QuestTrail writes its own settings. The strip: Reset, the step's arrows and number, Finish on the last, and "On the
     * top screen" (its window back, for anything this cannot do here).
     */
    /** Add-ons > "QuestTrail settings" (test51): the add-on's cell opens QuestTrail's own pages (Interact i123); false = no cell yet */
    fun openAddonSettings(id: String): Boolean {
        if (id != "questtrail") return false
        val d = doc ?: return false
        val cell = d.optJSONObject("questtrail")?.optInt("open", -1) ?: -1
        if (cell < 0 || dryRun) return false
        return TapBridge.tap(context, d.optJSONObject("pad"), "iact", cell) { why -> post { note(why, false) } }
    }

    private var qtFlashId: String? = null
    private var qtFlashAt = 0L
    private fun qtWindow(c: Canvas, r: RectF, q: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val act = q.optJSONObject("act")
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        fun hitOf(cmd: String, cell: Int) = if (cell >= 0) "act:$cmd|$cell" else "why:The game gave this no tap cell"
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val x0 = inner.left + 24f; val x1 = inner.right - 24f
        var y = r.top + UiKit.WINDOW_UNDER_RING
        // the step's title and its words
        c.drawText(Tr.t(q.optString("title", "")), (x0 + x1) / 2f, y + 44f, UiKit.bodyPaint(40f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
        y += 66f
        val about = q.optString("about", "")
        if (about.isNotEmpty()) {
            val lay = layout(about, UiKit.bodyPaint(24f, Theme.text), (x1 - x0).toInt(), 4f)
            drawLayout(c, lay, x0, y); y += lay.height + 14f
        }
        pFill.color = Color.rgb(96, 80, 50); c.drawRect(x0, y, x1, y + 2f, pFill); y += 10f
        // ---- "QuestTrail settings" (test51): its steps' titles down the left, the step's page to their right
        val cats = arr(q, "cats")
        var pageLeft = inner.left + 4f
        if (q.optBoolean("browse") && cats.isNotEmpty()) {
            val cw = 300f
            val col = RectF(inner.left + 4f, y, inner.left + 4f + cw, strip.top - 8f)
            UiKit.ahPanel(c, col, "ah_bg_categories")
            val rh = min(66f, (col.height() - 12f) / cats.size)
            for ((k, ct) in cats.withIndex()) {
                val rr = RectF(col.left + 8f, col.top + 6f + k * rh, col.right - 8f, col.top + 6f + k * rh + rh - 6f)
                UiKit.ahNav(c, rr, ct.optString("t"), 0, ct.optInt("i") == q.optInt("i"))
                hits.add(rr to hitOf("qtcat ${ct.optInt("i")}", slotOf(ct)))
                if (cur == "qtcat ${ct.optInt("i")}") {
                    UiKit.focus(c, rr)
                    val gs = 40f
                    UiKit.pad(c, UiKit.okGlyph(), rr.left - 0.35f * gs + gs / 2f, rr.top - 0.35f * gs + gs / 2f, gs)
                }
            }
            pageLeft = col.right + 12f
        }
        // ---- the page's controls, scrolled to keep the cursor's in view
        val items = arr(q, "items")
        val view = RectF(pageLeft, y, inner.right - 4f, strip.top - 8f)
        // rows: the items the game draws on one line go side by side (its mode buttons, its check rows)
        val rows = ArrayList<MutableList<JSONObject>>()
        for (it in items) { val rw = it.optInt("row", -1); if (rows.isNotEmpty() && rw >= 0 && rows.last().first().optInt("row", -2) == rw) rows.last().add(it) else rows.add(mutableListOf(it)) }
        fun hOf(row: List<JSONObject>): Float = when (row.first().optString("k")) {
            "head" -> 58f; "text" -> 24f + 30f * ((row.first().optString("t").length / 70) + 1); "slider", "num" -> 76f; "drop" -> 74f; "edit" -> 74f
            "button" -> 84f; else -> 64f }
        var content = 0f
        val tops = rows.map { rw -> content.also { content += hOf(rw) } }
        val curRow = rows.indexOfFirst { rw -> rw.any { "qt ${it.optString("id")}" == cur } }
        if (curRow >= 0) {
            val t = tops[curRow]; val b = t + hOf(rows[curRow])
            if (t < scrollA) scrollA = t else if (b > scrollA + view.height()) scrollA = b - view.height()
        }
        viewA = view; contentA = content
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))
        c.save(); c.clipRect(view)
        for ((ri, rw) in rows.withIndex()) {
            val top = view.top + tops[ri] - scrollA
            val h = hOf(rw)
            if (top + h < view.top || top > view.bottom) continue
            val px0 = max(x0, view.left + 16f)
            val w = (x1 - px0 - (rw.size - 1) * 16f) / rw.size
            for ((k, it) in rw.withIndex()) {
                val bx = px0 + k * (w + 16f)
                val box = RectF(bx, top, bx + w, top + h - 8f)
                val id = "qt ${it.optString("id")}"
                val en = it.optBoolean("en", true)
                val sl = slotOf(it)
                val lp = UiKit.bodyPaint(26f, if (en) Theme.text else Theme.dim)
                val ty = box.centerY() - (lp.ascent() + lp.descent()) / 2f
                var focusBox = box
                when (it.optString("k")) {
                    "head" -> {
                        c.drawText(Tr.t(it.optString("t")), box.left + 4f, box.top + 38f, UiKit.bodyPaint(30f, Theme.gold))
                        if (it.has("on")) {
                            val on = it.optBoolean("on")
                            UiKit.check(c, box.right - 30f, box.top + 26f, 50f, on)
                            c.drawText(Tr.t(if (on) "On" else "Off"), box.right - 64f, box.top + 36f, UiKit.bodyPaint(22f, Theme.dim).apply { textAlign = Paint.Align.RIGHT })
                            focusBox = RectF(box.right - 130f, box.top, box.right, box.top + 54f)
                            hits.add(focusBox to hitOf("qt ${it.optString("id")}", sl))
                        } else focusBox = RectF()
                        pFill.color = Color.argb(90, 96, 80, 50); c.drawRect(box.left, box.top + 50f, box.right, box.top + 52f, pFill)
                    }
                    "check" -> {
                        UiKit.check(c, box.left + 28f, box.centerY(), 50f, it.optBoolean("on"), enabled = en)
                        c.drawText(Tr.t(fit(lp, it.optString("t"), box.width() - 70f)), box.left + 66f, ty, lp)
                        hits.add(box to if (en) hitOf("qt ${it.optString("id")}", sl) else "why:Turn its group on first")
                    }
                    "slider", "num" -> {
                        c.drawText(Tr.t(fit(lp, it.optString("t"), box.width() * 0.42f)), box.left + 4f, ty, lp)
                        val lo = it.optDouble("min", 0.0); val hi = it.optDouble("max", 1.0); val v = it.optDouble("v", lo)
                        val sx0 = box.left + box.width() * 0.46f; val sx1 = box.right - 8f
                        val bm = RectF(sx0, box.centerY() - 30f, sx0 + 60f, box.centerY() + 30f)
                        val bp = RectF(sx1 - 60f, box.centerY() - 30f, sx1, box.centerY() + 30f)
                        UiKit.square(c, "minus", bm.centerX(), bm.centerY(), 60f, if (en && v > lo) UiKit.Button.UP else UiKit.Button.DISABLED)
                        UiKit.square(c, "plus", bp.centerX(), bp.centerY(), 60f, if (en && v < hi) UiKit.Button.UP else UiKit.Button.DISABLED)
                        val tr = RectF(bm.right + 16f, box.centerY() - 9f, bp.left - 16f, box.centerY() + 9f)
                        pFill.color = Color.argb(200, 20, 16, 12); c.drawRoundRect(tr, 9f, 9f, pFill)
                        val k2 = if (hi > lo) ((v - lo) / (hi - lo)).toFloat().coerceIn(0f, 1f) else 0f
                        pFill.color = if (en) Theme.gold else Theme.dim
                        c.drawRoundRect(RectF(tr.left, tr.top, tr.left + tr.width() * k2, tr.bottom), 9f, 9f, pFill)
                        c.drawText(Tr.t(it.optString("txt", v.toString())), tr.centerX(), tr.top - 8f, UiKit.numberPaint(24f, if (en) Color.WHITE else Theme.dim).apply { textAlign = Paint.Align.CENTER })
                        val cm = slotOf(it, "minus"); val cp = slotOf(it, "plus")
                        if (en) { hits.add(bm to hitOf("qt ${it.optString("id")} -", cm)); hits.add(bp to hitOf("qt ${it.optString("id")} +", cp)) }
                    }
                    "color" -> {
                        c.drawText(Tr.t(fit(lp, it.optString("t"), box.width() * 0.5f)), box.left + 4f, ty, lp)
                        val rgb = it.optJSONArray("rgb")
                        val sw = RectF(box.left + box.width() * 0.52f, box.centerY() - 18f, box.left + box.width() * 0.52f + 90f, box.centerY() + 18f)
                        pFill.color = Color.BLACK; c.drawRect(RectF(sw.left - 2f, sw.top - 2f, sw.right + 2f, sw.bottom + 2f), pFill)
                        pFill.color = if (rgb != null) Color.rgb((rgb.optDouble(0) * 255).toInt(), (rgb.optDouble(1) * 255).toInt(), (rgb.optDouble(2) * 255).toInt()) else Color.GRAY
                        c.drawRect(sw, pFill)
                        c.drawText(Tr.t("Colours: on the top screen"), sw.right + 20f, ty, UiKit.bodyPaint(21f, Theme.dim))
                        hits.add(box to "why:Colours are chosen on the top screen (On the top screen, below)")
                    }
                    "drop" -> {
                        c.drawText(Tr.t(fit(lp, it.optString("t"), box.width() * 0.42f)), box.left + 4f, ty, lp)
                        val dd = RectF(box.left + box.width() * 0.46f, box.centerY() - 30f, box.right - 8f, box.centerY() + 30f)
                        UiKit.choice(c, dd, fit(UiKit.bodyPaint(24f, Color.WHITE), it.optString("v") + "  v", dd.width() - 30f), false, en, textSize = 24f)
                        focusBox = dd
                        if (en) hits.add(dd to hitOf("qt ${it.optString("id")}", sl))
                    }
                    "edit" -> {
                        c.drawText(Tr.t(fit(lp, it.optString("t"), box.width() * 0.5f)), box.left + 4f, ty, lp)
                        val eb = RectF(box.left + box.width() * 0.52f, box.centerY() - 28f, box.right - 8f, box.centerY() + 28f)
                        formBox(c, eb, it.optString("v"), "", "qt ${it.optString("id")}", if (en) sl else -1, "qt${it.optString("id")}", size = 24f, digits = true)
                        focusBox = RectF()
                    }
                    "button" -> {
                        val bb = RectF(box.left, box.top + 6f, box.right, box.bottom - 6f)
                        UiKit.choice(c, bb, fit(UiKit.bodyPaint(25f, Color.WHITE), it.optString("t"), bb.width() - 30f), it.optBoolean("on"), en, textSize = 25f)
                        // the chosen one PLAINLY (test50): a gold rim and a soft glow round it
                        if (it.optBoolean("on")) {
                            val sw0 = pStroke.strokeWidth; val sc0 = pStroke.color
                            pStroke.color = Theme.gold; pStroke.strokeWidth = 4f
                            c.drawRoundRect(RectF(bb.left - 3f, bb.top - 3f, bb.right + 3f, bb.bottom + 3f), 10f, 10f, pStroke)
                            pStroke.strokeWidth = sw0; pStroke.color = sc0
                            pFill.color = Color.argb(46, Color.red(Theme.gold), Color.green(Theme.gold), Color.blue(Theme.gold))
                            c.drawRoundRect(RectF(bb.left - 8f, bb.top - 8f, bb.right + 8f, bb.bottom + 8f), 14f, 14f, pFill)
                        }
                        val ft = fxClock() - qtFlashAt
                        if (qtFlashId == it.optString("id") && ft in 0 until 700L) {
                            pFill.color = Color.argb((200 * (1f - ft / 700f)).toInt(), 255, 220, 120)
                            c.drawRoundRect(bb, 10f, 10f, pFill); postInvalidateOnAnimation()
                        }
                        focusBox = bb
                        if (en) hits.add(bb to hitOf("qt ${it.optString("id")}", sl))
                    }
                    else -> {   // text
                        val lay = layout(it.optString("t"), UiKit.bodyPaint(23f, Theme.dim), box.width().toInt(), 3f)
                        drawLayout(c, lay, box.left + 4f, box.top + 4f)
                        focusBox = RectF()
                    }
                }
                if (cur == id && !focusBox.isEmpty) {
                    UiKit.focus(c, focusBox)
                    val gs = 40f                       // the cursor's A, as Settings' cursor wears it (test50: "A on the cursor")
                    UiKit.pad(c, UiKit.okGlyph(), focusBox.left - 0.35f * gs + gs / 2f, focusBox.top - 0.35f * gs + gs / 2f, gs)
                }
            }
        }
        c.restore()
        if (contentA > view.height() + 2f) UiKit.scrollBar(c, RectF(inner.right - 14f, view.top, inner.right - 2f, view.bottom),
            scrollA / contentA, min(1f, (scrollA + view.height()) / contentA))
        // ---- the strip: Reset; the step's arrows and number; Finish on the last; its window back on the top screen
        // test50 (the user: "The arrows left and right are stupid, I need a next and back button to make it clear"): labelled game
        // buttons, Back (B, and LB) and Next (RB; Finish on the last step), the step's number between them
        val bh = strip.height() - 30f
        if (q.optBoolean("reset")) {
            val rb = RectF(strip.left + 8f, cy - bh / 2f, strip.left + 8f + 190f, cy + bh / 2f)
            stripButton(c, rb, "Reset", hitOf("qtreset", col("reset")), true, false, null, id = "qtreset")
        }
        val n = q.optInt("n", 0); val i = q.optInt("i", 0)
        val setup = q.optString("kind") == "setup"
        val mid = strip.centerX() - 40f
        val bw = 230f
        if (setup) {
            val canB = q.optBoolean("back")
            stripButton(c, RectF(mid - 60f - bw, cy - bh / 2f, mid - 60f, cy + bh / 2f), "Back", if (canB) hitOf("qtgo back", col("back"))
                else "why:This is the first step", canB, false, UiKit.backGlyph(), id = "qtgo back")
            c.drawText(Tr.t("$i / $n"), mid, cy + 11f, UiKit.numberPaint(28f, Color.WHITE).apply { textAlign = Paint.Align.CENTER })
        }
        val nx = if (setup) RectF(mid + 60f, cy - bh / 2f, mid + 60f + bw, cy + bh / 2f) else RectF(mid - bw / 2f, cy - bh / 2f, mid + bw / 2f, cy + bh / 2f)
        if (q.optBoolean("finish")) {
            stripButton(c, nx, q.optString("finishWord", "Finish"), hitOf("qtfinish", col("finish")), true, false,
                if (setup) UiKit.shoulderGlyph(true) else null, id = "qtfinish")
        } else {
            val canN = q.optBoolean("next")
            stripButton(c, nx, "Next", if (canN) hitOf("qtgo next", col("next")) else "why:No next step", canN, false, UiKit.shoulderGlyph(true), id = "qtgo next")
        }
        if (setup) {
            val right = strip.right - 8f
            stripButton(c, RectF(right - 290f, cy - bh / 2f, right, cy + bh / 2f), "On the top screen", hitOf("qttop", col("top")), true, false,
                null, id = "qttop")
        }
        // a press's line (test50: "World Trail chosen"), just over the strip
        resultLine(c, x0, x1, strip.top - 26f, now)
        UiKit.windowFrame(c, r, when { q.optString("kind") == "intro" -> "QuestTrail: Shared Trail"; q.optBoolean("browse") -> "QuestTrail settings"; else -> "QuestTrail setup" },
            UiKit.tex("portrait_quest"), Theme.gold, closeDown = pressed == "x", closeB = 0)
        hits.add(UiKit.windowClose(r) to hitOf("qtclose", col("close")))
        // QuestTrail's own dropdown menu, open: its choices over the page (a pick presses its row; B closes it)
        q.optJSONObject("menu")?.let { m ->
            hits.clear()
            UiKit.cover(c, r)
            val ch = arr(m, "items")
            val w = 640f; val rowH = 76f
            val d = RectF(r.centerX() - w / 2f, r.centerY() - (ch.size * rowH + 120f) / 2f, r.centerX() + w / 2f, r.centerY() + (ch.size * rowH + 120f) / 2f)
            val inn = UiKit.dialog(c, d)
            c.drawText(Tr.t(m.optString("t", "")), inn.centerX(), inn.top + 40f, UiKit.bodyPaint(30f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
            for ((k, it) in ch.withIndex()) {
                val rr = RectF(inn.left + 20f, inn.top + 64f + k * rowH, inn.right - 20f, inn.top + 64f + k * rowH + rowH - 10f)
                UiKit.choice(c, rr, it.optString("t"), it.optBoolean("on"), true, textSize = 26f)
                hits.add(rr to hitOf("qt ${it.optString("id")}", slotOf(it)))
                if (cur == "qt ${it.optString("id")}") UiKit.focus(c, rr)
            }
        }
    }

    private fun petitionWindow(c: Canvas, r: RectF, p: JSONObject) {
        val inner = UiKit.windowGround(c, r)
        val strip = UiKit.strip(c, inner)
        page(c, inner, strip.top - 6f)
        val ink = UiKit.inkPaint(27f)
        val dim = UiKit.inkPaint(25f).apply { color = Theme.parchmentInkDim }
        val guild = p.optString("kind", "guild") == "guild"
        val lx = inner.left + 44f
        var y = r.top + UiKit.WINDOW_UNDER_RING
        c.drawText(Tr.t(if (guild) "Guild Charter" else "Charter"), lx, y + 46f, UiKit.inkPaint(48f, heading = true)); y += 74f
        c.drawText(Tr.t((if (guild) "Guild Name: " else "") + p.optString("title", "")), lx, y + 30f, ink); y += 44f
        c.drawText(Tr.t((if (guild) "Guild Master: " else "") + p.optString("master", "")), lx, y + 30f, ink); y += 62f
        val names = p.optJSONArray("names")
        val n = names?.length() ?: 0
        c.drawText(Tr.t("Signatures  ${p.optInt("signed")} / ${max(p.optInt("min", n), n)}"), lx, y + 30f, UiKit.inkPaint(32f, heading = true)); y += 50f
        val colW = (inner.width() - 120f) / 2f
        for (i in 0 until n) {
            val nm = names!!.optString(i, "")
            c.drawText(Tr.t("${i + 1}.  " + nm.ifEmpty { "Not yet signed" }), lx + (i % 2) * colW, y + (i / 2) * 40f + 30f, if (nm.isEmpty()) dim else ink)
        }
        y += ((n + 1) / 2) * 40f + 26f
        val instr = p.optString("instructions", "")
        if (instr.isNotEmpty()) drawLayout(c, layout(instr, dim, (inner.width() - 100f).toInt()), lx, y)
        // the strip: the game's own buttons, the main one on the right
        val btn = p.optJSONObject("btn") ?: JSONObject()
        val cells = p.optJSONObject("cells")
        val bh = strip.height() - 30f
        var right = strip.right - 8f
        for ((key, label, id) in listOf(Triple("sign", "Sign Charter", "petsign"), Triple("offer", "Request Signature", "petoffer"),
                                        Triple("rename", "Rename Guild", "petrename"))) {
            if (!btn.has(key)) continue
            val w = if (key == "offer") 400f else 330f
            val rr = RectF(right - w, strip.centerY() - bh / 2f + 2f, right, strip.centerY() + bh / 2f + 2f)
            val cell = cells?.optInt(key, -1) ?: -1
            val hit = if (cell >= 0) "pet:$cell" else "why:Answer with the controller"
            stripButton(c, rr, label, hit, btn.optBoolean(key), false, glyph = "rev_a".takeIf { cur == id }, id = id)
            right = rr.left - 16f
        }
        UiKit.windowFrame(c, r, p.optJSONObject("npc")?.optString("name", "")?.ifEmpty { null } ?: "Guild Charter",
            UiKit.tex("portrait_quest"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
        hits.add(UiKit.windowClose(r) to "x")
    }

    /**
     * A BOOK (the user, test41: "I just picked up a book and it opened it on the top screen"): the game's ItemTextFrame mirrored, as
     * its own window shows it: the item's name, the page's text on parchment (the largest size that fits), the page number, the
     * writer of a player's letter; Prev Page / Next Page in the strip (the game's own paging calls), X closes it.
     */
    private fun bookWindow(c: Canvas, r: RectF, b: JSONObject) {
        val inner = UiKit.windowGround(c, r)
        val strip = UiKit.strip(c, inner)
        page(c, inner, strip.top - 6f)
        val lx = inner.left + 44f
        val w = (inner.width() - 88f).toInt()
        var y = r.top + UiKit.WINDOW_UNDER_RING
        val title = b.optString("title", "")
        c.drawText(Tr.t(fit(UiKit.inkPaint(44f, heading = true), title, w.toFloat())), lx, y + 44f, UiKit.inkPaint(44f, heading = true)); y += 74f
        val by = b.optString("by", "")
        val bottom = strip.top - 60f
        val text = b.optString("text", "")
        var l: StaticLayout? = null
        for (sz in listOf(30f, 27f, 24f, 21f)) {
            l = layout(text, UiKit.inkPaint(sz), w)
            if (y + l.height <= bottom) break
        }
        c.save(); c.clipRect(inner.left, y, inner.right, bottom)
        l?.let { drawLayout(c, it, lx, y) }
        c.restore()
        val dim = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim }
        if (by.isNotEmpty()) c.drawText(Tr.t("Written by $by"), lx, strip.top - 22f, dim)
        val pg = b.optInt("page", 1)
        if (pg > 1 || b.optBoolean("more")) {
            val pp = UiKit.inkPaint(24f).apply { color = Theme.parchmentInkDim; textAlign = Paint.Align.RIGHT }
            c.drawText(Tr.t("Page $pg"), inner.right - 44f, strip.top - 22f, pp)
        }
        // the strip: Prev Page on the left, Next Page on the right (the game's own buttons' places)
        val act = b.optJSONObject("act")
        val bh = strip.height() - 30f
        fun hitOf(cmd: String, key: String): String {
            val cell = act?.let { slotOf(it, key) } ?: -1
            return if (cell >= 0) "act:$cmd|$cell" else "why:The game gave this no tap cell"
        }
        val prev = RectF(strip.left + 8f, strip.centerY() - bh / 2f + 2f, strip.left + 308f, strip.centerY() + bh / 2f + 2f)
        val next = RectF(strip.right - 308f, prev.top, strip.right - 8f, prev.bottom)
        stripButton(c, prev, "Prev Page", hitOf("bookprev", "prev"), b.optBoolean("prev"), false,
            glyph = "rev_a".takeIf { cur == "bookprev" }, id = "bookprev")
        stripButton(c, next, "Next Page", hitOf("booknext", "next"), b.optBoolean("more"), false,
            glyph = "rev_a".takeIf { cur == "booknext" }, id = "booknext")
        UiKit.windowFrame(c, r, title.ifEmpty { "Book" }, UiKit.tex("portrait_quest"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
        hits.add(UiKit.windowClose(r) to "x")
    }

    private fun stableWindow(c: Canvas, r: RectF, st: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val act = st.optJSONObject("act")
        val purse = st.optLong("money", 0)
        val pets = arr(st, "pets")
        val at = (cur ?: selected)?.takeIf { it.startsWith("pet ") }?.substringAfter("pet ")?.toIntOrNull()
        pets.firstOrNull { it.optInt("i") == at && it.has("name") }?.let { stShown = it }
        if (stShown != null && pets.none { it.optString("name") == stShown!!.optString("name") && it.has("name") }) stShown = null
        if (stShown == null) stShown = pets.firstOrNull { it.has("name") }

        // ---- the stage: the chosen pet
        val stage = RectF(inner.left + 4f, r.top + 100f, inner.right - 4f, r.top + 600f)
        val pet = stShown
        UiKit.petStage(c, stage, pet?.let { str(it, "spec") }, pet?.let { Icons.get(it.optInt("icon", 0).takeIf { n -> n > 0 }) },
            stage.centerX(), stage.bottom - 100f, 170f)
        if (pet != null) {
            val name = pet.optString("name"); val fam = pet.optString("family")
            val head = (if (name == fam) "" else "$name ") + "Level ${pet.optInt("level")} $fam"
            val hp = UiKit.bodyPaint(32f, Theme.gold).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(head), stage.centerX(), stage.top + 52f, hp)
            str(pet, "loyalty")?.let { c.drawText(Tr.t(it), stage.centerX(), stage.top + 92f, UiKit.bodyPaint(24f, Theme.gold).apply { textAlign = Paint.Align.CENTER }) }
            UiKit.loyaltyRing(c, stage.right - 70f, stage.top + 66f, 92f, pet.optInt("loyaltyLevel", 0))
            val need = pet.optInt("xpNeed", 0)
            if (need > 0) {
                val xp = pet.optInt("xp", 0)
                UiKit.skillBar(c, RectF(stage.centerX() - 300f, stage.bottom - 64f, stage.centerX() + 300f, stage.bottom - 20f),
                    xp.toFloat() / need, "$xp / $need", 24f, Color.rgb(130, 40, 150))
            }
        }

        // ---- the slots: Current Pet, then the Stabled Pets
        val sz = 156f; val sy = stage.bottom + 70f
        val n = pets.size
        val stabled = max(0, n - 1)
        val groupW = sz + 150f + stabled * sz + max(0, stabled - 1) * 38f
        val x0 = stage.centerX() - groupW / 2f
        fun xOf(i: Int) = if (i == 0) x0 else x0 + sz + 150f + (i - 1) * (sz + 38f)
        val lp = UiKit.bodyPaint(24f, Theme.gold).apply { textAlign = Paint.Align.CENTER }
        c.drawText(Tr.t("Current Pet"), x0 + sz / 2f, sy - 26f, lp)
        if (stabled > 0) c.drawText(Tr.t("Stabled Pets"), (xOf(1) + xOf(n - 1) + sz) / 2f, sy - 26f, lp)
        var dragRect: RectF? = null
        for ((k, pt) in pets.withIndex()) {
            val x = xOf(k)
            val i = pt.optInt("i")
            val rr = RectF(x, sy, x + sz, sy + sz)
            UiKit.petSlot(c, x, sy, sz, Icons.get(pt.optInt("icon", 0).takeIf { it > 0 }), open = pt.optBoolean("open", true),
                dim = i == stInHand || i == petDrag && dragging)
            hits.add(rr to "sel:pet $i")
            if (cur == "pet $i" || (cur == null && selected == "pet $i")) { UiKit.focus(c, rr); dragRect = rr }
        }
        // the pet in the hand rides the cursor (or the finger)
        val handPet = pets.firstOrNull { it.optInt("i") == (if (petDrag > 0 && dragging) petDrag else stInHand) }
        if (handPet != null) {
            val ic = Icons.get(handPet.optInt("icon", 0).takeIf { it > 0 })
            if (petDrag > 0 && dragging) UiKit.slot(c, ic, petDragX - 32f, petDragY - 32f, 64f)
            else dragRect?.let { UiKit.slot(c, ic, it.left - 26f, it.top - 26f, 64f) }
        }

        // ---- the strip: money; purchase a slot; the hints
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        c.drawText(Tr.t("Your money"), inner.left + 24f, cy - 14f, UiKit.bodyPaint(22f, Theme.dim))
        UiKit.money(c, purse, inner.left + 24f, cy + 20f, 30f)
        val bx = inner.right - 8f
        val slots = st.optInt("slots", 0); val maxSlots = st.optInt("maxSlots", 99)
        val cost = st.optLong("cost", 0)
        val canBuyMore = slots < maxSlots
        if (canBuyMore) {
            c.drawText(Tr.t("Do you wish to purchase another stable slot?"), inner.left + 250f, cy - 14f, UiKit.bodyPaint(22f, Theme.text))
            c.drawText(Tr.t("Cost:"), inner.left + 250f, cy + 28f, UiKit.bodyPaint(26f, Theme.gold))
            UiKit.money(c, cost, inner.left + 330f, cy + 20f, 28f, if (cost <= purse) Theme.text else Theme.unusable)
            val pb = RectF(bx - 290f, cy - 55f, bx, cy + 56f)
            UiKit.button(c, pb, "Purchase", "rev_x", if (cost <= purse) UiKit.Button.UP else UiKit.Button.DISABLED)
            act?.let { slotOf(it, "box") }?.let { if (it >= 0 && cost <= purse) hits.add(pb to "act:stablebox|$it") }
        }
        val hr = if (canBuyMore) bx - 310f else bx - 10f
        if (stInHand > 0) UiKit.hints(c, hr, cy, "rev_a" to "Put here", "rev_b" to "Cancel")
        else UiKit.hints(c, hr, cy, "rev_a" to "Move")

        // ---- the game's own purchase box (CONFIRM_BUY_STABLE_SLOT)
        if (stBox) {
            UiKit.cover(c, r)
            val box = RectF(r.centerX() - 520f, 215f, r.centerX() + 520f, 215f + 390f)
            val ib = UiKit.dialog(c, box)
            val words = "Are you sure you wish to purchase a new stable slot for the following amount?"
            val tp = TextPaint(UiKit.bodyPaint(30f, Color.WHITE))
            val lay = StaticLayout.Builder.obtain(Tr.span(words), 0, Tr.span(words).length, tp, (ib.width() - 80f).toInt())
                .setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            c.save(); c.translate(ib.left + 40f, ib.top + 30f); lay.draw(c); c.restore()
            val mw = UiKit.moneyWidth(cost, 34f)
            UiKit.money(c, cost, ib.centerX() - mw / 2f, ib.top + 60f + lay.height + 20f, 34f, Color.WHITE)
            val yb = ib.bottom - 111f - 24f
            val yes = RectF(ib.centerX() - 400f, yb, ib.centerX() - 20f, yb + 111f)
            val no = RectF(ib.centerX() + 20f, yb, ib.centerX() + 400f, yb + 111f)
            UiKit.button(c, yes, "Yes", "rev_a", kitState("act:stableslot", if (cost <= purse) UiKit.Button.UP else UiKit.Button.DISABLED))
            UiKit.button(c, no, "No", "rev_b", kitState("act:stablebox"))
            act?.let { slotOf(it, "buy") }?.let { if (it >= 0 && cost <= purse) hits.add(yes to "act:stableslot|$it") }
            act?.let { slotOf(it, "box") }?.let { if (it >= 0) hits.add(no to "act:stablebox|$it") }
        }

        UiKit.windowFrame(c, r, st.optJSONObject("npc")?.optString("name", "") ?: "Stable Master", UiKit.tex("mm_stablemaster"),
            Theme.gold, closeDown = pressed == "x", closeB = closeB())
    }

    /**
     * issue 713 (Interact i199): B while a spell waits for its target in a trade stops the pick, never the trade. The add-on counts each
     * such B (trade.stop); a count that went up is ONE tap of Bags' secure /stopspelltarget cell (binv 19), the same cell "Choose an
     * item" taps for its B. The first trade document is only the count's start; a replayed document never taps.
     */
    private var tradeStopSeen: Int? = null
    private fun tradeStopSync(msg: JSONObject, current: Boolean) {
        val tr = msg.optJSONObject("trade")
        if (tr == null) { tradeStopSeen = null; return }
        val s = tr.optInt("stop", 0)
        val was = tradeStopSeen
        tradeStopSeen = s
        if (current && was != null && s > was && !dryRun)
            TapBridge.tap(context, msg.optJSONObject("pad"), KitTarget.ROW, KitTarget.STOP_COL) { why -> post { note(why, false) } }
    }

    // ---- THE TRADE WINDOW (Interact i137 / i138; the user, 2026-11-07: "We really need to make a good trade window", layout A: the
    // game's TradeFrame on the left, your bags on the right; then on test15: "Make the whole thing look more like its in the wow UI
    // instead of floating Icons all over", the Cancel button "is redundant with the X", "Make a button accept the trade like x with the
    // glyph", "put the y glyph on the gold menu", the right stick scrolls the bags). Built from the game's own pieces: each slot an
    // item with its name plate (the game's ItemButton + NameFrame, UiKit.itemPlate) on the list pane, the "Will not be traded" slot
    // under the game's divider, the money in the game's money-input boxes (Y), green behind a side that has accepted; the bags on the
    // bank's stone in the game's slot frames. TRADE = the square beside the X (X glyph), CANCEL = the X (B glyph); both press the
    // game's own buttons through the dialogs' secure cells ("pet:" taps on the idlg row)
    private fun tradeWindow(c: Canvas, r: RectF, td: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val strip = UiKit.strip(c, inner, 120f)
        val act = td.optJSONObject("act")
        val cells = td.optJSONObject("cells")
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        val top = r.top + 104f
        val bottom = strip.top - 10f
        val lx0 = inner.left + 4f; val lx1 = inner.left + inner.width() * 0.6f
        val mine = arr(td, "mine"); val theirs = arr(td, "theirs")
        val n = max(1, td.optInt("slots", 7))
        val who = td.optString("who", "").ifEmpty { "Trade" }
        val lvl = td.optInt("lvl", 0)
        val acc = td.optBoolean("acc"); val tacc = td.optBoolean("tacc")
        // issue 713 (Interact i199): a spell waiting for its target ("ench" / "use"); e7 = the partner's seventh slot is armed for it
        val tgt = td.optString("tgt", "")
        val e7 = td.optBoolean("e7")
        val tgtWords = if (tgt == "ench") "Enchant their item" else "Use on their item"
        // ---- the trade's pane: the game's list ground, its divider between the two sides
        val pane = RectF(lx0, top, lx1, bottom)
        UiKit.pane(c, pane)
        val mid = pane.centerX()
        UiKit.paneDivider(c, mid, pane.top + 4f, pane.bottom - 4f)
        val headH = 54f; val moneyH = 78f; val labH = 34f
        val rowH = ((pane.height() - headH - moneyH - labH - 16f) / n).coerceIn(70f, 100f)
        for (side in 0..1) {
            val x0 = if (side == 0) pane.left + 10f else mid + 14f
            val x1 = if (side == 0) mid - 14f else pane.right - 10f
            val list = if (side == 0) mine else theirs
            val accepted = if (side == 0) acc else tacc
            val colR = RectF(x0 - 6f, pane.top + 4f, x1 + 6f, pane.bottom - 4f)
            // the game's green behind a side that has accepted (TradeHighlightPlayer / -Recipient)
            if (accepted) {
                UiKit.glow(c, colR, Color.rgb(60, 200, 80), 0.45f)
                pFill.style = Paint.Style.STROKE; pFill.strokeWidth = 3f; pFill.color = Color.rgb(70, 200, 90)
                c.drawRect(colR, pFill)
                pFill.style = Paint.Style.FILL
            }
            // the heading: you (right of the frame's portrait ring); the partner with the class's icon, as the game's portrait would show
            var hx = if (side == 0) max(x0, r.left + 160f) else x0
            if (side == 1) td.optString("cls", "").takeIf { it.isNotEmpty() }?.let { cls ->
                UiKit.tex("classicon_" + cls.lowercase())?.let { ic ->
                    c.drawBitmap(ic, null, RectF(x0, pane.top + 10f, x0 + 38f, pane.top + 48f), pArt); hx = x0 + 46f
                }
            }
            val accP = UiKit.bodyPaint(22f, Color.rgb(110, 230, 120)).apply { textAlign = Paint.Align.RIGHT }
            val accW = if (accepted) accP.measureText("Accepted") + 24f else 0f
            val head = if (side == 0) "You" else if (lvl > 0 && !accepted) "$who  (level $lvl)" else who
            val hp = UiKit.bodyPaint(27f, Theme.gold)
            c.drawText(Tr.t(fit(hp, head, x1 - hx - accW)), hx, pane.top + 38f, hp)
            if (accepted) c.drawText(Tr.t("Accepted"), x1, pane.top + 38f, accP)
            for (k in 0 until n) {
                val last = k == n - 1
                val y = pane.top + headH + k * rowH + (if (last) labH + 8f else 0f)
                val aim = side == 1 && last && tgt.isNotEmpty() && list.getOrNull(k)?.has("name") == true
                if (last) {
                    UiKit.bankDivider(c, x0, x1, y - labH / 2f - 2f)
                    if (aim) {
                        // issue 713: the A glyph and what it does, where the label was ("[A] Enchant their item")
                        val ap = UiKit.bodyPaint(21f, Theme.gold)
                        val gl = 30f
                        val shown = fit(ap, tgtWords, x1 - x0 - gl - 8f)
                        val sx = (x0 + x1) / 2f - (gl + 6f + ap.measureText(shown)) / 2f
                        UiKit.pad(c, UiKit.okGlyph(), sx + gl / 2f, y - 13f, gl)
                        c.drawText(shown, sx + gl + 6f, y - 6f, ap)
                    } else {
                        val lp = UiKit.bodyPaint(20f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
                        c.drawText(Tr.t("Will not be traded"), (x0 + x1) / 2f, y - 6f, lp)
                    }
                }
                val it = list.getOrNull(k)
                val has = it != null && it.has("name")
                val row = RectF(x0, y, x1, y + rowH - 4f)
                if (aim) UiKit.glow(c, row, Theme.gold, 0.5f)
                if (has) UiKit.itemPlate(c, row, itemIcon(it!!), it.optString("name"), Theme.quality(it.optInt("q", 1)), it.optInt("count", 0))
                // i139 (the user: "Make the not to be traded box into a button that opens soul bound items"): yours, empty, says so
                else if (side == 0 && last) UiKit.itemPlate(c, row, null, "Choose an item to enchant", Theme.dim)
                else UiKit.itemPlate(c, row, null, "")
                val id = "tslot ${if (side == 0) "p" else "t"} ${k + 1}"
                if (side == 0) {
                    val sl = it?.let { slotOf(it) } ?: -1
                    val cmd = if (has) "tradeout ${k + 1}" else "tradepick ${k + 1}"
                    hits.add(row to (if (sl >= 0) "act:$cmd|$sl" else "why:The game gave this no tap cell"))

                } else if (aim && e7) {
                    // issue 713: a finger on it = the secure itrain cell (a click of the game's own slot button: the spell's target)
                    hits.add(row to "sec:itrain|$TRADE_ENCH_COL")
                } else if (has) {
                    val sl = slotOf(it!!)
                    hits.add(row to (if (sl >= 0) "act:look tslot t ${k + 1}|$sl" else "why:The game gave this no tap cell"))
                }
                if (cur == id) UiKit.focus(c, row)
            }
            // the money: yours in the game's three money boxes (Y opens the stepper), theirs as the game shows it
            val my = pane.bottom - moneyH + 8f
            val mrow = RectF(x0, my, x1, my + 58f)
            val money = td.optLong(if (side == 0) "money" else "tmoney", 0)
            if (side == 0) {
                val gw = (mrow.width() - 70f - 2f * 8f) / 3f
                val parts = listOf(money / 10000 to "gold", (money / 100) % 100 to "silver", money % 100 to "copper")
                for ((i, pr) in parts.withIndex()) {
                    val b = RectF(mrow.left + i * (gw + 8f), mrow.top, mrow.left + i * (gw + 8f) + gw, mrow.bottom)
                    tradeMoneyBox(c, b, pr.first, pr.second)
                }
                UiKit.pad(c, yGlyph(), mrow.right - 30f, mrow.centerY(), 46f)
                val ec = col("edit")
                hits.add(mrow to (if (ec >= 0) "act:trademoney edit|$ec" else "why:The game gave this no tap cell"))
                if (cur == "tmoney") UiKit.focus(c, mrow)
            } else {
                pFill.style = Paint.Style.FILL; pFill.color = Color.argb(170, 0, 0, 0)
                c.drawRect(mrow, pFill)
                pFill.style = Paint.Style.STROKE; pFill.strokeWidth = 2f; pFill.color = Theme.bronzeDim
                c.drawRect(mrow, pFill)
                pFill.style = Paint.Style.FILL
                UiKit.money(c, money, mrow.right - 12f, mrow.centerY(), 28f, fromRight = true)
            }
        }
        // ---- your bags: the bank's stone, the game's slot frames (TRADE_BAG_COLS to a row); the right stick scrolls them
        val bags = arr(td, "bags")
        val bagR = RectF(lx1 + 16f, top, inner.right - 4f, bottom)
        UiKit.bankGround(c, bagR)
        val purse = td.optLong("purse", 0)
        c.drawText(Tr.t("Backpack"), bagR.left + 14f, bagR.top + 38f, UiKit.bodyPaint(27f, Theme.gold))
        UiKit.money(c, purse, bagR.right - 12f, bagR.top + 28f, 24f, fromRight = true)
        val dest7 = td.optInt("dest", 0) == n
        if (dest7) c.drawText(Tr.t(fit(UiKit.bodyPaint(20f, Theme.gold), "Next item: Will not be traded", bagR.width() - 28f)),
            bagR.left + 14f, bagR.top + 66f, UiKit.bodyPaint(20f, Theme.gold))
        val per = max(1, td.optInt("cols", TRADE_BAG_COLS))
        val bgap = 6f
        val view = RectF(bagR.left + 8f, bagR.top + (if (dest7) 76f else 54f), bagR.right - 8f, bagR.bottom - 8f)
        val bsz = ((view.width() - 8f - (per - 1) * bgap) / per).coerceAtMost(96f)
        val brows = (bags.size + per - 1) / per
        viewB = view; contentB = brows * (bsz + bgap) + 8f
        // the right stick's steps (nav.bs), one row each; the cursor kept in view when it moves
        if (tradeBs != tradeBsSeen) { if (!tradeTipOver) scrollB += (tradeBs - tradeBsSeen) * (bsz + bgap); tradeBsSeen = tradeBs }
        tradeTipOver = false                              // set again below while a cut tooltip is drawn this frame
        val ci = bags.indexOfFirst { "tradein ${it.optInt("bag")} ${it.optInt("s")} ${it.optInt("id")}" == cur }
        if (ci >= 0 && cur != tradeCurSeen) {
            val y = (ci / per) * (bsz + bgap)
            if (y < scrollB) scrollB = y else if (y + bsz > scrollB + view.height() - 8f) scrollB = y + bsz - view.height() + 8f
        }
        tradeCurSeen = cur
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - view.height()))
        c.save(); c.clipRect(view)
        var curBox: RectF? = null
        for ((k, b) in bags.withIndex()) {
            val x = view.left + 4f + (k % per) * (bsz + bgap)
            val y = view.top + 4f + (k / per) * (bsz + bgap) - scrollB
            if (y + bsz < view.top || y > view.bottom) continue
            val cmd = "tradein ${b.optInt("bag")} ${b.optInt("s")} ${b.optInt("id")}"
            val locked = b.optBoolean("locked")
            val sr = RectF(x, y, x + bsz, y + bsz)
            UiKit.bankSlot(c, sr, itemIcon(b), b.optInt("q", 1), b.optInt("n", 0))
            if (locked) { pFill.style = Paint.Style.FILL; pFill.color = Color.argb(140, 0, 0, 0); c.drawRect(sr, pFill) }
            val rr = RectF(x, max(y, view.top), x + bsz, min(y + bsz, view.bottom))
            val sl = slotOf(b)
            hits.add(rr to when { locked -> "why:That item is locked"; sl >= 0 -> "act:$cmd|$sl"
                else -> InteractRows.second(b)?.let { "bag2:${it.first}|${it.second}|$cmd" } ?: "why:The game gave this no tap cell" })
            if (cur == cmd) { UiKit.focus(c, sr); curBox = sr }
        }
        c.restore()
        if (bags.isEmpty()) c.drawText(Tr.t("Your bags are empty"), view.left + 10f, view.top + 40f, UiKit.bodyPaint(24f, Theme.dim))
        // ---- the strip: who has accepted, or what the game answered; TRADE at the right with the X glyph (the user on test16: "I want
        // them to be the accept button and x"): the game's own Trade, pressed by the dialogs' secure cell; the frame's X is Cancel (B)
        val cy = strip.centerY() + 2f
        val aCell0 = cells?.optInt("accept", -1) ?: -1
        val tradeB = RectF(inner.right - 8f - 300f, cy - 50f, inner.right - 8f, cy + 50f)
        stripButton(c, tradeB, if (acc) "Accepted" else "Trade", if (aCell0 >= 0) "pet:$aCell0" else "why:Press Trade with the controller",
            aCell0 >= 0, false, UiKit.xGlyph(), always = true)
        // ISSUE 718 (a player: "when trading you cant select A to confirm. it keeps selecting items from bag"): the owner's i138 pick
        // keeps Trade on X and Cancel on B (no cursor stops), and A is the cursor's pick - on an empty slot of yours it goes into the
        // bags, on a bag item it adds it. Nothing on the screen said so: the controller's words now sit beside Trade, the game's
        // controller-bar way (UiKit.hints), in the layout Settings chose. The add-on's routing is unchanged
        // issue 713: while a spell waits, A aims it at their seventh slot and B stops it (never the trade)
        val hl = if (tgt.isNotEmpty()) UiKit.hints(c, tradeB.left - 24f, cy, UiKit.okGlyph() to tgtWords, UiKit.backGlyph() to "Stop")
            else UiKit.hints(c, tradeB.left - 24f, cy, UiKit.xGlyph() to "Trade", UiKit.okGlyph() to "Add item", UiKit.backGlyph() to "Cancel")
        if (!resultLine(c, inner.left + 24f, hl - 24f, cy, now)) {
            val words = when {
                tacc && !acc -> "$who has accepted"
                acc && !tacc -> "Waiting for $who"
                acc && tacc -> "Both accepted"
                else -> ""
            }
            if (words.isNotEmpty() && hl - 48f - inner.left > 60f)
                c.drawText(Tr.t(fit(UiKit.bodyPaint(25f, Theme.gold), Tr.t(words), hl - 48f - inner.left)), inner.left + 24f, cy + 9f, UiKit.bodyPaint(25f, Theme.gold))
        }
        // ---- the frame, its X (= Cancel, B), and Trade beside it (X glyph): the game's own two buttons
        UiKit.windowFrame(c, r, "Trade", UiKit.tex("portrait_quest"), Theme.gold, closeDown = pressed == "x", closeB = 1)
        // ---- the tooltip of what the cursor (or a finger) is on: on the other half of the screen
        val tipKey = cur ?: lookedAt
        tipFor(tipKey)?.let { t ->
            val onBags = tipKey?.startsWith("tradein ") == true
            val o = when {
                tipKey == null -> null
                onBags -> bags.firstOrNull { "tradein ${it.optInt("bag")} ${it.optInt("s")} ${it.optInt("id")}" == tipKey }
                tipKey.startsWith("tslot p ") -> mine.getOrNull((tipKey.substringAfterLast(' ').toIntOrNull() ?: 0) - 1)
                tipKey.startsWith("tslot t ") -> theirs.getOrNull((tipKey.substringAfterLast(' ').toIntOrNull() ?: 0) - 1)
                else -> null
            }
            val tw = 540f
            val tx = if (onBags) lx0 + 10f else max(bagR.left, inner.right - tw - 10f)
            val ty = curBox?.top ?: (top + 60f)
            // feat/tooltip-scroll (the user's pick: "Stick scrolls tooltip when long"): capped as everywhere; while it is cut the right
            // stick scrolls IT, not the bags (tradeTipOver: the next frame's nav.bs steps are taken and dropped)
            tradeTipOver = drawTip(c, tx, ty, tw, o?.optString("name", "Item") ?: "Item", o?.optInt("q", 1) ?: 1, t, top, bottom, tx + tw + 12f)
                .over > 0f
        }
        // ---- the money stepper over the window; the soulbound list (the seventh slot) over it
        td.optJSONObject("edit")?.let { tradeStepper(c, r, it, act, purse) }
        td.optJSONArray("enchant")?.let { tradeEnchantList(c, r, td, act) }
    }

    /** i139: YOUR SOULBOUND ITEMS for the "Will not be traded" slot (to be enchanted): what you wear first, then your bags' */
    private fun tradeEnchantList(c: Canvas, r: RectF, td: JSONObject, act: JSONObject?) {
        hits.clear()
        UiKit.cover(c, r)
        val items = arr(td, "enchant")
        val w = 860f; val h = r.height() - 120f
        val box = RectF(r.centerX() - w / 2f, r.top + 60f, r.centerX() + w / 2f, r.top + 60f + h)
        val inn = UiKit.dialog(c, box)
        c.drawText(Tr.t("Choose an item to enchant"), inn.left + 10f, inn.top + 40f, UiKit.bodyPaint(30f, Theme.gold))
        val view = RectF(inn.left, inn.top + 64f, inn.right, box.bottom - 130f)
        val rowH = 96f; val headH = 44f
        // the rows with their headings: Equipped, then In your bags
        data class Line(val head: String?, val o: JSONObject?)
        val lines = ArrayList<Line>()
        val worn = items.filter { it.optBoolean("worn") }; val bagged = items.filter { !it.optBoolean("worn") }
        if (worn.isNotEmpty()) { lines += Line("Equipped", null); worn.forEach { lines += Line(null, it) } }
        if (bagged.isNotEmpty()) { lines += Line("In your bags", null); bagged.forEach { lines += Line(null, it) } }
        fun cmdOf(o: JSONObject) = if (o.optString("src") == "inv") "tradeench inv ${o.optInt("slot")} ${o.optInt("id")}"
            else "tradeench bag ${o.optInt("bag")} ${o.optInt("s")} ${o.optInt("id")}"
        var total = 0f
        val tops = lines.map { l -> val t = total; total += if (l.head != null) headH else rowH; t }
        viewB = view; contentB = total
        val ci = lines.indexOfFirst { it.o != null && cmdOf(it.o) == cur }
        if (ci >= 0) {
            val y = tops[ci]
            if (y < scrollB) scrollB = y else if (y + rowH > scrollB + view.height()) scrollB = y + rowH - view.height()
        }
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - view.height()))
        c.save(); c.clipRect(view)
        for ((k, l) in lines.withIndex()) {
            val y = view.top + tops[k] - scrollB
            if (y + rowH < view.top || y > view.bottom) continue
            if (l.head != null) { c.drawText(Tr.t(l.head), view.left + 14f, y + 32f, UiKit.bodyPaint(25f, Theme.dim)); continue }
            val o = l.o!!
            val row = RectF(view.left + 10f, y, view.right - 10f, y + rowH - 6f)
            UiKit.itemPlate(c, row, itemIcon(o), o.optString("name", "?"), Theme.quality(o.optInt("q", 1)), o.optInt("n", 0))
            val sl = slotOf(o)
            hits.add(RectF(row.left, max(row.top, view.top), row.right, min(row.bottom, view.bottom)) to
                (if (sl >= 0) "act:${cmdOf(o)}|$sl" else "why:The game gave this no tap cell"))
            if (cur == cmdOf(o)) UiKit.focus(c, row)
        }
        c.restore()
        if (items.isEmpty()) c.drawText(Tr.t("No soulbound items"), view.left + 14f, view.top + 40f, UiKit.bodyPaint(26f, Theme.dim))
        val off = act?.let { slotOf(it, "encoff") } ?: -1
        val cb = RectF(box.centerX() - 190f, box.bottom - 110f, box.centerX() + 190f, box.bottom - 20f)
        stripButton(c, cb, "Close", if (off >= 0) "act:tradeench off|$off" else "why:Press ${Glyphs.name("b")}", true, false, UiKit.backGlyph(), always = true)
    }

    /** one of the game's money boxes (MoneyInputFrame): the amount on dark, its coin at the right */
    private fun tradeMoneyBox(c: Canvas, b: RectF, v: Long, coin: String) {
        pFill.style = Paint.Style.FILL; pFill.color = Color.argb(185, 0, 0, 0)
        c.drawRect(b, pFill)
        pFill.style = Paint.Style.STROKE; pFill.strokeWidth = 2f; pFill.color = Theme.bronzeDim
        c.drawRect(b, pFill)
        pFill.style = Paint.Style.FILL
        val p = UiKit.numberPaint(28f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(Tr.t(v.toString()), b.right - 40f, b.centerY() - (p.ascent() + p.descent()) / 2f, p)
        UiKit.tex("coin_$coin")?.let { c.drawBitmap(it, null, RectF(b.right - 32f, b.centerY() - 13f, b.right - 6f, b.centerY() + 13f), pArt) }
    }

    /** TRADE beside the X (the user: "Make a button accept the trade like x with the glyph"): the game's red square, the check on
     *  it, the X glyph on its corner as the B is on the close X; green round it once you have accepted */
    private fun tradeAcceptSquare(c: Canvas, r: RectF, accepted: Boolean, enabled: Boolean, down: Boolean) {
        if (accepted) UiKit.glow(c, RectF(r.left - 10f, r.top - 10f, r.right + 10f, r.bottom + 10f), Color.rgb(60, 200, 80), 0.7f)
        UiKit.button(c, RectF(r.left + 6f, r.top + 6f, r.right - 6f, r.bottom - 6f), "",
            when { !enabled -> UiKit.Button.DISABLED; down -> UiKit.Button.DOWN; else -> UiKit.Button.UP })
        val ic = UiKit.tex("icon_check")
        val s = r.width() * 0.5f
        if (ic != null) c.drawBitmap(ic, null, RectF(r.centerX() - s / 2f, r.centerY() - s / 2f - 2f, r.centerX() + s / 2f, r.centerY() + s / 2f - 2f), pArt)
        else c.drawText(Tr.t("OK"), r.centerX(), r.centerY() + 10f, UiKit.bodyPaint(28f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
        UiKit.pad(c, UiKit.xGlyph(), r.centerX() - r.width() * 0.42f, r.centerY() + r.height() * 0.36f, r.width() * 0.52f, if (enabled) 255 else 90)
    }

    /** the Y glyph in the layout the Settings chose (Nintendo's Y, Xbox's Y, PlayStation's triangle) */
    private fun yGlyph(): String = when (CastSettings.buttonLayout) {
        CastSettings.ButtonLayout.XBOX -> "ltr_y"
        CastSettings.ButtonLayout.PLAYSTATION -> "shp_triangle"
        else -> "rev_y"
    }

    /** the stepper: gold / silver / copper, each with its arrows (touch: +1 / -1, the outer ones 10); Set and Cancel; the controller's
     *  coin outlined (Left / Right pick it, Up / Down change it, A sets, B leaves) */
    private fun tradeStepper(c: Canvas, r: RectF, e: JSONObject, act: JSONObject?, purse: Long) {
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        UiKit.cover(c, r)
        val w = 820f; val h = 560f
        val box = RectF(r.centerX() - w / 2f, r.centerY() - h / 2f, r.centerX() + w / 2f, r.centerY() + h / 2f)
        val inn = UiKit.dialog(c, box)
        c.drawText(Tr.t("Your gold"), inn.left + 10f, inn.top + 40f, UiKit.bodyPaint(30f, Theme.gold))
        val pp = UiKit.bodyPaint(22f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
        c.drawText(Tr.t("In your bags"), inn.right - 10f - UiKit.moneyWidth(purse, 24f) - 10f, inn.top + 38f, pp)
        UiKit.money(c, purse, inn.right - 10f, inn.top + 30f, 24f, fromRight = true)
        val sel = e.optInt("sel", 1)
        val coins = listOf("g" to "gold", "s" to "silver", "c" to "copper")
        val cw = (inn.width() - 40f) / 3f
        for ((i, pr) in coins.withIndex()) {
            val (k, name) = pr
            val x0 = inn.left + 10f + i * (cw + 10f); val x1 = x0 + cw
            val vy = inn.top + 170f
            val vbox = RectF(x0 + 10f, vy - 44f, x1 - 10f, vy + 44f)
            pFill.style = Paint.Style.FILL; pFill.color = Color.argb(170, 0, 0, 0)
            c.drawRect(vbox, pFill)
            val v = e.optInt(k, 0)
            c.drawText(Tr.t(v.toString()), vbox.centerX() - 20f, vbox.centerY() + 16f, UiKit.numberPaint(46f, Color.WHITE).apply { textAlign = Paint.Align.CENTER })
            UiKit.tex("coin_$name")?.let { coin -> c.drawBitmap(coin, null, RectF(vbox.right - 54f, vbox.centerY() - 18f, vbox.right - 18f, vbox.centerY() + 18f), pArt) }
            if (sel == i + 1) { UiKit.focus(c, vbox); UiKit.moveArrowsUpDown(c, vbox, x = vbox.left + 26f) }
            // the arrows: +10 / +1 over the value, -1 / -10 under it
            val bw = (cw - 30f) / 2f
            val upY = vy - 44f - 74f; val dnY = vy + 44f + 12f
            for ((j, step) in listOf("++" to "+10", "+" to "+1").withIndex()) {
                val rr = RectF(x0 + 10f + j * (bw + 10f), upY, x0 + 10f + j * (bw + 10f) + bw, upY + 62f)
                val cl = col("$k${step.first}")
                stripButton(c, rr, step.second, if (cl >= 0) "act:tradeadj $k ${if (step.first == "++") 10 else 1}|$cl" else "why:No cell", cl >= 0, false)
            }
            for ((j, step) in listOf("-" to "-1", "--" to "-10").withIndex()) {
                val rr = RectF(x0 + 10f + j * (bw + 10f), dnY, x0 + 10f + j * (bw + 10f) + bw, dnY + 62f)
                val cl = col("$k${step.first}")
                stripButton(c, rr, step.second, if (cl >= 0) "act:tradeadj $k ${if (step.first == "--") -10 else -1}|$cl" else "why:No cell", cl >= 0, false)
            }
        }
        val total = e.optInt("g", 0) * 10000L + e.optInt("s", 0) * 100L + e.optInt("c", 0)
        c.drawText(Tr.t("Offer"), inn.left + 20f, box.bottom - 150f, UiKit.bodyPaint(26f, Theme.dim))
        UiKit.money(c, total, inn.left + 110f, box.bottom - 158f, 32f)
        val setB = RectF(box.right - 300f, box.bottom - 110f, box.right - 40f, box.bottom - 24f)
        val offB = RectF(box.right - 580f, box.bottom - 110f, box.right - 320f, box.bottom - 24f)
        val sc = col("set"); val oc = col("off")
        stripButton(c, setB, "Set", if (sc >= 0) "act:trademoney set|$sc" else "why:No cell", sc >= 0, false, UiKit.okGlyph(), always = true)
        stripButton(c, offB, "Cancel", if (oc >= 0) "act:trademoney off|$oc" else "why:No cell", oc >= 0, false, UiKit.backGlyph(), always = true)
    }

    // ---- the MAILBOX, step 1: the inbox (UI Art's MAIL_SPEC, art-kit 2dea35e; user 2026-09-30 "Yes, build it")
    // The letters on the left; the game's paper on the right: the header of the letter under the cursor, or the
    // open letter in full (its body, the attachments, then its money). A C.O.D. letter is the game's to take.

    private fun mailWindow(c: Canvas, r: RectF, ml: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val purse = ml.optLong("money", 0)
        val letters = arr(ml, "mails")
        val open = ml.optJSONObject("open")
        val openI = open?.optInt("i") ?: -1
        val ty = r.top + 94f; val th = 108f
        // THE GAME'S TWO TABS (f-mailbox-look): the room's tab row, the tabs open on landing (the add-on starts the cursor on the open
        // tab): the controller's gold tab with the game's gold arrows beside it (D-pad Left / Right switch), elsewhere LB / RB in the
        // gaps. Touch = the controller's A on them.
        val sendTab = ml.optString("tab") == "send"
        // the user (15 Oct, on the render): "the L and R need to be on the outsides of both tabs always there": [LB] Inbox | Send Mail [RB],
        // the glyphs in the chosen button set (UiKit.pad / shoulderGlyph), the narrow gap between the tabs left to the cursor's arrows
        // the purse sits at the right; the row of tabs and glyphs stops short of its words
        val purseLeft = inner.right - 16f - UiKit.moneyWidth(purse, 30f) - 14f - UiKit.bodyPaint(22f, Theme.dim).measureText("Your money")
        val tabs = UiKit.tabRow(2, 176f + MAIL_GLYPH_W, purseLeft - MAIL_GLYPH_W - 16f, ty + 6f, th - 6f, 220f, gap = 44f)
        val names = listOf("Inbox" to "mailtab inbox", "Send Mail" to "mailtab send")
        val openIdx = if (sendTab) 1 else 0
        for ((k, nm) in names.withIndex()) UiKit.tab(c, tabs[k], nm.first, k == openIdx, cursor = cur == nm.second)
        UiKit.tabEnds(c, tabs[0], tabs[1], MAIL_GLYPH_W)
        val onTabs = cur == "mailtab inbox" || cur == "mailtab send"
        if (onTabs) { val ci = if (cur == "mailtab send") 1 else 0; UiKit.moveArrows(c, tabs[ci], left = ci > 0, right = ci < 1, words = false) }
        ml.optJSONObject("act")?.let { a ->
            slotOf(a, "tabInbox").takeIf { it >= 0 }?.let { hits.add(tabs[0] to "act:mailtab inbox|$it") }
            slotOf(a, "tabSend").takeIf { it >= 0 }?.let { hits.add(tabs[1] to "act:mailtab send|$it") }
        }
        pFill.color = Color.rgb(96, 80, 50)
        c.drawRect(inner.left - 6f, ty + th, inner.right + 6f, ty + th + 2f, pFill)
        // the purse, right of the tabs (the words before the coins, never over them)
        val mw = UiKit.moneyWidth(purse, 30f)
        c.drawText(Tr.t("Your money"), inner.right - 16f - mw - 14f, ty + th / 2f + 14f,
            UiKit.bodyPaint(22f, Theme.dim).apply { textAlign = Paint.Align.RIGHT })
        UiKit.money(c, purse, inner.right - 16f, ty + th / 2f + 6f, 30f, fromRight = true)
        if (sendTab) {
            ml.optJSONObject("send")?.let { sendPage(c, r, inner, ty + th + 8f, it, ml.optJSONObject("act"), purse, now) }
            UiKit.windowFrame(c, r, "Mailbox", UiKit.tex("mm_mailbox"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
            ml.optJSONObject("send")?.let { sd -> if (sd.has("bags")) bagPicker(c, r, sd, ml.optJSONObject("act")) }
            ml.optJSONObject("send")?.let { sd -> if (sd.optString("status") == "confirm") confirmOnTop(c, r, ml.optJSONObject("act")) }
            return
        }
        val ly0 = ty + th + 8f; val ly1 = inner.bottom - UiKit.STRIP - 4f
        val cw = 580f

        // which letter the paper shows: the cursor's (or the finger's) letter, else the open one, else the first
        val pointed = (cur ?: selected)?.takeIf { it.startsWith("mail ") }?.substringAfter("mail ")?.toIntOrNull()
        val inLetter = cur?.let { it.startsWith("mailtake ") || it.startsWith("mailmoney ") } == true
        val showI = when { inLetter -> openI; pointed != null -> pointed; openI > 0 -> openI; else -> letters.firstOrNull()?.optInt("i") ?: -1 }
        val hdr = letters.firstOrNull { it.optInt("i") == showI }

        // ---- THE INBOX (f-mailbox-look): the game's InboxFrame, a page of seven letters (INBOXITEMS_TO_DISPLAY) on its parchment,
        // "Page n of m" between Prev and Next under them. The page follows the controller's letter; a finger pages with the arrows.
        val sheet = RectF(inner.left + 4f, ly0, inner.left + 4f + cw, ly1)
        UiKit.mailSheet(c, sheet)
        val pages = max(1, (letters.size + PER_PAGE - 1) / PER_PAGE)
        val ci = letters.indexOfFirst { "mail ${it.optInt("i")}" == cur || "mail ${it.optInt("i")}" == selected && cur == null }
        if (ci >= 0 && cur != mailPageCur) { mailPageCur = cur; mailPage = ci / PER_PAGE }
        mailPage = mailPage.coerceIn(0, pages - 1)
        val pagerH = 78f
        val rowH = (sheet.height() - 20f - pagerH) / PER_PAGE
        for (k in mailPage * PER_PAGE until min(letters.size, (mailPage + 1) * PER_PAGE)) {
            val l = letters[k]
            val i = l.optInt("i")
            val y = sheet.top + 12f + (k - mailPage * PER_PAGE) * rowH
            val row = RectF(sheet.left + 16f, y, sheet.right - 16f, y + rowH - 6f)
            val opened = i == openI
            UiKit.mailItem(c, row, Icons.get(l.optInt("icon", 0).takeIf { it > 0 }), l.optString("sender", ""), l.optString("subject", ""),
                l.optDouble("days", 0.0).toFloat(), l.optBoolean("read") || opened, l.optInt("cod", 0) > 0,
                if (l.optInt("items", 0) > 0) l.optInt("qty1", 0) else 0, opened = opened)
            hits.add(row to "sel:mail $i")
            if (cur == "mail $i" || (cur == null && selected == "mail $i")) UiKit.focus(c, row)
        }
        if (letters.isEmpty()) c.drawText(Tr.t("No mail"), sheet.centerX(), sheet.top + 80f,
            UiKit.bodyPaint(30f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
        // Prev / Next and the page: the game's own arrows
        val py = sheet.bottom - pagerH / 2f - 6f
        val prev = RectF(sheet.left + 18f, py - 32f, sheet.left + 82f, py + 32f)
        val next = RectF(sheet.right - 82f, py - 32f, sheet.right - 18f, py + 32f)
        UiKit.tex(if (mailPage > 0) "page_prev" else "page_prev_off")?.let { c.drawBitmap(it, null, prev, pArt) }
        UiKit.tex(if (mailPage < pages - 1) "page_next" else "page_next_off")?.let { c.drawBitmap(it, null, next, pArt) }
        val pp = UiKit.bodyPaint(24f, Theme.gold)
        c.drawText(Tr.t("Prev"), prev.right + 8f, py + 9f, pp)
        c.drawText(Tr.t("Next"), next.left - 8f, py + 9f, UiKit.bodyPaint(24f, Theme.gold).apply { textAlign = Paint.Align.RIGHT })
        c.drawText(Tr.t("Page ${mailPage + 1} of $pages"), sheet.centerX(), py + 9f, UiKit.bodyPaint(24f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
        if (mailPage > 0) hits.add(prev to "mp:-")
        if (mailPage < pages - 1) hits.add(next to "mp:+")
        ml.optInt("more", 0).takeIf { it > 0 }?.let {
            c.drawText(Tr.t("$it more in the game"), sheet.centerX(), sheet.bottom - 6f, UiKit.bodyPaint(20f, Color.rgb(60, 40, 20)).apply { textAlign = Paint.Align.CENTER })
        }

        // ---- the letter: the game's paper beside the inbox
        val w = UiKit.letterPaper(c, RectF(inner.left + 4f + cw + 18f, ly0, inner.right - 6f, ly1))
        val bx = inner.right - 8f
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val busy = pendingCmd != null
        val es = entries()
        fun entry(cmd: String) = es.firstOrNull { it.cmd == cmd }
        if (hdr != null) {
            val lab = UiKit.inkPaint(26f)
            val gold = UiKit.inkPaint(26f).apply { color = Color.rgb(120, 66, 10) }
            val lw = w.width() - lab.measureText("Subject:") - 14f
            c.drawText(Tr.t("From:"), w.left, w.top + 30f, lab)
            c.drawText(Tr.t(fit(gold, hdr.optString("sender", ""), lw)), w.left + lab.measureText("From:") + 14f, w.top + 30f, gold)
            c.drawText(Tr.t("Subject:"), w.left, w.top + 70f, lab)
            c.drawText(Tr.t(fit(gold, hdr.optString("subject", ""), lw)), w.left + lab.measureText("Subject:") + 14f, w.top + 70f, gold)
            UiKit.divider(c, w.left, w.top + 92f, w.right, w.top + 92f)
        }
        val cod = (hdr?.optLong("cod", 0) ?: 0L)
        if (hdr != null && showI == openI && open != null) {
            // the open letter in full
            val text = prose(open.optString("body", ""))
            var ay = w.top + 110f
            if (text.isNotEmpty()) {
                val lay = StaticLayout.Builder.obtain(Tr.span(text), 0, Tr.span(text).length, TextPaint(UiKit.inkPaint(26f)), w.width().toInt())
                    .setLineSpacing(4f, 1f).build()
                c.save(); c.clipRect(w.left, ay, w.right, w.bottom - 260f)
                drawLayout(c, lay, w.left, ay); c.restore()
                ay += min(lay.height.toFloat(), w.bottom - 260f - ay)
            }
            val items = arr(open, "items")
            val money = hdr.optLong("money", 0)
            if (items.isNotEmpty() || money > 0) {
                ay += 34f
                c.drawText(Tr.t("Take Attachments:"), w.left, ay, UiKit.inkPaint(24f))
                ay += 16f
                val sz = 96f
                var ax = w.left + 18f
                for (it in items) {
                    val cmd = "mailtake $openI ${it.optInt("a")}"
                    val rr = RectF(ax, ay + 18f, ax + sz, ay + 18f + sz)
                    UiKit.slot(c, itemIcon(it), ax, ay + 18f, sz, count = it.optInt("count", 0))
                    hits.add(rr to (if (cod > 0) "why:This letter costs money (C.O.D.): pay it in the game" else "do:$cmd"))
                    if (cur == cmd) UiKit.focus(c, rr)
                    ax += sz + 52f
                }
                if (money > 0) {
                    val cmd = "mailmoney $openI"
                    val rr = RectF(ax, ay + 18f, ax + sz, ay + 18f + sz)
                    UiKit.slot(c, UiKit.tex("icon_junk"), ax, ay + 18f, sz)
                    val mw = UiKit.moneyWidth(money, 24f)
                    UiKit.money(c, money, ax + sz / 2f - mw / 2f, ay + 18f + sz + 36f, 24f, Theme.parchmentInk, shadow = false)
                    hits.add(rr to "do:$cmd")
                    if (cur == cmd) UiKit.focus(c, rr)
                }
                if (cod > 0) {
                    val cp = UiKit.inkPaint(24f)
                    val cyy = ay + 18f + sz + 70f
                    c.drawText(Tr.t("Cash on Delivery Amount:"), w.left, cyy, cp)
                    UiKit.money(c, cod, w.left + cp.measureText("Cash on Delivery Amount:") + 12f, cyy - 8f, 24f, Theme.parchmentInk, shadow = false)
                }
            }
            // the strip: Take (the attachment under the cursor, else the first) and Take All
            val takeCmd = cur?.takeIf { it.startsWith("mailtake ") || it.startsWith("mailmoney ") }
                ?: items.firstOrNull()?.let { "mailtake $openI ${it.optInt("a")}" }
                ?: if (money > 0) "mailmoney $openI" else null
            val tb = RectF(bx - 250f, cy - 55f, bx, cy + 56f)
            if (cod > 0) {
                c.drawText(Tr.t("Pay C.O.D. in the game"), bx - 520f, cy + 9f, UiKit.bodyPaint(24f, Theme.dim))
                UiKit.button(c, tb, "Take", "rev_a", UiKit.Button.DISABLED)
            } else {
                val te = takeCmd?.let { entry(it) }
                stripButton(c, tb, "Take", "go", te != null && te.slot >= 0, busy && pendingCmd == takeCmd, "rev_a")
                goCmd = te
                if (te == null) goWhy = "Nothing to take"
                val ae = entry("mailall $openI")
                if (ae != null && (items.isNotEmpty() || money > 0)) {
                    val ab = RectF(bx - 530f, cy - 55f, bx - 270f, cy + 56f)
                    stripButton(c, ab, "Take All", "do:mailall $openI", ae.slot >= 0, busy && pendingCmd == ae.cmd, "rev_x")
                }
            }
            resultLine(c, inner.left + 24f, bx - 560f, cy, now)
        } else {
            // a letter not opened: only what the inbox knows; A (or Open) opens it
            if (hdr != null) {
                val oe = entry("mail $showI")
                val ob = RectF(bx - 250f, cy - 55f, bx, cy + 56f)
                stripButton(c, ob, "Open", "go", oe != null && oe.slot >= 0, busy && MailRow.waiting(pendingCmd, oe?.cmd), "rev_a")
                goCmd = oe
            } else {
                c.drawText(Tr.t("No mail"), w.left, w.top + 30f, UiKit.inkPaint(26f))
            }
            // i167 (the user 2026-11-19: "there should be a button to open all of my mail"): Open All (X), the add-on's paced takes;
            // pressed again (or B) it stops. A letter with a COD charge is never opened by it
            val all = ml.optJSONObject("all")
            val oaCol = ml.optJSONObject("act")?.let { slotOf(it, "openall") } ?: -1
            val canAll = all != null || arr(ml, "mails").any { it.optLong("cod", 0) <= 0 && (it.optLong("money", 0) > 0 || it.optInt("items", 0) > 0) }
            val oab = RectF(bx - 530f, cy - 55f, bx - 270f, cy + 56f)
            // issue 782: Y = only the letters with this letter's item (Open All then takes those alone), Y again = every letter
            val only = ml.optJSONObject("only")
            val onb = RectF(bx - 810f, cy - 55f, bx - 550f, cy + 56f)
            val oc = MailRow.only(ml.optJSONObject("act"), showI, only != null)
            val canOnly = only != null || (hdr?.optInt("items", 0) ?: 0) > 0
            stripButton(c, onb, if (only != null) "Show all" else "Same item", when {
                oc == null -> "why:The game gave this no tap cell"
                canOnly -> "mailonly:$showI"
                else -> "why:No item in this letter" }, oc != null && canOnly && all == null, pendingCmd?.startsWith("mailonly") == true, "rev_y")
            stripButton(c, oab, if (all != null) "Stop" else if (only != null) "Open these" else "Open All", if (oaCol >= 0) "act:mailopenall|$oaCol" else "why:The game gave this no tap cell",
                oaCol >= 0 && canAll, all != null, "rev_x", id = "mailopenall")
            val am = ml.optJSONObject("allMsg")
            if (am != null && (noteText == null || now - noteAt >= NOTE_MS)) {
                val p = UiKit.bodyPaint(24f, if (am.optBoolean("ok")) Theme.gold else Theme.unusable)
                c.drawText(Tr.t(fit(p, am.optString("words"), bx - 834f - inner.left - 24f)), inner.left + 24f, cy + 8f, p)
            } else if (!resultLine(c, inner.left + 24f, bx - 834f, cy, now) && only != null) {
                val p = UiKit.bodyPaint(24f, Theme.gold)
                val n = " (${letters.size})"
                val room = bx - 834f - inner.left - 24f
                Icons.get(only.optInt("icon", 0).takeIf { it > 0 })?.let { c.drawBitmap(it, null, RectF(inner.left + 24f, cy - 24f, inner.left + 72f, cy + 24f), pArt) }
                c.drawText(fit(p, only.optString("n", ""), room - 60f - p.measureText(n)) + n, inner.left + 84f, cy + 8f, p)
            }
        }

        UiKit.windowFrame(c, r, "Mailbox", UiKit.tex("mm_mailbox"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
    }

    /** the inbox's page (the game's seven a page) and the cursor it was last moved for */
    private var mailPage = 0
    private var mailPageCur: String? = null

    // ---- SEND MAIL (f-inbox-send, 1.0.8): the game's SendMailFrame, read from the client. To and Subject on their boxes, the letter on
    // the game's paper, the money (Send Money or C.O.D., gold / silver / copper), the postage, up to 12 attachments; Clear and Send on
    // the strip. A box pressed (touch, or the controller's A) opens the Chat keyboard on it; what is typed shows in the box as it goes.

    /** a box of the form: its words (or the hint, dim), the caret while typed; touch = the add-on's cell; the cursor's gold box */
    private fun formBox(c: Canvas, box: RectF, value: String, hint: String, cmd: String, col: Int, field: String,
                        size: Float = 28f, digits: Boolean = false, glyph: String? = null) {
        UiKit.inputBox(c, box)
        val typing = kbField == field
        val shown = typedOr(field, value)
        val p = if (shown.isEmpty()) UiKit.bodyPaint(size, Theme.dim) else if (digits) UiKit.numberPaint(size, Color.WHITE) else UiKit.bodyPaint(size, Color.WHITE)
        val words = if (shown.isEmpty()) hint else shown
        val x = box.left + 18f
        // the words stop before the voice glyphs while they show (the field under the cursor, below)
        val glyphs = cur == cmd && !typing && field in VOICE_FIELDS && col >= 0 && VoiceUi.micShown(context)
        // Interact i179 (the user 12-02: "on the AH I want the Y glyph to be tied to the search bar"): the face button that opens this
        // box, at its right end while the controller is ours (as a strip button's glyph), not while it is typed nor while the cursor's own
        // A / mic glyphs show there; its press flashes the box
        val gs = minOf(40f, box.height() * 0.6f)
        val own = glyph?.takeIf { !typing && !glyphs && col >= 0 && cur != null }
        val maxW = box.width() - 36f - (if (glyphs) VoiceUi.glyphsWidth(gs, true) + 10f else 0f) - (if (own != null) gs + 10f else 0f)
        val by = box.centerY() - (p.ascent() + p.descent()) / 2f
        val kb = keyboard
        if (typing && kb != null) {
            // feat/text-input: the words around the caret, the selection (a reopened search box: all of it), the caret where the keys
            // go; a finger on the box places it (ChatKeyboard.fieldTouch)
            if (shown.isEmpty()) c.drawText(Tr.t(fit(p, hint, maxW)), x, by, p)
            kb.drawField(c, "box:$field", shown, x, by, p, maxW, box, box.top + 14f, box.bottom - 14f)
            redrawIn(500L)                 // the caret blinks while the box is typed
        } else c.drawText(Tr.t(fit(p, words, maxW)), x, by, p)
        if (col >= 0) hits.add(box to "act:$cmd|$col")
        if (own != null) UiKit.pad(c, own, box.right - 14f - gs / 2f, box.centerY(), gs)
        if (glyph != null && col >= 0 && !typing) glyphHits[Glyphs.key(glyph)] = "act:$cmd|$col"
        if (cur == cmd || typing) UiKit.focus(c, box)
        // the words field under the cursor: A with the keyboard, X with the microphone (the voice design); a finger on it = X
        if (glyphs) {
            val g = minOf(40f, box.height() * 0.6f)
            VoiceUi.boxGlyphs(c, box.right - 14f, box.centerY(), g, voice = true).mic
                ?.let { hits.add(it to "voice:$field|$cmd|$col") }
        }
    }

    private fun sendPage(c: Canvas, r: RectF, inner: RectF, top: Float, sd: JSONObject, act: JSONObject?, purse: Long, now: Long) {
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        val bot = inner.bottom - UiKit.STRIP - 8f
        val lab = UiKit.bodyPaint(26f, Theme.gold)
        // THE GAME'S SEND MAIL TAB (f-mailbox-look; Blizzard_MailFrame's SendMailFrame, its arrangement): To with the Postage at the
        // right, Subject under it, the letter on the game's stationery, the game's gold rule, the attachments (seven to a row, as
        // ATTACHMENTS_PER_ROW_SEND) with the money box beside them (Send Money / C.O.D., the gold / silver / copper boxes), Cancel and
        // Send on the strip.
        val x0 = inner.left + 16f; val x1 = inner.right - 16f
        val labW = 130f
        val rowH = 62f
        // ---- To, and the Postage
        c.drawText(Tr.t("To:"), x0, top + 8f + rowH / 2f + 9f, lab)
        val toBox = RectF(x0 + labW, top + 8f, x0 + labW + 430f, top + 8f + rowH)
        formBox(c, toBox, sd.optString("to"), "Name", "mailedit to", col("edit_to"), "mailto")
        val price = sd.optLong("price", 0)
        val cod = sd.optBoolean("cod")
        val dear = price + (if (cod) 0L else sd.optLong("money", 0)) > purse
        val pw = UiKit.moneyWidth(price, 28f)
        UiKit.money(c, price, x1, toBox.centerY(), 28f, if (dear) Theme.unusable else Theme.text, fromRight = true)
        c.drawText(Tr.t("Postage:"), x1 - pw - 14f, toBox.centerY() + 9f, UiKit.bodyPaint(26f, Theme.gold).apply { textAlign = Paint.Align.RIGHT })
        // ---- Subject
        val sy = top + 8f + rowH + 10f
        c.drawText(Tr.t("Subject:"), x0, sy + rowH / 2f + 9f, lab)
        val auto = sd.optString("autoSubject", "")
        formBox(c, RectF(x0 + labW, sy, x1, sy + rowH), sd.optString("subject"), auto.ifEmpty { "Subject" },
            "mailedit subject", col("edit_subject"), "mailsubject")
        // ---- the attachments and the money (bottom up, so the letter takes what is left)
        val n = max(1, sd.optInt("max", 12))
        val per = 7
        val sz = 78f; val gap = 12f
        val gridRows = (n + per - 1) / per
        val gridH = gridRows * sz + (gridRows - 1) * gap
        val gy = bot - gridH - 4f
        val ruleY = gy - 20f
        // ---- the letter on the game's stationery
        val paper = RectF(x0, sy + rowH + 14f, x1, ruleY - 10f)
        val w = UiKit.letterPaper(c, paper)
        val body = typedOr("mailbody", sd.optString("body"))
        if (body.isEmpty()) c.drawText(Tr.t("Write your letter here"), w.left, w.top + 30f, UiKit.inkPaint(26f).apply { color = Color.argb(140, 60, 40, 20) })
        else {
            val lay = StaticLayout.Builder.obtain(Tr.span(body), 0, Tr.span(body).length, TextPaint(UiKit.inkPaint(26f)), w.width().toInt()).setLineSpacing(4f, 1f).build()
            c.save(); c.clipRect(w); drawLayout(c, lay, w.left, w.top + 4f); c.restore()
        }
        if (kbField == "mailbody") redrawIn(500L)
        col("edit_body").takeIf { it >= 0 }?.let { hits.add(paper to "act:mailedit body|$it") }
        if (cur == "mailedit body" || kbField == "mailbody") UiKit.focus(c, paper, onPaper = true)
        // the letter under the cursor: A with the keyboard, X with the microphone, at the paper's top right (a finger on it = X)
        if (cur == "mailedit body" && kbField != "mailbody" && VoiceUi.micShown(context)) col("edit_body").takeIf { it >= 0 }?.let { bc ->
            VoiceUi.boxGlyphs(c, paper.right - 18f, paper.top + 34f, 40f, voice = true, onPaper = true).mic?.let { hits.add(it to "voice:mailbody|mailedit body|$bc") }
        }
        UiKit.divider(c, x0, ruleY, x1, ruleY)
        // the attachment slots: the game's empty slot, the item in it; the first empty one opens the bags
        val items = arr(sd, "items")
        val pc = col("pick")
        var placedPick = false
        for (k in 0 until n) {
            val x = x0 + (k % per) * (sz + gap)
            val y = gy + (k / per) * (sz + gap)
            val att = items.getOrNull(k)
            val rr = RectF(x, y, x + sz, y + sz)
            if (att != null) {
                UiKit.slot(c, itemIcon(att), x, y, sz, count = att.optInt("count", 0))
                val cmd = "maildetach ${att.optInt("k")}"
                val sl = slotOf(att)
                hits.add(rr to (if (sl >= 0) "act:$cmd|$sl" else "why:The game gave this no tap cell"))
                if (cur == cmd) UiKit.focus(c, rr)
            } else {
                UiKit.slot(c, null, x, y, sz)
                hits.add(rr to (if (pc >= 0) "act:mailpick on|$pc" else "why:The game gave this no tap cell"))
                if (!placedPick) {
                    placedPick = true
                    c.drawText(Tr.t("+"), rr.centerX(), rr.centerY() + 15f, UiKit.bodyPaint(44f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
                    if (cur == "mailpick on") UiKit.focus(c, rr)
                }
            }
        }
        // ---- the money box beside the attachments: the game's two radio buttons over its gold / silver / copper boxes
        val mx = x0 + per * (sz + gap) + 20f
        val hasItems = items.isNotEmpty()
        val radioY = gy + 22f
        val rSend = RectF(mx, radioY - 26f, mx + 210f, radioY + 26f)
        val rCod = RectF(mx + 220f, radioY - 26f, x1, radioY + 26f)
        UiKit.radio(c, rSend.left + 22f, radioY, 40f, !cod)
        // issue 733's side note: in French ("Envoyer de l'argent", ~215 px) the label ran into the C.O.D. radio; fitted to its 160 px
        c.drawText(fit(UiKit.bodyPaint(25f, Theme.gold), "Send Money", rSend.width() - 50f), rSend.left + 50f, radioY + 9f, UiKit.bodyPaint(25f, Theme.gold))
        UiKit.radio(c, rCod.left + 22f, radioY, 40f, cod)
        c.drawText(Tr.t("C.O.D."), rCod.left + 50f, radioY + 9f, UiKit.bodyPaint(25f, if (hasItems) Theme.gold else Theme.dim))
        col("money").takeIf { it >= 0 }?.let { hits.add(rSend to "act:mailcod off|$it") }
        if (hasItems) col("cod").takeIf { it >= 0 }?.let { hits.add(rCod to "act:mailcod on|$it") } else hits.add(rCod to "why:C.O.D. needs an attachment")
        if (cur == "mailcod off") UiKit.focus(c, rSend)
        if (cur == "mailcod on") UiKit.focus(c, rCod)
        val boxY = gy + gridH - 64f
        c.drawText(Tr.t(if (cod) "C.O.D. Amount:" else "Amount to Send:"), mx, boxY - 14f, UiKit.bodyPaint(24f, Theme.gold))
        val coinW = (x1 - mx - 2f * 10f) / 3f
        for ((i, f) in listOf("gold", "silver", "copper").withIndex()) {
            val b = RectF(mx + i * (coinW + 10f), boxY, mx + i * (coinW + 10f) + coinW, boxY + 60f)
            formBox(c, RectF(b.left, b.top, b.right - 38f, b.bottom), sd.optString(f), "0", "mailedit $f", col("edit_$f"), "mail$f", size = 26f, digits = true)
            UiKit.tex("coin_$f")?.let { coin -> c.drawBitmap(coin, null, RectF(b.right - 34f, b.centerY() - 15f, b.right - 4f, b.centerY() + 15f), pArt) }
        }

        // ---- the strip: why the letter cannot go yet (or the game's answer), Cancel, Send
        val why = if (sd.has("why")) sd.optString("why") else null
        val st = sd.optString("status", "")
        val busy = pendingCmd != null
        val sendB = RectF(bx - 250f, cy - 55f, bx, cy + 56f)
        val clearB = RectF(bx - 520f, cy - 55f, bx - 270f, cy + 56f)
        val sCol = col("send"); val cCol = col("clear")
        // i177: a mail box open with words: Send hands them over first, so the reason the letter cannot go yet (no name) waits for that
        val handsOver = InteractFieldKbd.mailCommits(kbField, kbText, "act:mailsend|$sCol")
        val sendOk = (why == null || handsOver) && sCol >= 0 && st != "sending" && st != "confirm"
        stripButton(c, sendB, "Send", if (sendOk) "act:mailsend|$sCol" else "why:${why ?: "The letter is on its way"}", sendOk,
            busy && pendingCmd == "mailsend", "rev_a", id = "mailsend")
        stripButton(c, clearB, "Cancel", if (cCol >= 0) "act:mailclear|$cCol" else "why:Nothing to clear", cCol >= 0,
            busy && pendingCmd == "mailclear", null, id = "mailclear")
        val shown = resultLine(c, inner.left + 24f, bx - 560f, cy, now)
        if (!shown) {
            val (words2, colour) = when (st) {
                "sending" -> "Sending..." to Theme.dim
                "sent" -> "Your letter was sent" to Theme.gold
                "failed" -> (sd.optString("err").ifEmpty { "The game did not send it" }) to Theme.unusable
                else -> (why ?: "") to Theme.dim
            }
            if (words2.isNotEmpty()) c.drawText(Tr.t(fit(UiKit.bodyPaint(24f, colour), words2, bx - 560f - inner.left - 24f)), inner.left + 24f, cy + 8f, UiKit.bodyPaint(24f, colour))
        }
    }

    /** the bags, to choose an attachment from: the game's soulbound items greyed (they cannot be mailed); B / Close puts it away */
    private fun bagPicker(c: Canvas, r: RectF, sd: JSONObject, act: JSONObject?) {
        hits.clear()
        UiKit.cover(c, r)
        val bags = arr(sd, "bags")
        // issue 733 (the owner's pick 12-19 "Quick bugs"; the player: "cropped on the right"): the box was sized for a 40 px margin a side,
        // but UiKit.dialog's own content pad is 70 * DIALOG (50.4 px) and the grid starts 30 px in from that, so the 8th column ran ~51 px
        // past the clip and under the dialog's edge art. Now the box is sized from that real pad (pickerCols), and a screen too narrow for
        // eight columns drops a column instead of cropping one.
        val sz = PICK_SZ; val gap = PICK_GAP
        val (per, w) = pickerCols(r.width())
        val rows = max(1, (bags.size + per - 1) / per)
        val h = min(r.height() - 120f, 150f + rows * (sz + gap) + 150f)
        val box = RectF(r.centerX() - w / 2f, r.top + 60f, r.centerX() + w / 2f, r.top + 60f + h)
        val inn = UiKit.dialog(c, box)
        c.drawText(Tr.t("Choose an attachment"), inn.left + 10f, inn.top + 40f, UiKit.bodyPaint(30f, Theme.gold))
        val gridTop = inn.top + 70f
        val view = RectF(inn.left, gridTop, inn.right, box.bottom - 150f)
        viewB = view; contentB = rows * (sz + gap)
        val ci = bags.indexOfFirst { "mailattach ${it.optInt("bag")} ${it.optInt("s")} ${it.optInt("id")}" == cur }
        if (ci >= 0) {
            val y = (ci / per) * (sz + gap)
            if (y < scrollB) scrollB = y else if (y + sz > scrollB + view.height()) scrollB = y + sz - view.height()
        }
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - view.height()))
        c.save(); c.clipRect(view)
        for ((k, b) in bags.withIndex()) {
            val x = inn.left + PICK_IN + (k % per) * (sz + gap)
            val y = gridTop + (k / per) * (sz + gap) - scrollB
            if (y + sz < view.top || y > view.bottom) continue
            val cmd = "mailattach ${b.optInt("bag")} ${b.optInt("s")} ${b.optInt("id")}"
            val bound = b.optBoolean("bound") || b.optBoolean("locked")
            UiKit.slot(c, itemIcon(b), x, y, sz, count = b.optInt("n", 0), dim = bound)
            val rr = RectF(x, max(y, view.top), x + sz, min(y + sz, view.bottom))
            val sl = slotOf(b)
            hits.add(rr to when { b.optBoolean("bound") -> "why:Soulbound items cannot be mailed"; b.optBoolean("locked") -> "why:That item is locked"
                sl >= 0 -> "act:$cmd|$sl"; else -> InteractRows.second(b)?.let { "bag2:${it.first}|${it.second}|$cmd" } ?: "why:The game gave this no tap cell" })
            if (cur == cmd) UiKit.focus(c, RectF(x, y, x + sz, y + sz))
        }
        c.restore()
        if (bags.isEmpty()) c.drawText(Tr.t("Your bags are empty"), inn.left + 30f, gridTop + 50f, UiKit.bodyPaint(26f, Theme.dim))
        val cur0 = bags.firstOrNull { "mailattach ${it.optInt("bag")} ${it.optInt("s")} ${it.optInt("id")}" == cur }
        cur0?.let { c.drawText(Tr.t(fit(UiKit.bodyPaint(26f, Theme.quality(it.optInt("q", 1))), it.optString("name", ""), inn.width() - 40f)),
            inn.left + 20f, box.bottom - 120f, UiKit.bodyPaint(26f, Theme.quality(it.optInt("q", 1)))) }
        val off = act?.let { slotOf(it, "unpick") } ?: -1
        val cb = RectF(box.centerX() - 190f, box.bottom - 100f, box.centerX() + 190f, box.bottom - 10f)
        stripButton(c, cb, "Close", if (off >= 0) "act:mailpick off|$off" else "why:Press ${Glyphs.name("b")}", true, false, UiKit.backGlyph(), always = true)
    }

    /**
     * THE USER'S PICK (1.0.8, "Confirm on the top"): money or items to someone not a friend or guildmate stop at the game's own secure
     * dialog on the top screen; no add-on may answer it. The controller is the game's meanwhile; Done (a touch) brings the bottom
     * screen back if it was cancelled there. A letter that went says so by itself.
     */
    private fun confirmOnTop(c: Canvas, r: RectF, act: JSONObject?) {
        hits.clear()
        UiKit.cover(c, r)
        val box = RectF(r.centerX() - 520f, 200f, r.centerX() + 520f, 200f + 430f)
        val inn = UiKit.dialog(c, box)
        val tp = UiKit.bodyPaint(34f, Theme.gold).apply { textAlign = Paint.Align.CENTER }
        c.drawText(Tr.t("Confirm on the top screen"), inn.centerX(), inn.top + 50f, tp)
        val words = "The game asks before sending money or items to someone who is not on your friends list or in your guild. " +
            "Use the controller or touch on the top screen to confirm or cancel."
        val lay = layout(words, UiKit.bodyPaint(26f, Color.WHITE), (inn.width() - 40f).toInt(), 4f)
        drawLayout(c, lay, inn.left + 20f, inn.top + 90f)
        val res = act?.let { slotOf(it, "resume") } ?: -1
        val db = RectF(box.centerX() - 190f, box.bottom - 140f, box.centerX() + 190f, box.bottom - 30f)
        stripButton(c, db, "Done", if (res >= 0) "act:mailresume|$res" else "why:Waiting for the game", res >= 0, false, null, always = true)
    }

    // ---- the AUCTION HOUSE, step 1: browse and buy (UI Art's AUCTION_SPEC, art-kit 0c0f6cb; user 2026-09-30 "Yes, build it")
    // Categories down the left (the game's tree, the browsed path open in place); on the right the results, a commodity's
    // price tiers with its quantity, or an item's listings; the game's buy box over it all while a purchase is armed.

    /**
     * THE GAME'S CONFIRM BOX over the auction house (1.0.9): [title], the [lines] in their colours, the [money] rows (a label, the coins),
     * Accept ([yesHit]: A) and Cancel ([noHit]: B). Nothing under it takes a touch meanwhile.
     */
    private fun ahConfirm(c: Canvas, r: RectF, title: String, lines: List<Pair<String, Int>>, money: List<Pair<String, Long>>,
                          yesWord: String, yesHit: String, noHit: String, yesGlyph: String = "rev_a", yesOn: Boolean = !yesHit.startsWith("why:")) {
        hits.clear()
        UiKit.cover(c, r)
        val w = 960f
        val h = 150f + lines.size * 46f + money.size * 52f + 150f
        val d = RectF(r.centerX() - w / 2f, r.top + max(150f, (r.height() - h) / 2f - 60f), r.centerX() + w / 2f, 0f)
        d.bottom = d.top + h
        val inn = UiKit.dialog(c, d)
        c.drawText(Tr.t(title), inn.centerX(), inn.top + 46f, UiKit.bodyPaint(34f, Theme.gold).apply { textAlign = Paint.Align.CENTER })
        var y = inn.top + 104f
        for ((t, colour) in lines) {
            val p = UiKit.bodyPaint(28f, colour).apply { textAlign = Paint.Align.CENTER }
            c.drawText(Tr.t(fit(p, t, inn.width() - 40f)), inn.centerX(), y, p); y += 46f
        }
        y += 6f
        for ((label, v) in money) {
            c.drawText(Tr.t("$label:"), inn.centerX() - 20f, y + 10f, UiKit.bodyPaint(27f, Theme.gold).apply { textAlign = Paint.Align.RIGHT })
            UiKit.money(c, v, inn.centerX() + 10f, y, 30f)
            y += 52f
        }
        val bw = 330f; val bh = 104f
        val yes = RectF(inn.centerX() - 14f - bw, d.bottom - 40f - bh, inn.centerX() - 14f, d.bottom - 40f)
        val no = RectF(inn.centerX() + 14f, yes.top, inn.centerX() + 14f + bw, yes.bottom)
        stripButton(c, yes, yesWord, yesHit, yesOn, pendingCmd != null, yesGlyph, always = true)
        stripButton(c, no, "Cancel", noHit, true, false, UiKit.backGlyph(), always = true)
    }

    /**
     * THE SELL TAB (1.0.9; the user's "Yes, build it": post from the bags, the game's way). The game's Sell frame, read from the client:
     * your bags' sellable items down the left (the game takes them by drag; here they are listed); the chosen one's form in the middle
     * (Quantity with X / Y and Max, "Buyout only" and the Bid for an item, the price's gold / silver / copper, 12 / 24 / 48 h, the
     * Deposit, the Total); the game's current listings for it on the right (its own lowest price fills the form until one is typed).
     * Post (A) arms it: the confirm with the deposit; A again posts. A second word the game wants is its own dialog (mirrored).
     */
    private fun sellPage(c: Canvas, r: RectF, inner: RectF, au: JSONObject, act: JSONObject?, by0: Float, by1: Float, strip: RectF,
                         now: Long, name: String) {
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        fun hitOf(cmd: String, k: String) = col(k).let { if (it >= 0) "act:$cmd|$it" else "why:The game gave this no tap cell" }
        val sl = au.optJSONObject("sell") ?: JSONObject()
        val item = sl.optJSONObject("item")
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        // ---- your bags, down the left
        val left = RectF(inner.left + 4f, by0, inner.left + 334f, by1)
        UiKit.ahPanel(c, left, "ah_bg_categories")
        c.drawText(Tr.t("Your bags"), left.left + 18f, left.top + 36f, UiKit.bodyPaint(24f, Theme.gold))
        val bags = arr(sl, "bags")
        val view = RectF(left.left, left.top + 52f, left.right, left.bottom - 4f)
        // i167 (the user 2026-11-19: "Instead of an item list let's show a grid with collapsible bags"): the Bags room's slot tiles, a header
        // per bag (A or a touch folds it), the add-on's own column count (AH.SCOLS: its cursor walks exactly these rows). The scroll is
        // the view's own and only follows the cursor, so a post never sends it back to the top
        // issue 590: the items the game refuses (greyed, the game's reason), and a scroll bar when the grid is taller than the panel
        val refused = arr(sl, "no")
        val gcols = sl.optInt("cols", AhSellGrid.COLS)
        var cells = AhSellGrid.layout(bags, arr(sl, "groups"), gcols, view.width(), refused)
        if (AhSellGrid.height(cells) > view.height() + 2f) cells = AhSellGrid.layout(bags, arr(sl, "groups"), gcols, view.width() - AhSellGrid.BAR_W, refused)
        viewB = view; contentB = AhSellGrid.height(cells)
        val ci = cells.indexOfFirst { it.cmd == cur }
        if (ci >= 0 && cur != shownCatCur) {
            shownCatCur = cur
            scrollB = AhSellGrid.follow(AhSellGrid.followBox(cells, ci, view.height()), scrollB, view.height())   // issue 590: its greyed tiles too
        }
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - view.height()))
        val chosen = item?.let { "ahsitem ${it.optInt("bag")} ${it.optInt("s")} ${it.optInt("id")}" }
        c.save(); c.clipRect(view)
        var curBox: RectF? = null
        for (cell in cells) {
            val rr = RectF(view.left + cell.box.left, view.top + cell.box.top - scrollB, view.left + cell.box.right, view.top + cell.box.bottom - scrollB)
            if (rr.bottom < view.top || rr.top > view.bottom) continue
            val hr = RectF(rr.left, max(rr.top, view.top), rr.right, min(rr.bottom, view.bottom))
            val o = cell.o
            val s0 = slotOf(o)
            if (cell.head) {
                bagHead(c, rr, o)
                hits.add(hr to if (s0 >= 0) "act:${cell.cmd}|$s0" else "why:The game gave this no tap cell")
                if (cur == cell.cmd) UiKit.focus(c, rr)
            } else if (cell.no != null) {
                // issue 590: greyed, its word along the bottom; a touch says the game's reason (never picked: the game refuses it)
                val shown = JSONObject().put("quality", o.optInt("q", 1)).put("count", o.optInt("n", 1)).put("id", o.optInt("id"))
                if (o.has("icon")) shown.put("icon", o.optInt("icon"))
                BagsView.drawSlot(c, rr, shown, bagPaints, dimmed = true)
                val wp = UiKit.bodyPaint(15f, Theme.dim).apply { textAlign = Paint.Align.CENTER }
                pFill.style = Paint.Style.FILL; pFill.color = Color.argb(170, 0, 0, 0)
                c.drawRect(rr.left + 3f, rr.bottom - 22f, rr.right - 3f, rr.bottom - 3f, pFill)
                c.drawText(fit(wp, AhSellGrid.noWord(cell.no), rr.width() - 8f), rr.centerX(), rr.bottom - 8f, wp)
                hits.add(hr to "why:${AhSellGrid.noWhy(cell.no)}")
            } else {
                val shown = JSONObject().put("quality", o.optInt("q", 1)).put("count", o.optInt("n", 1)).put("id", o.optInt("id"))
                    .put("locked", o.optBoolean("locked"))
                if (o.has("icon")) shown.put("icon", o.optInt("icon"))
                BagsView.drawSlot(c, rr, shown, bagPaints, selected = cell.cmd == chosen)
                hits.add(hr to when {
                    o.optBoolean("locked") -> "why:That item is locked"; s0 >= 0 -> "act:${cell.cmd}|$s0"
                    else -> InteractRows.second(o)?.let { "bag2:${it.first}|${it.second}|${cell.cmd}" } ?: "why:The game gave this no tap cell" })
                if (cur == cell.cmd) curBox = rr
            }
        }
        curBox?.let { UiKit.slotFocus(c, it) }
        c.restore()
        AhSellGrid.bar(scrollB, contentB, view.height())?.let { (from, to) ->
            UiKit.scrollBar(c, RectF(view.right - 14f, view.top, view.right - 2f, view.bottom), from, to)
        }
        if (bags.isEmpty() && refused.isEmpty()) {
            val lay = layout("Nothing in your bags can be sold at auction", UiKit.bodyPaint(24f, Theme.dim), (left.width() - 36f).toInt(), 4f)
            drawLayout(c, lay, left.left + 18f, view.top + 20f)
        }
        // ---- the form, in the middle
        val f = RectF(left.right + 12f, by0, left.right + 12f + 470f, by1)
        UiKit.ahPanel(c, f, "ah_bg_commodities")
        val mk = RectF(f.right + 12f, by0, inner.right - 4f, by1)
        UiKit.ahPanel(c, mk, "ah_bg_market")
        val lab = UiKit.bodyPaint(25f, Theme.gold)
        val postB = RectF(bx - 250f, cy - 55f, bx, cy + 56f)
        val why = if (sl.has("why")) sl.optString("why") else null
        val st = sl.optString("status", "")
        if (item == null) {
            val lay = layout("Choose an item from your bags to sell it", UiKit.bodyPaint(27f, Theme.dim), (f.width() - 60f).toInt(), 6f)
            drawLayout(c, lay, f.left + 30f, f.top + 80f)
            stripButton(c, postB, "Post", "why:Choose an item to sell", false, false, POST_GLYPH, id = "ahspost")
        } else {
            val commodity = item.optBoolean("commodity")
            UiKit.ahItemHeader(c, RectF(f.left + 10f, f.top + 10f, f.right - 10f, f.top + 120f), itemIcon(item),
                item.optString("name", ""), Theme.quality(item.optInt("q", 1)))
            var y = f.top + 140f
            val gl = cur != null
            // Quantity: Y / X (- / +; Interact i171, the user's ruling: Y is the left button on the Nintendo layout), A or a touch on the number = the game's Max
            val q = sl.optInt("qty", 1); val mx = sl.optInt("max", 1)
            if (mx > 1) {
                val qy = y + 40f
                c.drawText(Tr.t("Quantity"), f.left + 24f, qy + 10f, lab)
                UiKit.square(c, "minus", f.left + 236f, qy, 72f, if (q > 1) UiKit.Button.UP else UiKit.Button.DISABLED, AhQty.LESS_GLYPH.takeIf { gl })
                c.drawText(Tr.t(q.toString()), f.left + 313f, qy + 12f, UiKit.numberPaint(32f, Color.WHITE).apply { textAlign = Paint.Align.CENTER })
                UiKit.square(c, "plus", f.left + 390f, qy, 72f, if (q < mx) UiKit.Button.UP else UiKit.Button.DISABLED, AhQty.MORE_GLYPH.takeIf { gl }, glyphRight = true)
                if (q > 1) hits.add(RectF(f.left + 192f, qy - 44f, f.left + 280f, qy + 44f) to hitOf("ahsqty less", "sq_less"))
                if (q < mx) hits.add(RectF(f.left + 346f, qy - 44f, f.left + 434f, qy + 44f) to hitOf("ahsqty more", "sq_more"))
                hits.add(RectF(f.left + 282f, qy - 40f, f.left + 344f, qy + 40f) to hitOf("ahsqty max", "sq_max"))
                c.drawText(Tr.t("of $mx"), f.left + 313f, qy + 50f, UiKit.bodyPaint(18f, Theme.dim).apply { textAlign = Paint.Align.CENTER })
                if (cur == "ahsq") UiKit.focus(c, RectF(f.left + 12f, qy - 46f, f.right - 12f, qy + 52f))
                y += 104f
            }
            // an item: the game's "Buyout only" box; unchecked, the Bid too
            val bidOn = sl.optBoolean("bidOn")
            if (!commodity) {
                val ry = y + 28f
                UiKit.check(c, f.left + 44f, ry, 40f, !bidOn)
                c.drawText(Tr.t(sl.optString("boWord", "Buyout only")), f.left + 76f, ry + 9f, lab)
                val rr = RectF(f.left + 12f, ry - 28f, f.right - 12f, ry + 28f)
                hits.add(rr to hitOf("ahsbo", "sbo"))
                if (cur == "ahsbo") UiKit.focus(c, rr)
                y += 64f
            }
            val copper = sl.optBoolean("copper")
            fun moneyRow(label: String, v: Long, pre: String) {
                c.drawText(Tr.t(label), f.left + 24f, y + 22f, lab)
                val parts = listOf("g" to (v / 10000), "s" to ((v / 100) % 100), "c" to (v % 100)).filter { it.first != "c" || copper }
                val x0 = f.left + 24f; val x1 = f.right - 20f
                val w = (x1 - x0 - (parts.size - 1) * 10f) / parts.size
                for ((i, pv) in parts.withIndex()) {
                    val (k, n) = pv
                    val b = RectF(x0 + i * (w + 10f), y + 34f, x0 + i * (w + 10f) + w, y + 92f)
                    formBox(c, RectF(b.left, b.top, b.right - 38f, b.bottom), if (n > 0) n.toString() else "", "0", "ahsedit $pre$k",
                        col("se_$pre$k"), "ahs$pre$k", size = 26f, digits = true)
                    val coin = when (k) { "g" -> "coin_gold"; "s" -> "coin_silver"; else -> "coin_copper" }
                    UiKit.tex(coin)?.let { bm -> c.drawBitmap(bm, null, RectF(b.right - 34f, b.centerY() - 15f, b.right - 4f, b.centerY() + 15f), pArt) }
                }
                y += 104f
            }
            if (!commodity && bidOn) moneyRow("Bid Price", sl.optLong("bid", 0), "b")
            moneyRow(if (commodity) "Unit Price" else "Buyout Price", sl.optLong("unit", 0), "p")
            // the duration: the game's three
            val durs = sl.optJSONArray("durs")
            val dur = sl.optInt("dur", 2)
            c.drawText(Tr.t("Duration"), f.left + 24f, y + 22f, lab)
            val dw = (f.width() - 40f) / 3f
            for (k in 1..3) {
                val rr = RectF(f.left + 20f + (k - 1) * dw, y + 36f, f.left + 20f + k * dw, y + 84f)
                UiKit.radio(c, rr.left + 22f, rr.centerY(), 36f, dur == k)
                c.drawText(Tr.t(fit(UiKit.bodyPaint(22f, Color.WHITE), durs?.optString(k - 1) ?: "${12 * (1 shl (k - 1))} Hours", dw - 50f)),
                    rr.left + 46f, rr.centerY() + 8f, UiKit.bodyPaint(22f, Color.WHITE))
                hits.add(rr to hitOf("ahsdur $k", "sd_$k"))
                if (cur == "ahsdur $k") UiKit.focus(c, rr)
            }
            y += 100f
            // the deposit and the total, the game's two lines
            val dep = sl.optLong("deposit", 0)
            c.drawText(Tr.t("Deposit"), f.left + 24f, y + 10f, lab)
            UiKit.money(c, dep, f.right - 24f, y, 28f, if (dep <= au.optLong("money", 0)) Theme.text else Theme.unusable, fromRight = true)
            y += 48f
            c.drawText(Tr.t("Total Price"), f.left + 24f, y + 10f, lab)
            UiKit.money(c, sl.optLong("total", 0), f.right - 24f, y, 30f, fromRight = true)
            val canPost = why == null && st != "posting" && st != "warn"
            // i168: Start is Post (the user's pick "Start / Menu"; X / Y stay the quantity, A the fields); the cursor may rest on it greyed
            stripButton(c, postB, "Post", if (canPost) hitOf("ahspost", "spost") else "why:${why ?: "One moment"}", canPost,
                pendingCmd == "ahspost", POST_GLYPH, id = "ahspost")
            // ---- the listings now, on the right (the game's own search for this item)
            val rows = arr(sl, "listings")
            UiKit.ahHeader(c, mk.left + 10f, mk.right - 10f, mk.top + 30f,
                listOf((if (commodity) "Unit Price" else "Buyout") to mk.left + 24f, (if (commodity) "Available" else "Qty") to -(mk.right - 24f)))
            var ly = mk.top + 66f
            for ((k, row) in rows.withIndex()) {
                val rr = RectF(mk.left + 8f, ly, mk.right - 8f, ly + 54f)
                if (rr.bottom > mk.bottom - 4f) break
                UiKit.ahRowGround(c, rr, k % 2 == 1)
                val pr = row.optLong("price", 0)
                if (pr > 0) UiKit.money(c, pr, rr.left + 14f, rr.centerY(), 25f)
                else c.drawText(Tr.t("Bid only"), rr.left + 14f, rr.centerY() + 8f, UiKit.bodyPaint(22f, Theme.dim))
                val cp = UiKit.numberPaint(24f, if (row.optBoolean("mine")) Theme.gold else Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t((if (row.optBoolean("mine")) "Yours  " else "") + row.optInt("count", 0)), rr.right - 14f, rr.centerY() + 9f, cp)
                ly += 58f
            }
            if (rows.isEmpty()) {
                val lay = layout("No one else is selling this right now", UiKit.bodyPaint(23f, Theme.dim), (mk.width() - 40f).toInt(), 4f)
                drawLayout(c, lay, mk.left + 20f, mk.top + 80f)
            }
        }
        // ---- the strip: the game's word on the last post, or why it can't go yet; Back; Post
        UiKit.hints(c, postB.left - 20f, cy, UiKit.backGlyph() to "Back")
        if (!resultLine(c, inner.left + 24f, postB.left - 200f, cy, now)) {
            val msg = sl.optJSONObject("msg")
            val (words, colour) = when {
                st == "warn" -> "Answer the game's message" to Theme.gold
                st == "posting" || sl.optBoolean("posting") -> "Posting..." to Theme.dim
                st == "failed" -> "The game did not post it" to Theme.unusable
                msg != null -> msg.optString("words") to (if (msg.optBoolean("ok")) Theme.gold else Theme.unusable)
                item != null && why != null -> why to Theme.dim
                else -> "" to Theme.dim
            }
            if (words.isNotEmpty()) c.drawText(Tr.t(fit(UiKit.bodyPaint(24f, colour), words, postB.left - 220f - inner.left)), inner.left + 24f, cy + 8f,
                UiKit.bodyPaint(24f, colour))
        }
        UiKit.windowFrame(c, r, name, UiKit.tex("mm_auctioneer"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
        // ---- Post armed: the confirm, with the deposit (the user's ask)
        if (item != null && sl.optBoolean("armed")) {
            val commodity = item.optBoolean("commodity")
            val durs = sl.optJSONArray("durs")
            val money = ArrayList<Pair<String, Long>>()
            if (commodity) money.add("Unit Price" to sl.optLong("unit", 0))
            else {
                if (sl.optBoolean("bidOn") && sl.optLong("bid", 0) > 0) money.add("Bid" to sl.optLong("bid", 0))
                if (sl.optLong("unit", 0) > 0) money.add("Buyout" to sl.optLong("unit", 0))
            }
            money.add("Total Price" to sl.optLong("total", 0))
            money.add("Deposit" to sl.optLong("deposit", 0))
            val q = sl.optInt("qty", 1)
            ahConfirm(c, r, "Post Auction", listOf((item.optString("name", "") + if (q > 1) "  x$q" else "") to Theme.quality(item.optInt("q", 1)),
                (durs?.optString(sl.optInt("dur", 2) - 1) ?: "") to Theme.dim), money,
                // i167: the confirm's Post is its own touch key (the strip's Post waits for its answer under the same command)
                "Post", hitOf("ahspost", "spost").let { if (it.startsWith("act:")) "$it|confirm" else it }, act?.let { slotOf(it, "back") }?.takeIf { it >= 0 }?.let { "act:ahback|$it" } ?: "why:Press ${Glyphs.name("b")}",
                // the user on 1502: "the second post button prompt is staying grayed out, it should just be colored" and "should also
                // prompt with A": the confirm's Post is always the coloured red button while it is up (the add-on armed it, so it can
                // post), with A's glyph - A posts (the cursor starts on it), Start still posts quietly, B cancels
                yesGlyph = "rev_a", yesOn = true)
        }
    }

    /** i167: a bag's header in the Sell grid: the fold arrow (down open, right folded), its name, how many can be sold */
    private fun bagHead(c: Canvas, r: RectF, g: JSONObject) {
        UiKit.ahRowGround(c, r, false)
        val shut = g.optBoolean("shut")
        val ax = r.left + 20f; val ay = r.centerY()
        val path = android.graphics.Path()
        if (shut) { path.moveTo(ax - 6f, ay - 9f); path.lineTo(ax + 7f, ay); path.lineTo(ax - 6f, ay + 9f) }
        else { path.moveTo(ax - 9f, ay - 6f); path.lineTo(ax + 9f, ay - 6f); path.lineTo(ax, ay + 7f) }
        path.close()
        pFill.color = Theme.gold; c.drawPath(path, pFill)
        val np = UiKit.bodyPaint(23f, Theme.gold)
        val cp = (if (g.optInt("x", 0) > 0) UiKit.bodyPaint(19f, Theme.dim) else UiKit.numberPaint(22f, Theme.dim)).apply { textAlign = Paint.Align.RIGHT }
        val n = Tr.t(AhSellGrid.headCount(g))                           // issue 590: "2 · 4 can't sell" when the game refuses some
        c.drawText(Tr.t(fit(np, g.optString("name", ""), r.width() - 70f - cp.measureText(n))), r.left + 38f, r.centerY() - (np.ascent() + np.descent()) / 2f, np)
        c.drawText(n, r.right - 12f, r.centerY() - (cp.ascent() + cp.descent()) / 2f, cp)
    }

    private fun timeWord(n: Int) = when (n) { 0 -> "Short"; 1 -> "Medium"; 2 -> "Long"; 3 -> "Very Long"; else -> "" }

    private fun auctionWindow(c: Canvas, r: RectF, au: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val act = au.optJSONObject("act")
        val tabId = au.optString("tab", "browse")
        val owned = tabId == "owned"
        val purse = au.optLong("money", 0)
        val busy = pendingCmd != null
        val ty = r.top + 94f; val th = 108f
        val e = UiKit.TAB_END_W           // L and R on the row's outsides, always (the user, 15 Oct)
        // 1.0.9: the game's three tabs, Buy | Sell | Auctions (the vendor's spans); the open one stands taller
        val spans = listOf(Triple("browse", "Buy", 176f to 366f), Triple("sell", "Sell", 362f to 552f), Triple("owned", "Auctions", 548f to 798f))
        for ((id, label, xs) in spans) {
            val on = tabId == id
            val tr = RectF(xs.first + e, ty + (if (on) 4f else 12f), xs.second + e, ty + th)
            // the tab cursor is the kit's (LATER 19: the tab lit soft gold, its own edge traced), never the gold box on a tab
            UiKit.tab(c, tr, label, on, if (id == "owned") au.optInt("nOwned", 0) else 0, cursor = cur == "ahtab $id")
            act?.let { slotOf(it, id) }?.let { if (it >= 0) hits.add(tr to "act:ahtab $id|$it") }
        }
        val ta = RectF(548f + e, ty + 12f, 798f + e, ty + th)
        UiKit.tabEnds(c, RectF(176f + e, ty + 12f, 366f + e, ty + th), ta)
        pFill.color = Color.rgb(96, 80, 50)
        c.drawRect(inner.left - 6f, ty + th, inner.right + 6f, ty + th + 2f, pFill)
        val pm = UiKit.bodyPaint(22f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
        val wordsR = inner.right - 16f - UiKit.moneyWidth(purse, 30f) - 14f        // the words before the coins, measured
        if (wordsR - UiKit.bodyPaint(22f, Theme.dim).measureText("Your money") > ta.right + e + 8f) c.drawText(Tr.t("Your money"), wordsR, ty + th / 2f + 14f, pm)
        UiKit.money(c, purse, inner.right - 16f, ty + th / 2f + 6f, 30f, fromRight = true)
        val by0 = ty + th + 10f; val by1 = inner.bottom - UiKit.STRIP - 6f
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        val es = entries()
        fun entry(cmd: String) = es.firstOrNull { it.cmd == cmd }
        val name = au.optJSONObject("npc")?.optString("name", "")?.takeIf { it.isNotEmpty() } ?: "Auction House"

        if (tabId == "sell") { sellPage(c, r, inner, au, act, by0, by1, strip, now, name); return }
        if (owned) {
            // ---- your auctions, read only
            val t = RectF(inner.left + 4f, by0, inner.right - 4f, by1)
            UiKit.ahPanel(c, t, "ah_bg_auctions")
            sortHeads(c, t.top + 30f, au, "owned", listOf(Head("Item", t.left + 100f, "Name"), Head("Bid", -(t.right - 470f), "Bid"),
                Head("Buyout", -(t.right - 250f), "Buyout"), Head("Time Left", -(t.right - 24f), "TimeRemaining")))
            val rows = arr(au, "owned")
            val view = RectF(t.left, t.top + 58f, t.right, t.bottom - 4f)
            viewA = view; contentA = rows.size * 84f
            scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))
            follow(rows.indexOfFirst { "ahown ${it.optInt("i")}" == cur }, 84f, view.height())
            c.save(); c.clipRect(view)
            for ((k, o) in rows.withIndex()) {
                val row = RectF(t.left + 8f, view.top + 4f + k * 84f - scrollA, t.right - 8f, view.top + 4f + k * 84f - scrollA + 78f)
                UiKit.ahRowGround(c, row, k % 2 == 1)
                UiKit.slot(c, itemIcon(o), row.left + 14f, row.top + 10f, 58f, count = o.optInt("count", 0))
                val np = UiKit.bodyPaint(26f, Theme.quality(o.optInt("q", 1)))
                c.drawText(Tr.t(fit(np, o.optString("name", ""), row.width() - 600f)), row.left + 92f, row.centerY() - (np.ascent() + np.descent()) / 2f, np)
                o.optLong("bid", 0).takeIf { it > 0 }?.let { UiKit.money(c, it, row.right - 470f, row.centerY(), 25f, Theme.dim, fromRight = true) }
                o.optLong("price", 0).takeIf { it > 0 }?.let { UiKit.money(c, it, row.right - 250f, row.centerY(), 25f, fromRight = true) }
                val sold = o.optInt("status", 0) == 1
                val tp = UiKit.bodyPaint(24f, if (sold) Color.rgb(32, 255, 32) else Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t(if (sold) "Sold" else timeWord(o.optInt("left", -1))), row.right - 16f, row.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
                // 1.0.9: a touch on one of yours cancels it (armed first: the game's confirm), as A does
                val sl = slotOf(o)
                val hr = RectF(row.left, max(row.top, view.top), row.right, min(row.bottom, view.bottom))
                if (hr.height() > 0f) hits.add(hr to when { sold -> "why:That one has sold"; !o.optBoolean("can") -> "why:The game won't cancel this one"
                    sl >= 0 -> "act:ahcancel ${o.optInt("i")}|$sl"; else -> "why:The game gave this no tap cell" })
                if (cur == "ahown ${o.optInt("i")}") UiKit.focus(c, row)
            }
            c.restore()
            if (rows.isEmpty()) c.drawText(Tr.t("You have no auctions"), t.left + 24f, t.top + 100f, UiKit.bodyPaint(26f, Theme.dim))
            UiKit.hints(c, inner.right - 16f, cy, UiKit.backGlyph() to "Back", "rev_a" to "Cancel Auction")
            resultLine(c, inner.left + 24f, bx - 520f, cy, now)
            UiKit.windowFrame(c, r, name, UiKit.tex("mm_auctioneer"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
            // 1.0.9: a Cancel armed: the game's CANCEL_AUCTION box (its words, its cost when there is one), A again cancels
            au.optJSONObject("cancel")?.let { cc ->
                val i = cc.optInt("i")
                val o = rows.firstOrNull { it.optInt("i") == i }
                val sl = o?.let { slotOf(it) } ?: -1
                val cost = cc.optLong("cost", 0)
                ahConfirm(c, r, "Cancel Auction", listOfNotNull(o?.let { it.optString("name", "") to Theme.quality(it.optInt("q", 1)) },
                    cc.optString("words") to Color.WHITE), if (cost > 0) listOf("Cost" to cost) else emptyList(),
                    "Accept", if (sl >= 0) "act:ahcancel $i|$sl" else "why:The game gave this no tap cell",
                    act?.let { slotOf(it, "back") }?.takeIf { it >= 0 }?.let { "act:ahback|$it" } ?: "why:Press ${Glyphs.name("b")}")
            }
            return
        }

        // 1.0.8: THE GAME'S SEARCH BAR (f-auction-house): the search box, Filter, Search. feat/text-input (the user 2026-12-07: "we whould
        // move the search bar in the AH to be above the reset, its so awkward to get to right now"): the bar runs across the window's
        // top, its box straight over Reset, so it is the first stop under the tabs for the D-pad (Interact i183) and for a finger
        searchBar(c, RectF(inner.left + 4f, by0, inner.right - 4f, by0 + 84f), au, act)
        // ---- the categories, down the left (dragged / moved by the cursor), under the search bar
        val catP = RectF(inner.left + 4f, by0 + AH_BAR_H, inner.left + 334f, by1)
        UiKit.ahPanel(c, catP, "ah_bg_categories")
        // i167 (the user 2026-11-19: "There needs to be a reset button above the categories"): Reset (i179: no glyph), the word / range / filters /
        // category back to the window's start
        val resetB = RectF(catP.left + 8f, catP.top + 6f, catP.right - 8f, catP.top + 66f)
        val rcol = act?.let { slotOf(it, "reset") } ?: -1
        // i171 (the user on 1502: Reset "graying out for some reason" - its cell was lost to the iact budget): always coloured; nothing
        // to reset is a harmless no-op
        stripButton(c, resetB, "Reset", if (rcol >= 0) "act:ahreset|$rcol" else "why:The game gave this no tap cell", true,
            pendingCmd == "ahreset", null, id = "ahreset")       // i179: no glyph (Y is the search box's now)
        // i172 (the user 2026-11-19: "I should be able to see my favorites list"): Favorites under Reset, the game's star button over its
        // categories (grey with no favourites); the favourites list shown = selected
        val favB = RectF(catP.left + 8f, resetB.bottom + 6f, catP.right - 8f, resetB.bottom + 68f)
        val favCol = act?.let { slotOf(it, "favs") } ?: -1
        val hasFav = au.optBoolean("hasFav")
        UiKit.ahNav(c, favB, "Favorites", 0, au.optBoolean("fav"), inset = 36f)
        UiKit.favStar(c, favB.left + 34f, favB.centerY() - 2f, 34f, hasFav, if (hasFav) 255 else 110)
        hits.add(favB to if (favCol >= 0) "act:ahcat fav|$favCol" else "why:The game gave this no tap cell")
        if (cur == "ahcat fav") UiKit.focus(c, favB)
        val cat = RectF(catP.left, favB.bottom + 6f, catP.right, catP.bottom)
        val cats = arr(au, "cats")
        viewB = cat; contentB = cats.size * 68f + 16f
        val ci = cats.indexOfFirst { "ahcat ${it.optString("i")}" == cur }
        if (ci >= 0 && cur != shownCatCur) {
            shownCatCur = cur
            val top = ci * 68f
            if (top < scrollB) scrollB = top else if (top + 76f > scrollB + cat.height()) scrollB = top + 76f - cat.height()
        }
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - cat.height()))
        c.save(); c.clipRect(cat)
        for ((k, ct) in cats.withIndex()) {
            val y = cat.top + 8f + k * 68f - scrollB
            if (y + 62f < cat.top || y > cat.bottom) continue
            val lv = ct.optInt("lv", 0)
            val rr = RectF(cat.left + 8f + lv * 18f, y, cat.right - 8f, y + 62f)
            UiKit.ahNav(c, rr, ct.optString("name", ""), lv, ct.optBoolean("sel"))
            hits.add(RectF(rr.left, max(rr.top, cat.top), rr.right, min(rr.bottom, cat.bottom)) to "do:ahcat ${ct.optString("i")}")
            if (cur == "ahcat ${ct.optString("i")}") UiKit.focus(c, rr)
        }
        c.restore()

        val rx0 = catP.right + 12f; val rx1 = inner.right - 4f
        val ry0 = by0 + AH_BAR_H
        val item = au.optJSONObject("item")
        val buy = au.optJSONObject("buy")
        var box: (() -> Unit)? = null
        var tipRowY: Float? = null              // the cursor's row, for the tooltip's height
        if (item != null && item.optBoolean("commodity")) {
            // ---- a commodity: the game's CommoditiesBuyFrame and its price tiers
            val bf = RectF(rx0, ry0, rx0 + 450f, by1)
            UiKit.ahPanel(c, bf, "ah_bg_commodities")
            val hd = RectF(bf.left + 10f, bf.top + 10f, bf.right - 10f, bf.top + 120f)
            UiKit.ahItemHeader(c, hd, itemIcon(item), item.optString("name", ""), Theme.quality(item.optInt("q", 1)), rightRoom = 104f)
            favHeader(c, hd, item, act)
            val rows = arr(item, "rows")
            val q = au.optInt("qty", 1)
            var avail = 0
            for (t in rows) if (!t.optBoolean("mine")) avail += t.optInt("count", 0)
            // the cost of q, the cheapest first (the game's own fill); the game's own total once it has priced it
            var left = q; var est = 0L
            for (t in rows) { if (left <= 0) break; if (t.optBoolean("mine")) continue
                val n = min(left, t.optInt("count", 0)); est += n * t.optLong("price", 0); left -= n }
            val total = buy?.optLong("total", 0)?.takeIf { it > 0 && buy.optInt("qty") == q } ?: est
            val unit = rows.firstOrNull { !it.optBoolean("mine") }?.optLong("price", 0) ?: 0L
            val lp = UiKit.bodyPaint(26f, Theme.gold)
            val qy = bf.top + 200f
            c.drawText(Tr.t("Quantity"), bf.left + 30f, qy + 10f, lp)
            val canLess = q > 1; val canMore = q < avail
            val gl = cur != null
            UiKit.square(c, "minus", bf.left + 236f, qy, 76f, if (canLess) UiKit.Button.UP else UiKit.Button.DISABLED, AhQty.LESS_GLYPH.takeIf { gl })
            c.drawText(Tr.t(q.toString()), bf.left + 313f, qy + 12f, UiKit.numberPaint(34f, Color.WHITE).apply { textAlign = Paint.Align.CENTER })
            UiKit.square(c, "plus", bf.left + 390f, qy, 76f, if (canMore) UiKit.Button.UP else UiKit.Button.DISABLED, AhQty.MORE_GLYPH.takeIf { gl }, glyphRight = true)
            act?.let { slotOf(it, "less") }?.let { if (it >= 0 && canLess) hits.add(RectF(bf.left + 190f, qy - 46f, bf.left + 282f, qy + 46f) to "act:ahqty less|$it") }
            act?.let { slotOf(it, "more") }?.let { if (it >= 0 && canMore) hits.add(RectF(bf.left + 344f, qy - 46f, bf.left + 436f, qy + 46f) to "act:ahqty more|$it") }
            c.drawText(Tr.t("Unit Price"), bf.left + 30f, qy + 110f, lp)
            UiKit.money(c, unit, bf.right - 30f, qy + 100f, 28f, fromRight = true)
            c.drawText(Tr.t("Total Price"), bf.left + 30f, qy + 180f, lp)
            UiKit.money(c, total, bf.right - 30f, qy + 170f, 32f, if (total <= purse) Theme.text else Theme.unusable, fromRight = true)
            val mk = RectF(bf.right + 12f, ry0, rx1, by1)
            UiKit.ahPanel(c, mk, "ah_bg_market")
            UiKit.ahHeader(c, mk.left + 10f, mk.right - 10f, mk.top + 30f, listOf("Unit Price" to mk.left + 24f, "Available" to -(mk.right - 24f)))
            // issue 772 ("you are not allowed to scroll in the product price page"): the tiers scroll under a finger; another item starts at
            // the top, and a new quantity (X / Y held) brings the last price it reaches into view
            val view = RectF(mk.left, mk.top + 58f, mk.right, mk.bottom - 4f)
            val take = AhTiers.take(rows.map { it.optInt("count", 0) }, rows.map { it.optBoolean("mine") }, q)
            val last = take.indexOfLast { it > 0 }
            viewA = view; contentA = rows.size * 64f + 8f
            if (tiersOf != item.optInt("id")) { tiersOf = item.optInt("id"); tiersQty = q; scrollA = 0f }
            if (rows.isNotEmpty() && tiersQty != q) { tiersQty = q; scrollA = AhTiers.show(scrollA, last * 64f, 64f + 8f, view.height()) }
            if (rows.isNotEmpty()) scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))
            c.save(); c.clipRect(view)
            var chosen: RectF? = null
            for ((k, t) in rows.withIndex()) {
                val ry = view.top + 4f + k * 64f - scrollA
                val row = RectF(mk.left + 8f, ry, mk.right - 8f, ry + 60f)
                // what the quantity takes ("make it visually more clear when multiple stacks of items are selected"): one gold box round it
                if (take[k] > 0) chosen = chosen?.apply { bottom = row.bottom } ?: RectF(row)
                if (row.bottom < view.top || row.top > view.bottom) continue
                val mine = t.optBoolean("mine")
                UiKit.ahRowGround(c, row, k % 2 == 1)
                if (take[k] > 0) { pFill.style = Paint.Style.FILL; pFill.color = Color.argb(56, 255, 209, 0); c.drawRect(row, pFill) }
                UiKit.money(c, t.optLong("price", 0), row.left + 16f, row.centerY(), 26f, if (mine) Theme.dim else Theme.text)
                val np = UiKit.numberPaint(26f, if (mine) Theme.dim else Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                val n = t.optInt("count", 0)
                c.drawText(Tr.t(if (take[k] in 1 until n && q > 1) "${take[k]} / $n" else n.toString()), row.right - 16f, row.centerY() - (np.ascent() + np.descent()) / 2f, np)
                if (mine) c.drawText(Tr.t("yours"), row.centerX() + 10f, row.centerY() + 8f, UiKit.bodyPaint(20f, Theme.dim))
                // Interact i210 (issue 772, "I would like to just click on a stack (or multiple)"): a finger on a tier = all up to that price
                val tierCell = AhList.cell(-1, act?.let { slotOf(it, "list") } ?: -1, t.optInt("i"))
                if (!mine && item.has("tier") && tierCell >= 0) hits.add(RectF(row.left, max(row.top, view.top), row.right, min(row.bottom, view.bottom)) to "tier:${t.optInt("i")}|$tierCell")
            }
            // the cursor: from the cheapest that is not yours to the last tier the quantity reaches
            chosen?.let { UiKit.focus(c, it) }
            c.restore()
            if (contentA > view.height() + 2f) UiKit.scrollBar(c, RectF(view.right - 9f, view.top, view.right - 1f, view.bottom),
                scrollA / contentA, min(1f, (scrollA + view.height()) / contentA))
            val be = entry("ahbuy")
            val ok = be != null && be.slot >= 0 && avail > 0 && total <= purse
            val hx = UiKit.hints(c, bx - 280f, cy, "rev_minus" to "Favorite", UiKit.backGlyph() to "Back")
            stripButton(c, RectF(bx - 260f, cy - 55f, bx, cy + 56f), "Buy Now", "go", ok, busy && pendingCmd == "ahbuy", "rev_a")
            goCmd = be.takeIf { ok }
            if (!ok) goWhy = if (total > purse) "Not enough money" else "Nothing to buy"
            buyLine(c, au, inner.left + 24f, min(bx - 420f, hx - 24f), cy, now)
            if (buy != null && (buy.optBoolean("armed") || buy.optBoolean("waiting")))
                box = { ahBox(c, r, item, buy.optInt("qty", q), buy.optLong("total", total), buy.optBoolean("waiting"), be, act) }
        } else if (item != null) {
            // ---- an item: its listings (Buyout, Bid, Time Left); yours dimmed
            val hd = RectF(rx0, ry0, rx1, ry0 + 110f)
            UiKit.ahItemHeader(c, hd, itemIcon(item), item.optString("name", ""), Theme.quality(item.optInt("q", 1)), rightRoom = 104f)
            favHeader(c, hd, item, act)
            val list = RectF(rx0, ry0 + 120f, rx1, by1)
            UiKit.ahPanel(c, list, "ah_bg_item_market")
            sortHeads(c, list.top + 30f, au, "item", listOf(Head("Buyout", list.left + 24f, "Buyout"),
                Head("Bid", list.left + 330f, "Bid"), Head("Time Left", -(list.right - 24f), null)))
            val rows = arr(item, "rows")
            val view = RectF(list.left, list.top + 58f, list.right, list.bottom - 4f)
            viewA = view; contentA = rows.size * 70f
            // i186 (the user: "If it needs to refresh please just hold the cursor until an item repopulated"): an empty list a moment (a
            // buy's refresh) keeps the scroll, so the listings come back where they were, under the held cursor
            if (rows.isNotEmpty()) scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))
            follow(rows.indexOfFirst { "ahrow ${it.optInt("i")}" == cur }, 70f, view.height())
            val pick = cur?.takeIf { it.startsWith("ahrow ") } ?: selected?.takeIf { it.startsWith("ahrow ") }
            c.save(); c.clipRect(view)
            for ((k, t) in rows.withIndex()) {
                val ry = view.top + 4f + k * 70f - scrollA
                val row = RectF(list.left + 8f, ry, list.right - 8f, ry + 64f)
                val mine = t.optBoolean("mine")
                val col = if (mine) Theme.dim else Theme.text
                UiKit.ahRowGround(c, row, k % 2 == 1)
                if (t.optLong("price", 0) > 0) UiKit.money(c, t.optLong("price", 0), row.left + 16f, row.centerY(), 26f, col)
                if (t.optLong("bid", 0) > 0) UiKit.money(c, t.optLong("bid", 0), row.left + 322f, row.centerY(), 26f, Theme.dim)
                val tp = UiKit.bodyPaint(24f, if (mine) Theme.dim else Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t(if (mine) "yours" else timeWord(t.optInt("left", -1))), row.right - 16f, row.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
                hits.add(RectF(row.left, max(row.top, view.top), row.right, min(row.bottom, view.bottom)) to "sel:ahrow ${t.optInt("i")}")
                if (pick == "ahrow ${t.optInt("i")}") { UiKit.focus(c, row); tipRowY = row.top }
            }
            c.restore()
            val pe = pick?.let { entry(it) }
            val price = pe?.o?.optLong("price", 0) ?: 0L
            val ok = pe != null && pe.slot >= 0 && price > 0 && !pe.o.optBoolean("mine") && price <= purse
            val hx = UiKit.hints(c, bx - 280f, cy, "rev_minus" to "Favorite", UiKit.backGlyph() to "Back")
            stripButton(c, RectF(bx - 260f, cy - 55f, bx, cy + 56f), "Buy Now", "go", ok, busy && AhList.waiting(pendingCmd, pe?.cmd), "rev_a")
            goCmd = pe.takeIf { ok }
            if (!ok) goWhy = when {
                pe == null -> "Choose a listing first"
                pe.o.optBoolean("mine") -> "That one is yours"
                price <= 0 -> "No buyout on this one"
                price > purse -> "Not enough money"
                else -> "The game gave this no tap cell"
            }
            buyLine(c, au, inner.left + 24f, min(bx - 420f, hx - 24f), cy, now)
            if (buy != null && buy.optString("kind") == "item" && buy.optBoolean("armed")) {
                val be = entry("ahrow ${buy.optInt("row")}")
                box = { ahBox(c, r, item, max(1, buy.optInt("qty", 1)), buy.optLong("total", 0), false, be, act) }
            }
        } else {
            // ---- the results: Name, Price, Available
            val res = RectF(rx0, ry0, rx1, by1)
            UiKit.ahPanel(c, res, "ah_bg_index")
            // the game's columns: Price, Name, the category's level column (Item Level for weapons and armour), Available
            val lvlWord = if (au.has("levelWord")) au.optString("levelWord") else null
            sortHeads(c, res.top + 30f, au, "browse", listOfNotNull(Head("Name", res.left + 128f, "Name"),
                lvlWord?.let { Head(it, -(res.right - 400f), "Level") },
                Head("Price", -(res.right - 190f), "Price"), Head("Available", -(res.right - 24f), null)))
            val rows = arr(au, "results")
            val favCell = act?.let { slotOf(it, "fav") } ?: -1
            val view = RectF(res.left, res.top + 58f, res.right, res.bottom - 4f)
            viewA = view; contentA = rows.size * 84f
            if (rows.isNotEmpty()) scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))     // i186: as the listings'
            follow(rows.indexOfFirst { "ahres ${it.optInt("i")}" == cur }, 84f, view.height())
            c.save(); c.clipRect(view)
            for ((k, l) in rows.withIndex()) {
                val ry = view.top + 4f + k * 84f - scrollA
                if (ry + 78f < view.top || ry > view.bottom) continue
                val row = RectF(res.left + 8f, ry, res.right - 8f, ry + 78f)
                UiKit.ahRowGround(c, row, k % 2 == 1)
                UiKit.slot(c, itemIcon(l), row.left + 14f, row.top + 10f, 58f)
                UiKit.favStar(c, row.left + 100f, row.centerY(), 34f, l.optBoolean("fav"))         // i172: the game's favourite column
                // i172b: Select turns the cursor's row's star: its glyph beside it
                if (cur == "ahres ${l.optInt("i")}") UiKit.pad(c, "rev_minus", row.left + 100f, row.top + 12f, 34f)
                val np = UiKit.bodyPaint(26f, Theme.quality(l.optInt("q", 1)))
                c.drawText(Tr.t(fit(np, l.optString("name", ""), row.width() - (if (lvlWord != null) 596f else 436f))), row.left + 128f, row.centerY() - (np.ascent() + np.descent()) / 2f, np)
                if (lvlWord != null && l.optInt("lvl", 0) > 0) {
                    val lp = UiKit.numberPaint(26f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                    c.drawText(Tr.t(l.optInt("lvl").toString()), row.right - 400f, row.centerY() - (lp.ascent() + lp.descent()) / 2f, lp)
                }
                UiKit.money(c, l.optLong("price", 0), row.right - 182f, row.centerY(), 25f, fromRight = true)
                val ap = UiKit.numberPaint(26f, Color.WHITE).apply { textAlign = Paint.Align.RIGHT }
                c.drawText(Tr.t(l.optInt("count", 0).toString()), row.right - 16f, row.centerY() - (ap.ascent() + ap.descent()) / 2f, ap)
                hits.add(RectF(row.left, max(row.top, view.top), row.right, min(row.bottom, view.bottom)) to "do:ahres ${l.optInt("i")}")
                // i172: a finger on the star turns it (the row's number rides the count cell: rows past its 40 take Select)
                val li = l.optInt("i")
                hits.add(RectF(row.left + 74f, max(row.top, view.top), row.left + 126f, min(row.bottom, view.bottom)) to when {
                    favCell < 0 -> "why:The game gave this no tap cell"
                    li !in 1..FAV_PICK_MAX -> "why:Press ${Glyphs.name("select")}"
                    else -> "fav:$li|$favCell" })
                if (cur == "ahres ${l.optInt("i")}") { UiKit.focus(c, row); tipRowY = row.top }
            }
            c.restore()
            if (rows.isEmpty()) {
                val searched = (au.optJSONArray("path")?.length() ?: 0) > 0 || au.optJSONObject("search")?.optString("text").orEmpty().isNotEmpty()
                // i172b: the opening Favorites search still on its way (no results asked back yet): no words
                val words = if (au.optBoolean("fav")) (if (au.has("results")) "No favorites" else "") else if (searched) "Nothing found" else "Choose a category, or search"
                if (words.isNotEmpty()) c.drawText(Tr.t(words), res.left + 30f, view.top + 50f, UiKit.bodyPaint(26f, Theme.dim))
            }
            // i172b: Select = the star of the row under the cursor
            val hx = UiKit.hints(c, inner.right - 16f, cy, "rev_a" to "Open", "rev_minus" to "Favorite", UiKit.backGlyph() to "Back")
            resultLine(c, inner.left + 24f, min(bx - 300f, hx - 24f), cy, now)
        }
        // ---- THE TOOLTIP (user, 2026-09-30: "we need tool tips in the ah"), as at the vendor: two thirds of a half, over
        // the half away from the cursor (the categories), level with the cursor's row; X held: Currently Equipped on the
        // cursor's half. The result under the cursor, or the item opened (with or without a cursor).
        // i167: a finger's chosen listing shows its tooltip as the cursor's does (its own link, its stats)
        val tipKey = cur?.takeIf { it.startsWith("ahres ") || it.startsWith("ahrow ") || it == "ahbuy" }
            ?: selected?.takeIf { it.startsWith("ahrow ") } ?: if (item != null) "ahbuy" else null
        if (tipKey != null && box == null) tipFor(tipKey)?.let { t ->
            val res = if (tipKey.startsWith("ahres ")) arr(au, "results").firstOrNull { "ahres ${it.optInt("i")}" == tipKey } else null
            val base = res?.optString("name", "") ?: item?.optString("name", "") ?: ""
            // i185: a listing's own tooltip names the piece itself ("... of the Bear"): that name heads the box (never twice)
            val first = t.optJSONArray("lines")?.optJSONObject(0)?.optString("t").orEmpty()
            val nm = if (base.isNotEmpty() && first.length > base.length && first.startsWith(base)) first else base
            val q = res?.optInt("q", 1) ?: item?.optInt("q", 1) ?: 1
            val half = (inner.width() - 14f) / 2f
            val tw = half * 2f / 3f
            drawTip(c, inner.left + 4f, tipRowY ?: by0, tw, nm, q, t, by0, by1, inner.centerX() + 7f)
        }
        UiKit.windowFrame(c, r, name, UiKit.tex("mm_auctioneer"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
        box?.invoke()
        au.optJSONObject("search")?.let { sr -> if (sr.optBoolean("open")) filterList(c, r, sr, act) }
    }

    /** i172: the item opened's favourite star at its header's right (the game's ItemDisplay.FavoriteButton); a finger turns it */
    private fun favHeader(c: Canvas, hd: RectF, item: JSONObject, act: JSONObject?) {
        val cx = hd.right - 44f
        UiKit.favStar(c, cx, hd.centerY(), 40f, item.optBoolean("fav"))
        if (cur != null) UiKit.pad(c, "rev_minus", cx - 50f, hd.centerY(), 40f)          // i172b: Select turns it
        val col = act?.let { slotOf(it, "fav") } ?: -1
        hits.add(RectF(cx - 40f, hd.top, cx + 40f, hd.bottom) to if (col >= 0) "act:ahfav|$col" else "why:The game gave this no tap cell")
    }

    /** a column header: its words, where they stand (negative = right-aligned at -x), the game's sort it stands for (null = none) */
    private class Head(val label: String, val x: Float, val sort: String?)

    /**
     * THE GAME'S SORTABLE HEADERS (f-auction-house): the words in gold, the sort's arrow beside a sorted column (bright for the first
     * sort, faint for the second; up = reversed, as the game's header arrows), touch = the add-on's "ahsort" cell, the cursor's box.
     */
    private fun sortHeads(c: Canvas, cy: Float, au: JSONObject, ctx: String, heads: List<Head>) {
        val p = UiKit.bodyPaint(22f, Theme.gold)
        val sorts = au.optJSONObject("sorts")?.optJSONArray(ctx)
        val cells = au.optJSONObject("act")?.optJSONObject("sort")
        val mine = au.optJSONObject("act")?.optString("sortCtx") == ctx
        for (h in heads) {
            p.textAlign = if (h.x < 0f) Paint.Align.RIGHT else Paint.Align.LEFT
            val ax = abs(h.x)
            c.drawText(Tr.t(h.label), ax, cy + 8f, p)
            val w = p.measureText(h.label)
            val l = if (h.x < 0f) ax - w else ax
            val rr = RectF(l - 14f, cy - 26f, l + w + 34f, cy + 22f)
            val s = h.sort ?: continue
            var rank = -1; var rev = false
            if (sorts != null) for (i in 0 until sorts.length()) sorts.optJSONObject(i)?.let { o -> if (o.optString("o") == s) { rank = i; rev = o.optBoolean("r") } }
            if (rank >= 0) {
                val tx = if (h.x < 0f) l - 22f else l + w + 8f
                val path = Path().apply {
                    if (rev) { moveTo(tx, cy + 4f); lineTo(tx + 14f, cy + 4f); lineTo(tx + 7f, cy - 8f) }
                    else { moveTo(tx, cy - 8f); lineTo(tx + 14f, cy - 8f); lineTo(tx + 7f, cy + 4f) }
                    close()
                }
                pFill.color = if (rank == 0) Theme.gold else Color.argb(110, 255, 209, 0)
                c.drawPath(path, pFill)
            }
            val col = if (mine) cells?.let { slotOf(it, s) } ?: -1 else -1
            if (col >= 0) hits.add(rr to "act:ahsort $ctx $s|$col")
            if (cur == "ahsort $ctx $s") UiKit.focus(c, rr)
        }
    }

    /** the game's search bar: its search box (the Chat keyboard; Done searches), Filter (its list), Search */
    private fun searchBar(c: Canvas, r: RectF, au: JSONObject, act: JSONObject?) {
        val sr = au.optJSONObject("search") ?: return
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        val sb = RectF(r.right - 230f, r.top + 4f, r.right, r.bottom - 4f)
        val fb = RectF(sb.left - 250f, r.top + 4f, sb.left - 14f, r.bottom - 4f)
        val box = RectF(r.left, r.top + 6f, fb.left - 14f, r.bottom - 6f)
        val open = sr.optBoolean("open")
        // Interact i179 (the user 12-02: "on the AH I want the Y glyph to be tied to the search bar instead of the reset button"): Y opens
        // the search box (the add-on's own Y on the Buy tab, no item open, the Filter list shut); Reset keeps its button, no glyph
        formBox(c, box, sr.optString("text"), "Search", "ahedit text", col("edit_text"), "ahtext",
            glyph = AhSearchY.GLYPH.takeIf { AhSearchY.applies(au) })
        UiKit.dropDown(c, fb, if (sr.optBoolean("dirty")) "Filter *" else "Filter", open)
        val fcol = col(if (open) "filters_off" else "filters_on")
        if (fcol >= 0) hits.add(fb to "act:ahfilters ${if (open) "off" else "on"}|$fcol")
        if (cur == "ahfilters on") UiKit.focus(c, fb)
        val scol = col("search")
        stripButton(c, sb, "Search", if (scol >= 0) "act:ahsearch|$scol" else "why:The game gave this no tap cell", scol >= 0,
            pendingCmd == "ahsearch", null, id = "ahsearch")
    }

    /** the game's Filter list: the level range, its checkbox groups (the qualities in their colours), Clear; B or Close puts it away */
    private fun filterList(c: Canvas, r: RectF, sr: JSONObject, act: JSONObject?) {
        hits.clear()
        UiKit.cover(c, r)
        fun col(k: String) = act?.let { slotOf(it, k) } ?: -1
        val groups = arr(sr, "groups")
        val rowH = 64f
        val n = groups.sumOf { arr(it, "filters").size + (if (it.optString("name").isNotEmpty()) 1 else 0) }
        val w = 760f
        val h = min(r.height() - 80f, 120f + 100f + n * rowH + 140f)
        val box = RectF(r.centerX() - w / 2f, r.top + 40f, r.centerX() + w / 2f, r.top + 40f + h)
        val inn = UiKit.dialog(c, box)
        val lab = UiKit.bodyPaint(26f, Theme.gold)
        c.drawText(Tr.t("Level Range"), inn.left + 10f, inn.top + 50f, lab)
        val bw = 140f
        val minB = RectF(inn.left + 220f, inn.top + 8f, inn.left + 220f + bw, inn.top + 76f)
        val maxB = RectF(minB.right + 60f, inn.top + 8f, minB.right + 60f + bw, inn.top + 76f)
        formBox(c, minB, sr.optString("min"), "", "ahedit min", col("edit_min"), "ahmin", digits = true)
        c.drawText(Tr.t("-"), minB.right + 24f, minB.centerY() + 10f, UiKit.bodyPaint(28f, Color.WHITE))
        formBox(c, maxB, sr.optString("max"), "", "ahedit max", col("edit_max"), "ahmax", digits = true)
        val view = RectF(inn.left, inn.top + 96f, inn.right, box.bottom - 130f)
        viewB = view
        var y = view.top + 10f - scrollB
        var total = 0f
        c.save(); c.clipRect(view)
        for (g in groups) {
            val gn = g.optString("name")
            if (gn.isNotEmpty()) { c.drawText(Tr.t(gn), inn.left + 10f, y + 40f, UiKit.bodyPaint(24f, Theme.dim)); y += rowH; total += rowH }
            for (f in arr(g, "filters")) {
                val row = RectF(inn.left + 10f, y, inn.right - 10f, y + rowH - 6f)
                val on = f.optBoolean("on")
                UiKit.check(c, row.left + 36f, row.centerY(), 52f, on)
                val q = if (f.has("q")) f.optInt("q") else -1
                val tp = UiKit.bodyPaint(26f, if (q >= 0) Theme.quality(q) else Color.WHITE)
                c.drawText(Tr.t(f.optString("name")), row.left + 84f, row.centerY() - (tp.ascent() + tp.descent()) / 2f, tp)
                val cmd = "ahfilter ${f.optInt("f")}"
                val sl = slotOf(f)
                if (row.bottom > view.top && row.top < view.bottom)
                    hits.add(RectF(row.left, max(row.top, view.top), row.right, min(row.bottom, view.bottom)) to (if (sl >= 0) "act:$cmd|$sl" else "why:The game gave this no tap cell"))
                if (cur == cmd) {
                    UiKit.focus(c, row)
                    if (row.top < view.top) scrollB = max(0f, scrollB - (view.top - row.top)) else if (row.bottom > view.bottom) scrollB += row.bottom - view.bottom
                }
                y += rowH; total += rowH
            }
        }
        c.restore()
        contentB = total + 20f
        scrollB = scrollB.coerceIn(0f, max(0f, contentB - view.height()))
        val cl = col("fclear")
        val clearB = RectF(inn.left + 10f, box.bottom - 120f, inn.centerX() - 10f, box.bottom - 20f)
        val closeB = RectF(inn.centerX() + 10f, box.bottom - 120f, inn.right - 10f, box.bottom - 20f)
        stripButton(c, clearB, "Clear", if (cl >= 0) "act:ahfclear|$cl" else "why:The game gave this no tap cell", cl >= 0 && sr.optBoolean("dirty"),
            pendingCmd == "ahfclear", null, id = "ahfclear")
        val off = col("filters_off")
        stripButton(c, closeB, "Close", if (off >= 0) "act:ahfilters off|$off" else "why:Press ${Glyphs.name("b")}", true, false, UiKit.backGlyph(), always = true)
    }

    private var shownCatCur: String? = null

    // ---- the LOOT WINDOW and MAKE SPACE (UI Art's LOOTWIN_SPEC, art-kit cb53daec; the user, 2026-10-01: "Build it as drawn").
    // The loot window mirrors Forever's LootFrame (title "Items", its cards, A Loot / X Loot All / B Close, the chosen item's tooltip
    // with Currently Equipped beside it AUTOMATICALLY). Make Space opens on the game's "Inventory is full.": what is still in the loot
    // on the left, ONLY the general bags on the right in Bags' tiles, the chosen item's full tooltip BY the cursor, and the delete as a
    // HOLD on the Delete button's own A glyph (the ring fills in 1 s); blue / purple: one plain Yes / No after it.

    private var ltTouchHoldAt = 0L                 // a finger on "Hold to delete": since when
    private var ltPadHoldAt = 0L                   // the controller's A held (Home's read-only reader): since when
    private var ltPadA = false

    /**
     * The held D-pad / face buttons from Home's ONE read-only controller reader (PadInput slot bits; display only, nothing sent).
     * Only for the Make Space ring (the user, 2026-10-02: "the hold animation doesn't visibly play, it goes from empty to full"):
     * the ring starts on the physical A-down, on a deletable bag item, and drops on A-up. The addon still decides the delete.
     * Over a room no reader of Home's runs; then the ring follows the doc as before.
     */
    fun onPadHeld(mask: Int) {
        val a = PadInput.isHeld(mask, PadInput.SLOT_FACE_BOTTOM)
        if (a == ltPadA) return
        ltPadA = a
        // i176: the quest log full screen's hold, the same way (the add-on still decides the abandon)
        qfPadHoldAt = if (a && kind == Kind.QFULL && QuestFull.idOf(cur) != null) System.currentTimeMillis() else 0L
        val sp = spaceDoc()
        val onItem = (bagKey(cur)?.third ?: 0) > 0
        ltPadHoldAt = if (a && sp != null && sp.optBoolean("delete") && onItem) System.currentTimeMillis() else 0L
        invalidate()
    }
    private var ltHoldSeen: String? = null         // the controller's hold (the doc's space.hold.id) and since when the app saw it
    private var ltHoldSeenAt = 0L
    private var ltPick: String? = null             // a finger's chosen bag slot "bag <b> <s> <id>"

    private fun bagKey(id: String?): Triple<Int, Int, Int>? {
        val m = Regex("""^bag (\d+) (\d+) (\d+)$""").find(id ?: return null) ?: return null
        return Triple(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    /** Make Space's bags: the loot's, the quest's or (i182) the craft's */
    private fun spaceDoc(): JSONObject? = doc?.optJSONObject("loot")?.optJSONObject("space")
        ?: doc?.optJSONObject("quest")?.optJSONObject("space") ?: doc?.optJSONObject("craft")?.optJSONObject("space")

    private fun lootCells(bag: Int): JSONObject? = spaceDoc()?.optJSONObject("cells")?.optJSONObject(bag.toString())

    /** a finger chose a bag slot: the app's cursor, and its tooltip asked for (the slot as the count, nothing in the game) */
    private fun lootPickBag(key: String) {
        ltPick = "bag $key"
        val (bag, sl, id) = bagKey(ltPick) ?: return
        if (id <= 0) return
        val col = lootCells(bag)?.optInt("look", -1) ?: -1
        if (col >= 0 && !dryRun && docCurrent && ageMs() < LIVE_MS) {
            if (sl > 1) TapBridge.tap(context, doc?.optJSONObject("pad"), "iqty", sl - 1) { }
            TapBridge.tap(context, doc?.optJSONObject("pad"), "ipick", col) { }
        }
    }

    /** a finger lets go of "Hold to delete": the delete went at the full second already ([ltTouchFire]); shorter = nothing */
    private fun lootHoldEnd() {
        removeCallbacks(ltTouchFire)
        val held = System.currentTimeMillis() - ltTouchHoldAt
        ltTouchHoldAt = 0L
        if (!ltTouchFired && held >= 1000L) lootHoldFire()          // the timer was late: the release still counts
        ltTouchFired = false
    }

    /** f-delete-hold-polish (the user: "it kind of freezes when its full"): the finger's delete goes AT the full second, not on the
     *  release, so the flash and the slot's change follow the fill at once (blue / purple: the addon's box first, as before) */
    private var ltTouchFired = false
    private val ltTouchFire = Runnable {
        if (pressed != "lt:hold" || ltTouchHoldAt <= 0L || System.currentTimeMillis() - ltTouchHoldAt < 980L) return@Runnable
        ltTouchFired = true
        lootHoldFire()
        invalidate()
    }

    private fun lootHoldFire() {
        val (bag, sl, id) = bagKey(cur ?: ltPick) ?: run { note("Choose an item first", false); return }
        if (id <= 0) { note("That slot is empty", false); return }
        // the hold is complete: the delete's ONE tap, and (only when it went) the break from this moment
        if (send("lootdelc $bag", lootCells(bag)?.optInt("del", -1) ?: -1, sl)) ltCommit("bag $bag $sl $id", fxClock())
    }

    // ---- THE DELETE LANDS AND THE SLOT CHANGES (f-delete-hold-polish): the moment the hold is complete, the Delete button gets the cast
    // bar's completion glow (UiKit.buttonCastFill) and the item breaks in half over its tile, which shows EMPTY at once, waiting for the
    // game's answer (the slot really empty, then the loot's own landing flies into it); a blue / purple item does not break (the game's
    // Yes / No comes first). No answer in DZ_WAIT_MS (refused: the strip's line says why) = the item shows again.
    // fix/hold-delete-anim (the user on test 1610: "on the deleting Items though it like charges the bar and then it looks like nothing
    // happens and then does it deleting after like a second of nothing"): the break started when the APP's bar was full, not when the
    // delete went (the controller's delete goes on A's release, read by the add-on; the app's bar runs late by a document's trip), so it
    // could play before the delete, or not at all when A was let go as the bar filled; then nothing until the landing, whose own puff
    // showed the deleted item again (greyed, swelling) as "the delete", a second later. Now [ltEnd] ([HoldEnd]), keyed by the item
    // ("bag <b> <s> <id>"): the break starts as the delete goes (our tap; the controller's release: its hold gone at full, or the
    // add-on's answer), the slot stays empty with the kit's spinner while the game answers, the landing (or the slot changed) is the
    // game's word and never puffs that item again, and a refusal or no word in DZ_WAIT_MS brings the item back (a fade).
    private val DZ_WAIT_MS = 3000L
    private val LT_END_BACK_MS = 240L
    private val ltEnd = HoldEnd(UiKit.ITEM_BREAK_MS, 0L, LT_END_BACK_MS, DZ_WAIT_MS)
    private val ltEndItems = HashMap<String, JSONObject>()      // the item as it was when its delete went (its halves are drawn from it)
    private val ltBroke = HashMap<String, Long>()               // "<bag> <slot>" -> when an item broke there (the landing puffs none)
    private var dzFireAt = 0L                                   // the button's completion glow (a blue / purple's too, which does not break)

    /** the item [key] ("bag <b> <s> <id>") as Make Space lists it now, or null */
    private fun ltItemOf(sp: JSONObject?, key: String): JSONObject? {
        val (b, sl, id) = bagKey(key) ?: return null
        for (e in arr(sp, "bags")) if (e.optInt("bag") == b)
            for (it in arr(e, "items")) if (it.optInt("slot") == sl && it.optInt("id", 0) == id) return it
        return null
    }

    /** the delete of [key] went to the game at [now]: its button glows; it breaks (once) unless blue / purple (the Yes / No comes first) */
    private fun ltCommit(key: String, now: Long) {
        val it = ltItemOf(spaceDoc(), key) ?: return
        dzFireAt = now
        ltBroke.entries.removeAll { e -> now - e.value > 10_000L }
        if (it.optInt("quality", 1) < 3 && ltEnd.start(key, now)) {
            ltEndItems[key] = it
            bagKey(key)?.let { (b, sl, _) -> ltBroke["$b $sl"] = now }
        }
        postInvalidateOnAnimation()
    }

    /** the game's word: the item in [bag] [slot] is gone (a landing there) */
    private fun ltEndConfirmAt(bag: Int, slot: Int, now: Long) {
        for (k in ltEnd.keys()) if (k.startsWith("bag $bag $slot ")) ltEnd.confirm(k, now)
    }

    private fun ltRefuseBag(bag: Int, now: Long) {
        for (k in ltEnd.keys()) if (k.startsWith("bag $bag ") && ltEnd.pending(k, now)) ltEnd.refuse(k, now)
    }
    /** the Delete button's completion glow after a full hold (the cast bar's flash, a little longer to be seen) */
    private val CAST_FINISH_MS = 450L

    private fun lootButtons(c: Canvas, strip: RectF, bs: List<Triple<String, String, String>>, enabled: (String) -> Boolean) {
        val bw = 300f; val bh = strip.height() - 30f
        var x = strip.right - 8f
        for (b in bs.reversed()) {
            val rr = RectF(x - bw, strip.centerY() - bh / 2f + 2f, x, strip.centerY() + bh / 2f + 2f)
            val on = enabled(b.third)
            UiKit.button(c, rr, b.first, b.second, if (!on) UiKit.Button.DISABLED else kitState(b.third))
            if (on) hits.add(rr to b.third)
            x -= bw + 16f
        }
    }

    private var lootCompact = false
    private var lootOpenAt = 0L
    private var lootCloseAt = 0L
    private var lootLast: JSONObject? = null
    private var prevLoot: JSONObject? = null
    private var lootRect = RectF()
    private val lootCurve = Motion.curve()

    private fun lootClosing() = lootCloseAt > 0L && (System.currentTimeMillis() - lootCloseAt < Motion.MODULE_CLOSE || fxBusy())

    // ---- loot-pop: the compact window's slide aside for its tooltip (0 = centred, 1 = at the left); one slide at a time, from where it is
    private var sideOpen = -1L                 // the open (lootOpenAt) the slide belongs to: a new open starts centred
    private var sideFrom = 0f
    private var sideTo = 0f
    private var sideAt = 0L
    private var tipSeenAt = 0L                 // the chosen item's tooltip last there (a new card's tooltip comes a moment after the cursor)
    private val LOOT_TIP_HOLD = 300L           // no tooltip this long = back to the centre (not between two cards' tooltips)

    /** the slide toward [want] (aside) at [now]: a change of mind starts from where the window is */
    private fun lootSide(now: Long, want: Boolean): Float {
        val target = if (want) 1f else 0f
        if (target != sideTo) { sideFrom = sideNow(now); sideTo = target; sideAt = now }
        return sideNow(now)
    }

    private fun sideNow(now: Long): Float {
        val t = if (sideAt == 0L) 1f else ((now - sideAt).toFloat() / Motion.SLIDE).coerceIn(0f, 1f)
        if (t < 1f) postInvalidateOnAnimation()
        return sideFrom + (sideTo - sideFrom) * lootCurve.getInterpolation(t)
    }

    // LOOTWIN_SPEC 7's beats, in ms
    private val LOOT_GROW = 320L
    private val LOOT_CLOSE = 260L
    private val LAND_PUFF = 200L
    private val LAND_FLY = 550L
    private val LAND_GLOW = 300L
    private val LAND_ALL = LAND_PUFF + LAND_FLY + LAND_GLOW + 50L + LOOT_GROW
    /** a landing this soon after the item in its tile broke (its delete) does not puff that item again */
    private val LAND_BROKE_MS = 5_000L
    private var landBroke = false

    /**
     * THE COMPACT LOOT WINDOW + POP (LOOTWIN_SPEC 6; the user, 2026-10-01: smaller, glyph hints for buttons, B = the Home disc,
     * "a fancy animation", picked "Pop"): 600 px at the left over Home dimmed; the game's cards; the foot's hints; the tooltip
     * outside. Pop on Home's Motion timing (open 320 ms: scale 0.88 -> 1, alpha, a gold glint; close 260 ms: scale 0.95, alpha).
     * A and X act from the first frame: the addon has the buttons whatever this picture is doing.
     */
    private fun compactLoot(c: Canvas, full: RectF, lt: JSONObject, now: Long, closing: Boolean) {
        val t = (now - (if (closing) lootCloseAt else lootOpenAt)).toFloat()
        val dur = (if (closing) Motion.MODULE_CLOSE else Motion.MODULE_OPEN).toFloat()
        val x = (t / dur).coerceIn(0f, 1f)
        val k = if (closing) 1f - lootCurve.getInterpolation(x) else lootCurve.getInterpolation(x)
        if (x < 1f) postInvalidateOnAnimation()
        // the 1535 polish (the user on test 1533: "When looting the screen dims but thats excessive"): over the game in single screen mode
        // the window's own cover goes too (SingleLook.DIM_LOOT: the game undimmed); over Home on the bottom screen as ever
        if (!SingleScreen.inUse) UiKit.cover(c, full, 0.45f * k)
        val items = arr(lt, "items").filter { it.optInt("i") != landHideFrom && vanishes.none { v -> v.i == it.optInt("i") } }
        val shownN = min(5, max(1, items.size))
        if (lootOpenAt != fxOpenSeen) { fxOpenSeen = lootOpenAt; slides.clear() }
        val ch = 84f; val gap = 10f; val cardsTop = 150f
        // IN A FIGHT (the user, 10-22: "When I'm in combat I am not able to control the loot window"): the game won't hand us the
        // controller until the fight ends, so the app reads the pad itself (read only: padSubHeld) and drives THIS window like a finger:
        // Up / Down choose the card, A loots it, X loots all, B closes; its highlight is our own selection
        fightLootCmds = items.map { "loot ${it.optInt("i")}" }
        fightLootAll = lt.optJSONObject("act")?.let { slotOf(it, "all") } ?: -1
        val inFight = doc?.optJSONObject("nav")?.optJSONObject("fight") != null
        if (inFight && (selected == null || selected !in fightLootCmds)) selected = fightLootCmds.firstOrNull()
        val curNow = if (inFight) selected else cur
        val shown = curNow?.takeIf { it.startsWith("loot ") } ?: selected?.takeIf { it.startsWith("loot ") }
        // loot-pop (the user, 2026-11-16: "The loot pop up looks weird offset, I want it to be centered and then animate over to the side
        // to make space for the tooltip"): CENTRED as it opens; once the pop is over and the chosen item's tooltip is there, the window
        // SLIDES to the left (Motion.SLIDE, Home's quick ease) and the tooltip comes in beside it, riding its right edge; no tooltip
        // (coins, nothing chosen) for a moment = back to the centre. (10-22 had it at the left for good: "The loot window needs to shift
        // left to make space for the larger tooltips".) The same window over the Bags room (bags-open1).
        if (lootOpenAt != sideOpen) { sideOpen = lootOpenAt; sideFrom = 0f; sideTo = 0f; sideAt = 0L; tipSeenAt = 0L }
        if (!closing && shown != null && tipFor(shown) != null) tipSeenAt = now
        val tipWanted = !closing && x >= 1f && shown != null && now - tipSeenAt <= LOOT_TIP_HOLD
        val side = if (closing) sideNow(now) else lootSide(now, tipWanted)
        val ww = 600f
        val wl = (full.width() - ww) / 2f + (24f - (full.width() - ww) / 2f) * side
        val r = RectF(wl, 30f, wl + ww, 30f + cardsTop + shownN * (ch + gap) + 64f + 22f)
        lootRect = r
        val save = c.save()
        val sc = if (closing) 0.95f + 0.05f * k else 0.88f + 0.12f * k
        c.scale(sc, sc, r.centerX(), r.centerY())
        c.saveLayerAlpha(RectF(0f, 0f, full.width(), full.height()), (255 * k).toInt().coerceIn(0, 255))
        val inner = UiKit.windowGround(c, r, marble = true, floating = true)   // the ground stops at the frame (UI Art's polish)
        // the cards (more than five scroll with the cursor)
        val view = RectF(inner.left, r.top + cardsTop - 8f, inner.right, r.top + cardsTop + shownN * (ch + gap))
        viewA = view; contentA = items.size * (ch + gap)
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))
        if (!closing) follow(items.indexOfFirst { "loot ${it.optInt("i")}" == curNow }, ch + gap, view.height())
        var cardAt: RectF? = null; var shownItem: JSONObject? = null
        c.save(); c.clipRect(view)
        for ((i, it) in items.withIndex()) {
            val top = slideTop(it.optInt("i"), r.top + cardsTop + i * (ch + gap) - scrollA, now)
            if (top + ch < view.top || top > view.bottom) continue
            val id0 = "loot ${it.optInt("i")}"
            val sx = shakeX(id0, now)
            val card = RectF(inner.left + 6f + sx, top, inner.right - 6f + sx, top + ch)
            cardRects[it.optInt("i")] = RectF(card)
            // never a decode here (the pop animates): the warm-up's icon, or the empty slot for the frame until it lands
            UiKit.lootCard(c, card, iconReady[it.optInt("icon", 0)], it.optString("name", ""), it.optInt("q", 1), max(1, it.optInt("count", 1)),
                if (it.optBoolean("quest")) 1 else 0, it.optBoolean("coin"), it.optBoolean("locked"))
            val id = "loot ${it.optInt("i")}"
            if (!closing) hits.add(RectF(card.left, max(card.top, view.top), card.right, min(card.bottom, view.bottom)) to "lt:card $id")
            if (id == shown) { UiKit.focus(c, RectF(card.left - 4f, card.top - 6f, card.right + 4f, card.bottom + 6f)); cardAt = card; shownItem = it }
            shakeTint(c, id, card, now)
        }
        c.restore()
        // the foot: a hairline, then the glyph line (no buttons; B = the Home disc); a finger may tap each hint
        val fy = inner.bottom - 40f
        UiKit.divider(c, inner.left + 10f, fy - 30f, inner.right - 10f, fy - 30f)
        val xl = UiKit.hints(c, inner.right - 10f, fy, "rev_x" to "Loot All")
        val al = UiKit.hints(c, xl - 24f, fy, "rev_a" to "Loot")
        if (!closing) {
            val all = lt.optJSONObject("act")?.let { slotOf(it, "all") } ?: -1
            if (all >= 0 && items.isNotEmpty()) hits.add(RectF(xl - 8f, fy - 40f, inner.right - 4f, fy + 40f) to "act:lootall|$all")
            val e = shown?.let { s0 -> entries().firstOrNull { it.cmd == s0 } }
            goCmd = e; if (e == null) goWhy = "Choose an item first"
            hits.add(RectF(al - 8f, fy - 40f, xl - 16f, fy + 40f) to "go")
        }
        UiKit.windowFrame(c, r, "Items", Icons.get(133639), Color.WHITE, close = false)
        // pop: a gold glint sweeps across the frame once, in the open's last three quarters. The user, RC5: "the golden flash on the
        // animation like freezes and makes the window look frozen": it was timed 80..320 ms while the open shrank to 240 ms (Motion,
        // 10-08), so the frames stopped with the glint two-thirds across. Now it rides the open's own clock and ends with it
        val g0 = dur * 0.25f
        if (!closing && t >= g0 && t < dur) {
            val g = (t - g0) / (dur - g0)
            val gx = r.left - 200f + (r.width() + 400f) * g
            val gp = Paint().apply {
                shader = LinearGradient(gx - 120f, r.top, gx + 120f, r.top + 240f,
                    intArrayOf(Color.argb(0, 255, 209, 0), Color.argb(110, 255, 220, 120), Color.argb(0, 255, 209, 0)), null, Shader.TileMode.CLAMP)
                xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
            }
            c.save(); c.clipRect(r); c.drawRect(r, gp); c.restore()
        }
        c.restoreToCount(save)
        // the tooltip OUTSIDE at the window's right, level with the chosen card: comes in as the window slides aside (loot-pop), goes
        // first (close)
        val ta = if (closing) (1f - x * 2f).coerceIn(0f, 1f) * side else side
        val ca = cardAt
        if (ta > 0f && ca != null && shown != null) tipFor(shown)?.let { tp ->
            // the tooltip beside the window: at its right, as wide as the room there allows once the window is aside (larger gear
            // tooltips, 10-22); while the window slides it rides the window's edge at that width, coming in from the right (loot-pop)
            val tw = (full.right - 10f - (24f + ww + 14f)).coerceIn(280f, 560f)
            val tx = r.right + 14f
            val ty = max(r.top + 60f, ca.top - 10f)
            val layer = c.saveLayerAlpha(RectF(0f, 0f, full.width(), full.height()), (255 * ta).toInt())
            tipStack.draw(c, tx, ty, tw, shownItem?.optString("name", "") ?: "", shownItem?.optInt("q", 1) ?: 1, tp,
                r.top + 30f, full.bottom - 20f, tx + tw + 10f, compareHeld = true, hint = false)
            c.restoreToCount(layer)
        }
        if (!closing) resultLine(c, r.left + 20f, r.right - 20f, r.bottom + 30f, now)
        lootFx(c, now)
    }

    // ---- f-loot-feedback (the user, 15 Oct: "I really want to have button feedback on looting things, kind of flashing the Item and
    // sparkling away"). An item the game TOOK (its LOOT_SLOT_CLEARED: doc.lootGone, never a window closed with B) flashes bright, then
    // dissolves into the cast bar's own flakes and sparkles (the harvested castbar_* pieces, ui/cast) rising from its icon, and the cards
    // under it slide up into its place. A loot the game refused shakes its card with a red wash. Timings in LootFx; [fxClock] is the
    // clock (the off-device renders set it).

    private class Vanish(val i: Int, val item: JSONObject, val rect: RectF, val at: Long)
    private val vanishes = ArrayList<Vanish>()
    private val cardRects = HashMap<Int, RectF>()           // a slot's card as last drawn, where its sparkle starts
    private val shakes = HashMap<String, Long>()             // "loot i" -> when the game refused it
    private class Slide(var from: Float, var to: Float, var at: Long)
    private val slides = HashMap<Int, Slide>()
    private var fxOpenSeen = -1L
    private var goneSeen = -1
    /** the effects' clock (System.currentTimeMillis on the device) */
    var fxClock: () -> Long = { System.currentTimeMillis() }

    private fun fxBusy(): Boolean = vanishes.any { fxClock() - it.at < LootFx.VANISH_MS }

    /** doc.lootGone: the slots the game cleared; each starts its sparkle once, from its card as last drawn */
    private fun takeLootGone(msg: JSONObject, was: JSONObject?) {
        val g = msg.optJSONObject("lootGone") ?: return
        val n = g.optInt("n", -1)
        if (n == goneSeen) return
        val first = goneSeen < 0
        goneSeen = n
        if (first && lootOpenAt == 0L) return                     // a backlog's word, before any loot window was seen
        val slots = g.optJSONArray("slots") ?: return
        val now = fxClock()
        vanishes.removeAll { now - it.at >= LootFx.VANISH_MS }
        for (k in 0 until slots.length()) {
            val i = slots.optInt(k, -1)
            val item = arr(was, "items").firstOrNull { it.optInt("i") == i } ?: continue
            val rect = cardRects[i] ?: continue
            if (vanishes.any { it.i == i }) continue
            vanishes.add(Vanish(i, item, RectF(rect), now))
        }
        postInvalidateOnAnimation()
    }

    /** a card's top, eased from where it stood when its place changed (a card above it was taken) */
    private fun slideTop(i: Int, target: Float, now: Long): Float {
        val sl = slides[i] ?: return target.also { slides[i] = Slide(target, target, 0L) }
        if (abs(sl.to - target) > 0.5f) {
            sl.from = slideNow(sl, now); sl.to = target; sl.at = now
        }
        return slideNow(sl, now)
    }
    private fun slideNow(sl: Slide, now: Long): Float {
        if (sl.at == 0L) return sl.to
        val k = LootFx.ease(((now - sl.at).toFloat() / LootFx.SLIDE_MS).coerceIn(0f, 1f))
        if (k < 1f) postInvalidateOnAnimation()
        return sl.from + (sl.to - sl.from) * k
    }

    private fun shakeX(id: String, now: Long): Float {
        val at = shakes[id] ?: return 0f
        val t = now - at
        if (t >= LootFx.SHAKE_MS) { shakes.remove(id); return 0f }
        postInvalidateOnAnimation()
        return LootFx.shake(t)
    }
    private fun shakeTint(c: Canvas, id: String, card: RectF, now: Long) {
        val at = shakes[id] ?: return
        val a = LootFx.shakeTint(now - at)
        if (a <= 0) return
        pFill.color = Color.argb(a, 200, 20, 10)
        c.drawRoundRect(card, 8f, 8f, pFill)
    }

    private val pFxAdd = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply { xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
    private val pFxFlash = Paint(Paint.ANTI_ALIAS_FLAG)

    /**
     * every sparkle playing: the card flashes white-gold and fades toward its icon; over the icon the SAME burst as Make Space's delete
     * (UiKit.deleteBurst: Rooms' flash, ring, the game's sparkles and the thrown stars, so the two read as one family); the cast bar's
     * own flakes (UiKit.castArt) rise from it
     */
    private fun lootFx(c: Canvas, now: Long) {
        if (vanishes.isEmpty()) return
        vanishes.removeAll { now - it.at >= LootFx.VANISH_MS }
        for (v in vanishes) {
            val t = now - v.at
            val card = v.rect
            val icon = RectF(card.left + 12f, card.top + (card.height() - 60f) / 2f, card.left + 72f, card.top + (card.height() + 60f) / 2f)
            // the card itself: bright at once, then fading and shrinking toward its icon
            val ca = LootFx.cardAlpha(t)
            if (ca > 0f) {
                val sc = LootFx.cardScale(t)
                val l = c.saveLayerAlpha(RectF(card.left - 40f, card.top - 40f, card.right + 40f, card.bottom + 40f), (255 * ca).toInt())
                c.scale(sc, sc, icon.centerX(), icon.centerY())
                UiKit.lootCard(c, card, iconReady[v.item.optInt("icon", 0)], v.item.optString("name", ""), v.item.optInt("q", 1),
                    max(1, v.item.optInt("count", 1)), if (v.item.optBoolean("quest")) 1 else 0, v.item.optBoolean("coin"), false)
                // the flash: a white-gold wash over the card from its icon, added
                val fa = LootFx.flashAlpha(t)
                if (fa > 0) {
                    pFxFlash.shader = RadialGradient(icon.centerX(), icon.centerY(), card.width() * 0.75f,
                        intArrayOf(Color.argb(fa, 255, 250, 225), Color.argb(fa * 2 / 3, 255, 205, 90), Color.argb(0, 255, 190, 60)),
                        floatArrayOf(0f, 0.35f, 1f), Shader.TileMode.CLAMP)
                    pFxFlash.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                    c.drawRoundRect(card, 8f, 8f, pFxFlash)
                    pFxFlash.shader = null; pFxFlash.xfermode = null
                }
                c.restoreToCount(l)
            }
            // the burst over the icon: Make Space's own (one family of effects)
            val bk = t.toFloat() / LootFx.BURST_MS
            if (bk < 1f) UiKit.deleteBurst(c, RectF(icon.left - 14f, icon.top - 14f, icon.right + 14f, icon.bottom + 14f), bk)
            // the cast bar's flakes rising from the icon, turning, fading
            for (k in 0 until LootFx.N) {
                val pt = LootFx.piece(k, v.i, t) ?: continue
                val b = UiKit.castArt(LootFx.PIECES[k % LootFx.PIECES.size]) ?: continue
                val cx = icon.centerX() + pt.dx; val cy = icon.centerY() + pt.dy
                pFxAdd.alpha = pt.alpha
                c.save(); c.rotate(pt.turn, cx, cy)
                val hh = pt.size * b.height / b.width.coerceAtLeast(1)      // a flake keeps its own long shape (never a square)
                c.drawBitmap(b, null, RectF(cx - pt.size, cy - hh, cx + pt.size, cy + hh), pFxAdd)
                c.restore()
                pFxAdd.alpha = 255
            }
        }
        postInvalidateOnAnimation()
    }

    private fun lootWindow(c: Canvas, r: RectF, lt: JSONObject, now: Long) {
        val space = lt.optJSONObject("space")
        if (space != null) {
            val gt = now - growAt
            val from = growFrom
            if (growAt > 0L && gt < LOOT_GROW && from != null && from.width() > 0f) {
                // LOOTWIN 7 (400 .. 720 ms): the frame GROWS from the centred window to the full screen; Make Space fades in
                val k = lootCurve.getInterpolation(gt / LOOT_GROW.toFloat())
                UiKit.cover(c, r, 0.45f)
                val cx = from.centerX() + (r.centerX() - from.centerX()) * k
                val cy = from.centerY() + (r.centerY() - from.centerY()) * k
                val sx = from.width() / r.width() + (1f - from.width() / r.width()) * k
                val sy = from.height() / r.height() + (1f - from.height() / r.height()) * k
                val save = c.save()
                c.translate(cx - r.centerX() * sx, cy - r.centerY() * sy)
                c.scale(sx, sy)
                c.saveLayerAlpha(r, (255 * (0.35f + 0.65f * k)).toInt().coerceIn(0, 255))
                makeSpace(c, r, lt, space, now)
                c.restoreToCount(save)
                hits.clear()
                postInvalidateOnAnimation()
                return
            }
            makeSpace(c, r, lt, space, now)
            return
        }
        compactLoot(c, r, lt, now, closing = false)
        return
        val inner = UiKit.windowGround(c, r, marble = true)
        val act = lt.optJSONObject("act")
        val items = arr(lt, "items")
        val top = r.top + 156f
        val ch = 104f; val cw = 480f; val x0 = inner.left + 14f
        val strip = UiKit.strip(c, inner)
        val view = RectF(x0 - 6f, top - 8f, x0 + cw + 6f, strip.top - 8f)
        viewA = view; contentA = items.size * (ch + 14f)
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - view.height()))
        follow(items.indexOfFirst { "loot ${it.optInt("i")}" == cur }, ch + 14f, view.height())
        val shown = cur?.takeIf { it.startsWith("loot ") } ?: selected?.takeIf { it.startsWith("loot ") }
        var shownItem: JSONObject? = null
        c.save(); c.clipRect(view)
        for ((k, it) in items.withIndex()) {
            val y = top + k * (ch + 14f) - scrollA
            val card = RectF(x0, y, x0 + cw, y + ch)
            val q = it.optInt("q", 1)
            UiKit.lootCard(c, card, itemIcon(it), it.optString("name", ""), q, max(1, it.optInt("count", 1)),
                if (it.optBoolean("quest")) 1 else 0, it.optBoolean("coin"), it.optBoolean("locked"))
            val id = "loot ${it.optInt("i")}"
            hits.add(RectF(card.left, max(card.top, view.top), card.right, min(card.bottom, view.bottom)) to "sel:$id")
            if (id == shown) { UiKit.focus(c, RectF(card.left - 4f, card.top - 6f, card.right + 4f, card.bottom + 6f)); shownItem = it }
        }
        c.restore()
        // the chosen item's tooltip; gear with a worn one: Currently Equipped beside it, AUTOMATICALLY (X is Loot All here)
        if (shown != null) tipFor(shown)?.let { t ->
            val tx = x0 + cw + 26f
            val tw = (inner.right - 8f - tx - 14f) / 2f
            tipStack.draw(c, tx, r.top + 112f, tw, shownItem?.optString("name", "") ?: "", shownItem?.optInt("q", 1) ?: 1, t,
                r.top + 112f, strip.top - 10f, tx + tw + 14f, compareHeld = true, hint = false)
        }
        // the game's own footer as buttons: Loot (A), Loot All (X), Close (B)
        val e = shown?.let { s0 -> entries().firstOrNull { it.cmd == s0 } }
        goCmd = e; if (e == null) goWhy = "Choose an item first"
        val all = act?.let { slotOf(it, "all") } ?: -1
        lootButtons(c, strip, listOf(Triple("Loot", "rev_a", "go"), Triple("Loot All", "rev_x", "act:lootall|$all"),
            Triple("Close", UiKit.backGlyph(), "x"))) { h -> when (h) { "go" -> e != null && e.slot >= 0; "x" -> true; else -> all >= 0 && items.isNotEmpty() } }
        resultLine(c, inner.left + 24f, strip.right - 3 * 316f - 16f, strip.centerY() + 2f, now)
        UiKit.windowFrame(c, r, "Items", Icons.get(133639), Color.WHITE, close = false)
    }

    // ---- LOOTWIN_SPEC 7 (APPROVED "as drawn", 2026-10-02): the grow, the visible hold, the puff, THE LANDING, the shrink / close
    private var landHideFrom = -1
    private val iconWarm = java.util.concurrent.Executors.newSingleThreadExecutor()
    private val iconWarmed = HashSet<Int>()
    // icons the warm-up has DECODED (off the main thread): the loot pop draws only these, so its animation never decodes (RC3 stall)
    private val iconReady = java.util.concurrent.ConcurrentHashMap<Int, android.graphics.Bitmap>()
    // Light 8 (LIGHT8_PLAN.md change 1): counted on the 8 GB Thors' memory line ("loot"); registered only, its bound unchanged. Held
    // weakly (MemWatch's sources live as long as the process): a destroyed view and its icons are never kept by the count, on any Thor
    init {
        val icons = java.lang.ref.WeakReference(iconReady)
        MemWatch.source8("loot") { icons.get()?.values?.sumOf { it.byteCount.toLong() } ?: 0L }
    }

    /**
     * The loot window's icons decoded OFF the UI thread as its doc arrives (UI Art measured ~875 ms on the first frame after a
     * loot doc: first-time decoding), so the Pop does not hitch. Icons.get is safe off the main thread (an LruCache and a
     * duplicate of the mapped pack).
     */
    private fun warmIcons(lt: JSONObject, ld: JSONObject?) {
        val ids = ArrayList<Int>()
        for (it in arr(lt, "items")) ids.add(it.optInt("icon"))
        lt.optJSONObject("space")?.let { sp -> for (b in arr(sp, "bags")) for (it in arr(b, "items")) ids.add(it.optInt("icon")) }
        ld?.let { ids.add(it.optInt("icon")); for (x in arr(it, "items")) ids.add(x.optInt("icon")) }
        if (iconReady.size > 300) { iconReady.clear(); iconWarmed.clear() }      // bounded
        val todo = ids.filter { it > 0 && !iconReady.containsKey(it) && iconWarmed.add(it) }
        if (todo.isEmpty()) return
        iconWarm.execute {
            for (id in todo) Icons.get(id)?.let { iconReady[id] = it }
            postInvalidate()
        }
    }
    private var growAt = 0L
    private var growFrom: RectF? = null
    private var lastSpace: JSONObject? = null           // the last loot doc with Make Space: its layout is frozen for the landing
    private var landing: JSONObject? = null
    private var landN = -1
    private var landAt = 0L
    private var landLt: JSONObject? = null
    private val msTiles = HashMap<String, RectF>()      // "<bag> <slot>" -> its tile, from the last Make Space drawn
    private val msCards = ArrayList<Pair<Int, RectF>>() // (loot slot, its card)
    private var msHide: String? = null                  // that tile drawn empty
    private var msHideSet: Set<String> = emptySet()      // LOOTWIN 9: these tiles drawn empty (rewards still flying to them)
    private var msCardAlphaOf: ((Int) -> Int)? = null    // LOOTWIN 9: each reward card's alpha while it flies
    private var msStripGreen = false                     // LOOTWIN 9: the strip's line is "Room for everything: handing in"

    /** LOOTWIN 9: the extra ms of a landing of several rewards (they fly 100 ms apart) */
    private fun landExtra(ld: JSONObject?): Long {
        val n = ld?.optJSONArray("items")?.length() ?: 0
        return if (n >= 2) 100L * (n - 1) else 0L
    }
    private var msCardFade = -1
    private var msCardAlpha = 255
    private var msStripText: String? = null              // non-null: the landing (no buttons; the line, or nothing yet)

    /** the landing over the frozen Make Space; false when it is over (then the live doc draws) */
    private fun drawLanding(c: Canvas, r: RectF, now: Long): Boolean {
        val ld = landing ?: return false
        val lt = landLt ?: run { landing = null; return false }
        val sp = lt.optJSONObject("space") ?: run { landing = null; return false }
        val t = now - landAt
        val last = ld.optBoolean("last")
        val extra = landExtra(ld)
        val endT = LAND_PUFF + LAND_FLY + LAND_GLOW + 50L + extra
        if (t >= endT + (if (last) LOOT_CLOSE else LOOT_GROW)) {
            landing = null; landLt = null; lastSpace = null
            return false
        }
        val key = "${ld.optInt("bag")} ${ld.optInt("slot")}"
        val fly0 = LAND_PUFF; val fly1 = fly0 + LAND_FLY
        // after the landing: it was the last -> everything closes; else the frame SHRINKS back to the centred window
        var a = 1f; var sx = 1f; var sy = 1f; var cx = r.centerX(); var cy = r.centerY()
        if (t >= endT) {
            val x = ((t - endT).toFloat() / (if (last) LOOT_CLOSE else LOOT_GROW)).coerceIn(0f, 1f)
            val k = lootCurve.getInterpolation(x)
            if (last) { a = 1f - k; sx = 1f - 0.05f * k; sy = sx }
            else {
                val live = doc?.optJSONObject("loot")
                if (live != null && !live.has("space")) {
                    if (lootOpenAt < landAt + endT) lootOpenAt = landAt + endT
                    compactLoot(c, r, live, now, closing = false)
                }
                val to = RectF(lootRect).takeIf { it.width() > 0f } ?: RectF(r.centerX() - 300f, 30f, r.centerX() + 300f, 600f)
                a = 1f - k
                sx = 1f + (to.width() / r.width() - 1f) * k; sy = 1f + (to.height() / r.height() - 1f) * k
                cx = r.centerX() + (to.centerX() - r.centerX()) * k; cy = r.centerY() + (to.centerY() - r.centerY()) * k
            }
        }
        val save = c.save()
        c.translate(cx - r.centerX() * sx, cy - r.centerY() * sy)
        c.scale(sx, sy)
        c.saveLayerAlpha(r, (255 * a).toInt().coerceIn(0, 255))
        // LOOTWIN 9: several rewards: each flies from its card (100 ms apart) to a freed tile (the last one when there are fewer)
        val many = arr(ld, "items").takeIf { it.size >= 2 }
        val tileKeys = arr(ld, "tiles").map { "${it.optInt("bag")} ${it.optInt("slot")}" }.ifEmpty { listOf(key) }
        data class Fl(val icon: Int, val q: Int, val count: Int, val name: String, val from: Int, val tile: String, val at: Long)
        val flights = many?.mapIndexed { k, x ->
            Fl(x.optInt("icon"), x.optInt("q", 1), max(1, x.optInt("count", 1)), x.optString("name", ""), -1 - min(k, 3),
               tileKeys.getOrElse(k) { tileKeys.last() }, fly0 + 100L * k)
        } ?: listOf(Fl(ld.optInt("icon"), ld.optInt("q", 1), ld.optInt("count", 1), ld.optString("name", ""), ld.optInt("from", -1), key, fly0))
        val allLanded = fly1 + extra
        msHideSet = flights.filter { t < it.at + LAND_FLY }.map { it.tile }.toSet()
        msHide = null
        if (many != null) {
            msCardAlphaOf = { i ->
                val f = flights.lastOrNull { it.from == i }      // card 4 also stands for "+N more": it goes with the last
                if (f == null || t < f.at) 255 else (255 * (1f - (t - f.at).toFloat() / LAND_FLY)).toInt().coerceIn(0, 255)
            }
            msStripGreen = t < fly0
            val names = many.map { TipStack.strip(it.optString("name", "")).ifEmpty { "An item" } }
            msStripText = when {
                t < fly0 -> "Room for everything: handing in"
                t < allLanded -> ""
                names.size == 2 -> "${names[0]} and ${names[1]} added to your bags"
                else -> "${names[0]}, ${names[1]} and ${names.size - 2} more added to your bags"
            }
        } else {
            msHide = if (t < fly1) key else null
            msHideSet = emptySet()
            msCardFade = ld.optInt("from", -1)
            msCardAlpha = if (t < fly0) 255 else (255 * (1f - (t - fly0).toFloat() / LAND_FLY)).toInt().coerceIn(0, 255)
            val name = TipStack.strip(ld.optString("name", "")).ifEmpty { "The item" }
            msStripText = if (t >= fly1) "$name added to your bag" else ""
        }
        makeSpace(c, r, lt, sp, now)
        msHide = null; msHideSet = emptySet(); msCardAlphaOf = null; msStripGreen = false
        msCardFade = -1; msCardAlpha = 255; msStripText = null
        hits.clear()
        val tile = msTiles[key]
        // fix/hold-delete-anim: an item that already broke there as its delete went is not deleted a second time in the picture
        if (tile != null && !landBroke) {
            // 1900 .. 2100: the deleted item swells 0.82 -> 1.15 and fades; a grey ring puffs out
            if (t < LAND_PUFF + 50L) {
                val x = (t.toFloat() / LAND_PUFF).coerceIn(0f, 1f)
                val gone = lt.optJSONObject("space")?.optJSONArray("bags")?.let { bags ->
                    (0 until bags.length()).mapNotNull { bags.optJSONObject(it) }
                        .firstOrNull { it.optInt("bag") == ld.optInt("bag") }?.optJSONArray("items")?.let { its ->
                            (0 until its.length()).mapNotNull { its.optJSONObject(it) }.firstOrNull { it.optInt("slot") == ld.optInt("slot") } }
                }
                if (gone != null && x < 1f) {
                    val sv = c.saveLayerAlpha(RectF(tile).apply { inset(-40f, -40f) }, (255 * (1f - x)).toInt())
                    val sc = 0.82f + (1.15f - 0.82f) * x
                    c.scale(sc, sc, tile.centerX(), tile.centerY())
                    val cm = ColorMatrix().apply { setSaturation(0f) }
                    val gp = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
                    val sv2 = c.saveLayer(RectF(tile).apply { inset(-40f, -40f) }, gp)
                    BagsView.drawSlot(c, tile, gone, bagPaints)
                    c.restoreToCount(sv2)
                    c.restoreToCount(sv)
                }
                val rx = (t.toFloat() / 250f).coerceIn(0f, 1f)
                if (rx < 1f) {
                    val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        style = Paint.Style.STROKE; strokeWidth = 6f; color = Color.argb((180 * (1f - rx)).toInt(), 170, 170, 170) }
                    c.drawCircle(tile.centerX(), tile.centerY(), tile.width() * (0.35f + 0.45f * rx), ring)
                }
            }
        }
        for (f in flights) {
            val tile = msTiles[f.tile] ?: continue
            val f0 = f.at; val f1 = f.at + LAND_FLY; val g1 = f1 + LAND_GLOW
            // 2100 .. 2650: THE LANDING: the loot item's icon flies on an arc from its card to the freed tile
            val icon = Icons.get(f.icon)
            val qc = Theme.quality(f.q)
            if (t in f0 until f1) {
                val x = ((t - f0).toFloat() / LAND_FLY).coerceIn(0f, 1f)
                val e = lootCurve.getInterpolation(x)
                val card = msCards.firstOrNull { it.first == f.from }?.second
                val k0 = (card?.height() ?: 80f) / 46f
                val from = card?.let { RectF(it.left + 5f * k0, it.top + 4f * k0, it.left + 42f * k0, it.top + 41f * k0) }
                    ?: RectF(r.left + 60f, r.top + 200f, r.left + 120f, r.top + 260f)
                val ctrlX = (from.centerX() + tile.centerX()) / 2f
                val ctrlY = min(from.centerY(), tile.centerY()) - 160f
                val u = 1f - e
                val px = u * u * from.centerX() + 2f * u * e * ctrlX + e * e * tile.centerX()
                val py = u * u * from.centerY() + 2f * u * e * ctrlY + e * e * tile.centerY()
                val size = (from.width() + (tile.width() - from.width()) * e) * (1f + 0.15f * (1f - abs(2f * e - 1f)))
                val dst = RectF(px - size / 2f, py - size / 2f, px + size / 2f, py + size / 2f)
                if (icon != null) c.drawBitmap(icon, null, dst, null)
                c.drawRect(dst, Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 3f; color = qc })
            }
            // 2650 .. 2950: it lands: the item in its tile, a gold glow fading out
            if (t >= f1) {
                val landed = JSONObject().apply {
                    put("icon", f.icon); put("quality", f.q); put("count", f.count)
                    put("name", f.name); put("id", 1)
                }
                BagsView.drawSlot(c, tile, landed, bagPaints)
                if (t < g1) {
                    val gx = 1f - (t - f1).toFloat() / LAND_GLOW
                    val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        shader = RadialGradient(tile.centerX(), tile.centerY(), tile.width() * 0.9f,
                            Color.argb((170 * gx).toInt(), 255, 210, 90), Color.argb(0, 255, 210, 90), Shader.TileMode.CLAMP)
                        xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD)
                    }
                    c.drawCircle(tile.centerX(), tile.centerY(), tile.width() * 0.9f, glow)
                }
            }
        }
        c.restoreToCount(save)
        return true
    }

    // ---- LOOTWIN_SPEC 8 (APPROVED "as drawn", 2026-10-05): BAGS FULL AT A QUEST GIVER
    private val MS_COLS = 6                              // Make Space's tiles per row (the addon's N.MS_COLS)
    // 1.0.9: the bag pane's scroll (content px, eased toward msScrollTo) and the tooltip's fade during a hold
    private var msScroll = 0f
    private var msScrollTo = 0f
    private var msScrollAt = 0L
    private var msFollowed: String? = null                 // the chosen tile the scroll last followed (a finger's scroll stays until it moves)
    private var msPane = RectF()                            // the bag pane as last drawn (its own touch scroll)
    private var msDrag = false
    private var msPaneAt = 0L                               // when the bag pane was last drawn (a drag there is the pane's)
    private var msTipA = 1f
    private var msTipAt = 0L
    private val MS_SCROLL_TAU_MS = 70.0
    private val MS_TIP_FADE_MS = 150f
    private val MS_EDGE = 40f                                // the pane's edge shade (36 px) and a little more
    private var qSpaceAt = 0L
    private var qSpaceGoneAt = 0L                        // when the quest's Make Space last went (a refusal within 2 s keeps its place)
    private var qStrip = RectF()                         // the quest page's strip, from its last draw

    /**
     * i182 (feat/professions-pass): the craft's Make Space as the loot's layout reads it: ONE card (what the craft makes, its count), the
     * recipe's name over it ("For the craft"), and the Disenchant button (doc.craft.de, its iact cell `space.act.de`) when the character
     * knows Disenchant. Make Space ending gives the room back on its recipe with Create ready; the craft waits for the player's A
     */
    private fun craftLt(cr: JSONObject, sp: JSONObject): JSONObject {
        val items = JSONArray()
        if (cr.optInt("icon", 0) > 0 || cr.optString("name").isNotEmpty())
            items.put(JSONObject().put("i", -1).put("icon", cr.optInt("icon")).put("name", cr.optString("name", ""))
                .put("q", cr.optInt("q", 1)).put("count", max(1, cr.optInt("count", 1))))
        val out = JSONObject().put("items", items).put("space", sp).put("act", sp.optJSONObject("act") ?: JSONObject())
            .put("wcCraft", cr.optString("title", "").ifEmpty { cr.optString("name", "The craft") })
        if (cr.optBoolean("de") && slotOf(sp.optJSONObject("act") ?: JSONObject(), "de") >= 0) out.put("wcDe", true)
        return out
    }

    /** the quest's Make Space as the loot's layout reads it: one card (the quest's item), the quest's name, its cells / act */
    private fun questLt(q: JSONObject, sp: JSONObject): JSONObject {
        val want = sp.optJSONObject("want")
        val items = JSONArray()
        val all = want?.let { arr(it, "items") } ?: emptyList()
        if (all.size >= 2) {
            // LOOTWIN 9: EVERY reward (the fixed ones, then the chosen one), card i = -1, -2, ...
            for ((k, x) in all.withIndex())
                items.put(JSONObject().put("i", -1 - k).put("icon", x.optInt("icon")).put("name", x.optString("name", ""))
                    .put("q", x.optInt("q", 1)).put("count", max(1, x.optInt("count", 1))))
        } else if (want != null && want.optInt("icon", 0) > 0)
            items.put(JSONObject().put("i", -1).put("icon", want.optInt("icon")).put("name", want.optString("name", ""))
                .put("q", want.optInt("q", 1)).put("count", max(1, want.optInt("count", 1))))
        return JSONObject().put("items", items).put("space", sp).put("act", sp.optJSONObject("act") ?: JSONObject())
            .put("wcQuest", want?.optString("title", "")?.ifEmpty { null } ?: q.optString("title", "The quest"))
    }

    /**
     * 0 .. 500 ms: the quest page as it was, the game's own "Inventory is full." fading in (120 .. 270) in the strip's middle;
     * 500 .. 800: Make Space SOLID underneath, the quest page fading off the top; then Make Space alone (section 7's).
     */
    private fun questSpace(c: Canvas, r: RectF, q: JSONObject, sp: JSONObject, npc: String, now: Long) {
        val t = now - (if (qSpaceAt > 0L) qSpaceAt else now)
        val qlt = questLt(q, sp)
        if (t >= 800L) { makeSpace(c, r, qlt, sp, now); return }
        if (t >= 500L) makeSpace(c, r, qlt, sp, now)
        val a = if (t < 500L) 1f else 1f - lootCurve.getInterpolation(((t - 500L) / 300f).coerceIn(0f, 1f))
        val sv = c.saveLayerAlpha(r, (255 * a).toInt().coerceIn(0, 255))
        questWindow(c, r, q, npc, now)
        val strip = qStrip
        val ra = ((t - 120L) / 150f).coerceIn(0f, 1f)
        if (ra > 0f) c.drawText(Tr.t("Inventory is full."), strip.centerX(), strip.top + 79f,
            UiKit.bodyPaint(32f, Color.argb((255 * ra).toInt(), 255, 26, 26)).apply { textAlign = Paint.Align.CENTER })
        c.restoreToCount(sv)
        hits.clear()                                     // no touches while the page turns into Make Space
        postInvalidateOnAnimation()
    }

    private fun makeSpace(c: Canvas, r: RectF, lt: JSONObject, sp: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val act = lt.optJSONObject("act")
        val top = r.top + 156f
        // LEFT: what is still in the loot
        val ch = 80f; val cw = 420f; val x0 = inner.left + 14f
        val wq = lt.optString("wcQuest", "")
        val wc = lt.optString("wcCraft", "")
        if (wc.isNotEmpty()) {
            // i182: "For the craft" over the recipe's name, then ONE card: what it makes (the quest's layout)
            c.drawText(Tr.t("For the craft"), inner.left + 144f, top - 44f, UiKit.bodyPaint(22f, Theme.textDim))
            c.drawText(Tr.t(fit(UiKit.bodyPaint(26f, Theme.gold), TipStack.strip(wc), cw - 130f)), inner.left + 144f, top - 12f,
                UiKit.bodyPaint(26f, Theme.gold))
        } else if (wq.isNotEmpty()) {
            // LOOTWIN 8: "For the quest" over the quest's name, then ONE card: the quest's item
            // right of the window's portrait ring, in the cards' text column (UI Art's check)
            c.drawText(Tr.t("For the quest"), inner.left + 144f, top - 44f, UiKit.bodyPaint(22f, Theme.textDim))
            c.drawText(Tr.t(fit(UiKit.bodyPaint(26f, Theme.gold), TipStack.strip(wq), cw - 130f)), inner.left + 144f, top - 12f,
                UiKit.bodyPaint(26f, Theme.gold))
        } else c.drawText(Tr.t("Still in the loot"), inner.left + 144f, top - 10f, UiKit.bodyPaint(24f, Theme.textDim))
        msCards.clear(); msTiles.clear()
        // LOOTWIN 9 (several rewards): how many slots the rewards need, and how many are free now
        val wantQ = if (wq.isNotEmpty()) sp.optJSONObject("want") else null
        val need = wantQ?.optInt("need", 0) ?: 0
        val multi = need >= 2 && arr(lt, "items").size >= 2
        val free = if (msStripText != null && multi) need else (wantQ?.optInt("free", 0) ?: 0).coerceIn(0, need.coerceAtLeast(0))
        val shown = arr(lt, "items").take(4)
        for ((k, it) in shown.withIndex()) {
            val card = RectF(x0, top + 8f + k * (ch + 10f), x0 + cw, top + 8f + k * (ch + 10f) + ch)
            val i = it.optInt("i")
            msCards.add(i to card)
            val a = msCardAlphaOf?.invoke(i) ?: (if (i == msCardFade) msCardAlpha else 255)
            UiKit.lootCard(c, card, itemIcon(it), it.optString("name", ""), it.optInt("q", 1), max(1, it.optInt("count", 1)),
                if (it.optBoolean("quest")) 1 else 0, it.optBoolean("coin"), it.optBoolean("locked"), alpha = a)
            // the game's tick at the card's right end: its room is ready (one card per free slot, in order)
            if (multi && k < free && a > 0) UiKit.tex("check_tick")?.let { tk ->
                val tp = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = a }
                c.drawBitmap(tk, null, RectF(card.right - 52f, card.centerY() - 20f, card.right - 12f, card.centerY() + 20f), tp)
            }
        }
        if (multi) {
            var ly = top + 8f + shown.size * (ch + 10f)
            val more = arr(lt, "items").size - shown.size
            if (more > 0) { c.drawText(Tr.t("+$more more"), x0 + 6f, ly + 22f, UiKit.bodyPaint(24f, Theme.textDim)); ly += 32f }
            val col = when {
                free <= 0 -> Color.rgb(255, 64, 64)
                free >= need -> Color.rgb(30, 255, 0)
                else -> Theme.gold
            }
            c.drawText(Tr.t("$free of $need slots free"), x0 + 6f, ly + 32f, UiKit.bodyPaint(28f, col))
            if (free < need) c.drawText(Tr.t("Each item needs a slot of its own"), x0 + 6f, ly + 64f, UiKit.bodyPaint(21f, Theme.textDim))
        }
        // the tiles deleted for the quest keep a thin gold rim until a reward lands in them
        val freedKeys = if (multi && msStripText == null)
            arr(sp.optJSONObject("want") ?: JSONObject(), "freed").map { "${it.optInt("bag")} ${it.optInt("slot")}" }.toSet() else emptySet()
        val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = 3f
            color = Color.argb(200, Color.red(Theme.gold), Color.green(Theme.gold), Color.blue(Theme.gold)) }
        // RIGHT: only the general bags, Bags' own tiles
        val gx = x0 + cw + 40f
        // EXACTLY MS_COLS tiles to a row, each bag on its own rows: the addon's cursor walks this same layout (addon i87,
        // the user 10-06: "some of the items in the bags appear to not be selectable" -- the cursor walked 7 wide, the screen 6)
        val gap = 8f; val cols = MS_COLS
        val s = min(76f, (inner.right - 8f - gx - gap * (cols - 1)) / cols)
        val chosen = cur?.takeIf { it.startsWith("bag ") } ?: ltPick
        // 1.0.9 (the user: "when deleting Items, some of them clip off the bottom, and I cannot see them, the menu should sort of
        // dynamically scroll"): THE BAG PANE SCROLLS. Its content is laid out first; the chosen tile is kept fully in view (with its
        // bag's name over a first row), eased (MS_SCROLL_TAU_MS); a finger drags it too; a gold arrow at an edge says there is more.
        // i182: THE DISENCHANT BUTTON at the top of the bag pane (the craft's Make Space, Disenchant known): Up from the top row
        // reaches it (the add-on's "lootde"); A or a finger ends Make Space for the Disenchant grid. The pane starts under it
        val deBox = if (lt.optBoolean("wcDe")) RectF(gx - 6f, top - 38f, inner.right - 8f, top + 34f) else null
        val paneTop = if (deBox != null) deBox.bottom + 10f else top - 34f
        val paneBot = inner.bottom - UiKit.STRIP - 8f
        var ly = 0f; var c0 = -1f; var c1 = -1f
        for (e in arr(sp, "bags")) {
            val b = e.optInt("bag")
            ly += 32f
            val ids = HashMap<Int, Int>()
            for (it in arr(e, "items")) ids[it.optInt("slot")] = it.optInt("id", 0)
            val n = e.optInt("slots", 0)
            for (k in 0 until n) {
                val sl = k + 1
                if ("bag $b $sl ${ids[sl] ?: 0}" == chosen) {
                    val by = ly + (k / cols) * (s + gap)
                    // clear of the edge's shade and arrow (MS_EDGE): the bag's name over a first row, the shade's height otherwise
                    c0 = if (k < cols) by - 32f - 8f else by - MS_EDGE; c1 = by + s + MS_EDGE
                }
            }
            ly += ((n + cols - 1) / cols) * (s + gap) + 6f
        }
        if ((sp.optJSONArray("skipped")?.length() ?: 0) > 0) ly += 30f
        ly += 8f
        val paneH = paneBot - paneTop
        val maxScroll = max(0f, ly - paneH)
        if (chosen != msFollowed && c0 >= 0f) {
            msFollowed = chosen
            if (c0 < msScrollTo) msScrollTo = c0 else if (c1 > msScrollTo + paneH) msScrollTo = c1 - paneH
        }
        msScrollTo = msScrollTo.coerceIn(0f, maxScroll)
        val dtS = if (msScrollAt > 0L) (now - msScrollAt).coerceIn(0L, 100L) else 0L
        msScrollAt = now
        msScroll = if (abs(msScrollTo - msScroll) < 3f) msScrollTo
            else msScroll + (msScrollTo - msScroll) * (1f - kotlin.math.exp(-dtS / MS_SCROLL_TAU_MS)).toFloat()
        msScroll = msScroll.coerceIn(0f, maxScroll)
        if (msScroll != msScrollTo) postInvalidateOnAnimation()
        msPane = RectF(gx - 6f, paneTop, inner.right, paneBot); msPaneAt = System.currentTimeMillis()
        val sc0 = c.save()
        c.clipRect(msPane)
        var y = paneTop - msScroll
        // the hold, known before the tiles are drawn (the chosen item sinks and greys with it)
        val holdIdE = sp.optJSONObject("hold")?.optString("id")
        val heldE = if (msStripText != null) 0f else max(max(
            if (holdIdE != null && holdIdE == ltHoldSeen) ((now - ltHoldSeenAt) / 1000f).coerceIn(0f, 1f) else 0f,
            if (ltTouchHoldAt > 0L && pressed == "lt:hold") ((now - ltTouchHoldAt) / 1000f).coerceIn(0f, 1f) else 0f),
            if (ltPadHoldAt > 0L) ((now - ltPadHoldAt) / 1000f).coerceIn(0f, 1f) else 0f)
        var chosenBox: RectF? = null
        var chosenItem: JSONObject? = null
        // the breaks under way ([ltEnd]): a slot that no longer holds its item is the game's word (live documents only: a landing's
        // frozen Make Space still shows it)
        if (msStripText == null) for (k in ltEnd.keys()) if (ltItemOf(sp, k) == null) ltEnd.confirm(k, now)
        ltEnd.prune(now)
        ltEndItems.keys.retainAll(ltEnd.keys().toSet())
        val breaking = ArrayList<Pair<RectF, String>>()
        UiKit.asNumber(bagPaints.count, shadow = false)
        for (e in arr(sp, "bags")) {
            val b = e.optInt("bag")
            c.drawText(Tr.t(e.optString("name", "Bag")), gx + 2f, y + 24f, UiKit.bodyPaint(22f, Theme.textDim))
            y += 32f
            val byS = HashMap<Int, JSONObject>()
            for (it in arr(e, "items")) byS[it.optInt("slot")] = it
            val n = e.optInt("slots", 0)
            for (k in 0 until n) {
                val sl = k + 1
                val bx = gx + (k % cols) * (s + gap); val by = y + (k / cols) * (s + gap)
                val box = RectF(bx, by, bx + s, by + s)
                val it = byS[sl]
                val key = "bag $b $sl ${it?.optInt("id", 0) ?: 0}"
                msTiles["$b $sl"] = box
                // this slot's break, by the item it held (the live list may already show the slot empty, or the landing's item in it)
                val endKey = ltEnd.keys().firstOrNull { k -> k.startsWith("bag $b $sl ") && ltEnd.state(k, now) != null }
                val st = endKey?.let { k -> ltEnd.state(k, now) }
                if (endKey != null && st != null && st.phase != HoldEnd.Phase.BACK) breaking.add(RectF(box) to endKey)
                when {
                    msHide == "$b $sl" || "$b $sl" in msHideSet -> BagsView.drawSlot(c, box, null, bagPaints)
                    // the delete went: the item breaks over its EMPTY slot (UiKit.itemBreak, drawn below), and the slot stays empty while
                    // the game answers (the kit's spinner on it once the break is over)
                    st != null && st.phase != HoldEnd.Phase.BACK -> BagsView.drawSlot(c, box, null, bagPaints)
                    // refused (or no word): the item fades back into its slot
                    st != null && it != null && endKey == key -> {
                        BagsView.drawSlot(c, box, null, bagPaints)
                        val sv = c.saveLayerAlpha(RectF(box).apply { inset(-4f, -4f) }, (255 * st.f).toInt().coerceIn(0, 255))
                        BagsView.drawSlot(c, box, it, bagPaints)
                        c.restoreToCount(sv)
                    }
                    key == chosen && heldE > 0f && it != null -> {
                        // LOOTWIN 7 (900 .. 1900 ms): the item sinks to 0.82 and loses its colour with the hold
                        BagsView.drawSlot(c, box, null, bagPaints)
                        val cm = ColorMatrix().apply { setSaturation(1f - heldE) }
                        val lp = Paint().apply { colorFilter = ColorMatrixColorFilter(cm) }
                        val sv = c.saveLayer(box, lp)
                        val sc = 1f - 0.18f * heldE
                        c.scale(sc, sc, box.centerX(), box.centerY())
                        BagsView.drawSlot(c, box, it, bagPaints)
                        c.restoreToCount(sv)
                        UiKit.holdTile(c, box, heldE)
                    }
                    else -> BagsView.drawSlot(c, box, it, bagPaints)
                }
                if ("$b $sl" in freedKeys) c.drawRect(RectF(box).apply { inset(1.5f, 1.5f) }, rim)
                if (box.bottom > msPane.top && box.top < msPane.bottom)
                    hits.add(RectF(box.left, max(box.top, msPane.top), box.right, min(box.bottom, msPane.bottom)) to "lt:$key")
                if (key == chosen) { chosenBox = box; chosenItem = it }
            }
            y += ((n + cols - 1) / cols) * (s + gap) + 6f
        }
        val skipped = arr(sp, "skipped").let { a -> (0 until (sp.optJSONArray("skipped")?.length() ?: 0)).mapNotNull { sp.optJSONArray("skipped")?.optString(it) } }
        if (skipped.isNotEmpty())
            c.drawText(Tr.t("Not shown: your " + skipped.joinToString(" and ") { it.lowercase() } + " (they can't hold this loot)"),
                gx + 2f, y + 22f, UiKit.bodyPaint(20f, Theme.dim))
        chosenBox?.let { UiKit.focus(c, it) }
        c.restoreToCount(sc0)
        deBox?.let { db ->
            val on = cur == "lootde"
            if (on) UiKit.button(c, db, "Disenchant", "rev_a", kitState("act:lootde"))
            else UiKit.button(c, db, "Disenchant", kitState("act:lootde"))
            if (on) UiKit.focus(c, db)
            act?.let { slotOf(it, "de") }?.let { if (it >= 0) hits.add(db to "act:lootde|$it") }
        }
        // more above / below: a soft shade at that edge and the kit's small gold arrow in it
        if (maxScroll > 1f) {
            val sh = Paint()
            if (msScroll > 1f) {
                sh.shader = LinearGradient(0f, msPane.top, 0f, msPane.top + MS_EDGE - 4f, Color.argb(150, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawRect(msPane.left, msPane.top, msPane.right, msPane.top + MS_EDGE - 4f, sh)
                UiKit.moveArrowsUpDown(c, RectF(msPane.left, msPane.top + 4f, msPane.right, msPane.top + 30f), up = true, down = false,
                    size = 18f, width = 26f, around = true)
            }
            if (msScroll < maxScroll - 1f) {
                sh.shader = LinearGradient(0f, msPane.bottom - MS_EDGE + 4f, 0f, msPane.bottom, Color.TRANSPARENT, Color.argb(150, 0, 0, 0), Shader.TileMode.CLAMP)
                c.drawRect(msPane.left, msPane.bottom - MS_EDGE + 4f, msPane.right, msPane.bottom, sh)
                UiKit.moveArrowsUpDown(c, RectF(msPane.left, msPane.bottom - 30f, msPane.right, msPane.bottom - 4f), up = false, down = true,
                    size = 18f, width = 26f, around = true)
            }
        }
        // the tooltip, out of the way while the hold runs (the user: "Once I start to hold A, I want the tooltip to fade out of the
        // way"): to 0 in MS_TIP_FADE_MS from the hold's start, back as fast when it is let go early
        val dtT = if (msTipAt > 0L) (now - msTipAt).coerceIn(0L, 100L) else 0L
        msTipAt = now
        val tipWant = if (heldE > 0f || breaking.isNotEmpty()) 0f else 1f
        msTipA = if (tipWant < msTipA) max(tipWant, msTipA - dtT.toFloat() / MS_TIP_FADE_MS) else min(tipWant, msTipA + dtT.toFloat() / MS_TIP_FADE_MS)
        if (msTipA != tipWant) postInvalidateOnAnimation()
        // the item breaks in half, greys and fades (the user's pick for the items); a blue / purple one waits for the game's Yes / No
        for ((bx, key) in breaking) {
            val st = ltEnd.state(key, now) ?: continue
            val itm = ltEndItems[key] ?: continue
            if (st.phase == HoldEnd.Phase.PLAY) UiKit.itemBreak(c, bx, st.f) { cc -> BagsView.drawSlot(cc, bx, itm, bagPaints) }
            else if (st.phase == HoldEnd.Phase.WAIT && bx.bottom > msPane.top && bx.top < msPane.bottom) UiKit.waitOverlay(c, bx)
        }
        if (ltEnd.keys().any { ltEnd.state(it, now) != null } || now - dzFireAt < CAST_FINISH_MS) postInvalidateOnAnimation()
        // THE TOOLTIP BY THE CURSOR: beside the chosen slot, flipped left at the edge, raised above the strip, never cut
        val strip = UiKit.strip(c, inner)
        if (chosen != null && chosenBox != null && msStripText == null && msTipA > 0.01f && chosenBox!!.bottom > msPane.top &&
            chosenBox!!.top < msPane.bottom) tipFor(chosen)?.let { t ->
            val box = chosenBox!!
            val tl = c.saveLayerAlpha(null, (255 * msTipA).toInt())
            val tw = 420f; val g = 12f
            var ty = box.top
            val tx = when {
                box.right + g + tw <= inner.right - 8f -> box.right + g
                box.left - g - tw >= gx - 4f -> box.left - g - tw
                else -> { ty = box.bottom + g; val hi = inner.right - 8f - tw; if (hi >= gx) (box.centerX() - tw / 2f).coerceIn(gx, hi) else gx }
            }
            tipStack.draw(c, tx, ty, tw, chosenItem?.let { TipStack.strip(it.optString("name", "")) }?.takeIf { it.isNotEmpty() }
                ?: (t.optJSONArray("lines")?.optJSONObject(0)?.optString("t") ?: ""), chosenItem?.optInt("quality", 1) ?: 1, t,
                r.top + 112f, inner.bottom - UiKit.STRIP - 10f, tx, compareHeld = false, hint = false)
            c.restoreToCount(tl)
        }
        // the strip: the words; Hold to delete (A) with its ring; Back (B)
        val bw = 300f; val bh = strip.height() - 30f
        val back = RectF(strip.right - 8f - bw, strip.centerY() - bh / 2f + 2f, strip.right - 8f, strip.centerY() + bh / 2f + 2f)
        val del = RectF(back.left - 16f - 340f, back.top, back.left - 16f, back.bottom)
        val holdId = sp.optJSONObject("hold")?.optString("id")
        if (holdId != ltHoldSeen) {
            // fix/hold-delete-anim: the controller's hold let go after the app's own full second on the item still chosen: the add-on
            // (whose second began before the app saw the hold) ran the delete on that release - its break starts now, not at the
            // answer's later trip (the answer, a refusal or no word still decide: [holdAck], DZ_WAIT_MS)
            val was = ltHoldSeen
            if (holdId == null && was != null && now - ltHoldSeenAt >= 1000L && was == chosen && msStripText == null && docCurrent) ltCommit(was, now)
            ltHoldSeen = holdId; ltHoldSeenAt = now
        }
        val ctlHeld = if (holdId != null) ((now - ltHoldSeenAt) / 1000f).coerceIn(0f, 1f) else 0f
        val touchHeld = if (ltTouchHoldAt > 0L && pressed == "lt:hold") ((now - ltTouchHoldAt) / 1000f).coerceIn(0f, 1f) else 0f
        val padHeld = if (ltPadHoldAt > 0L) ((now - ltPadHoldAt) / 1000f).coerceIn(0f, 1f) else 0f
        val held = if (msStripText != null) 0f else max(max(ctlHeld, touchHeld), padHeld)
        val canDel = chosenItem != null
        // the landing: the strip's buttons are gone, its line says what landed
        msStripText?.let { line ->
            if (line.isNotEmpty()) c.drawText(Tr.t(line), strip.left + 20f, strip.centerY() + 10f,
                if (msStripGreen) UiKit.bodyPaint(26f, Color.rgb(30, 255, 0)) else UiKit.bodyPaint(28f, Theme.gold))
            UiKit.windowFrame(c, r, "Inventory is full.", Icons.get(133639), Color.rgb(255, 32, 32), close = false)
            return
        }
        // THE BUTTON FILLS LIKE THE GAME'S CAST BAR (the user's pick of three, 15 Oct: option 1): its plate fills left to right with the
        // cast bar's fill and spark as the hold goes, and the moment it is full the cast bar's completion glow lights the whole button
        // and fades (CAST_FINISH_MS); the item above breaks meanwhile (UiKit.itemBreak). The glyph and the words stay on top.
        val finishT = if (dzFireAt > 0L) now - dzFireAt else -1L
        val finish = if (finishT in 0 until CAST_FINISH_MS) finishT.toFloat() / CAST_FINISH_MS else -1f
        UiKit.buttonCastFill(c, del, MakeSpaceFill.label(ctlHeld, padHeld), "rev_a",
            if (!canDel) UiKit.Button.DISABLED else if (held > 0f) UiKit.Button.DOWN else UiKit.Button.UP,
            if (finish >= 0f) 1f else held, finish)
        if (canDel) hits.add(del to "lt:hold")
        UiKit.button(c, back, if (sp.optJSONObject("want")?.optBoolean("anyway") == true) "Accept anyway" else "Back", UiKit.backGlyph(),
            kitState("act:lootback"))
        act?.let { slotOf(it, "back") }?.let { if (it >= 0) hits.add(back to "act:lootback|$it") }
        if (held in 0.001f..0.999f) postInvalidateOnAnimation()
        // what the game / the addon answered takes the words' place for its 4 s
        if (!resultLine(c, strip.left + 20f, del.left - 20f, strip.centerY() + 2f, now))
            c.drawText(Tr.t(if (wc.isNotEmpty()) "Make space for the craft" else "Choose what to delete to make space"), strip.left + 20f,
                strip.centerY() + 10f, UiKit.bodyPaint(26f, Theme.textDim))
        UiKit.windowFrame(c, r, "Inventory is full.", Icons.get(133639), Color.rgb(255, 32, 32), close = false)

        // BLUE / PURPLE: one plain Yes / No after the hold
        sp.optJSONObject("rare")?.let { rr ->
            hits.clear()
            UiKit.cover(c, r)
            val w = r.width()
            val d = RectF((w - 1000f) / 2f, 270f, (w + 1000f) / 2f, 690f)
            UiKit.dialog(c, d)
            val q = rr.optInt("q", 3)
            c.drawText(Tr.t("Delete this " + (if (q >= 4) "Epic" else "Rare") + " item?"), w / 2f, d.top + 100f,
                UiKit.bodyPaint(28f, Color.WHITE).apply { textAlign = Paint.Align.CENTER })
            // the name in its quality colour; never a blank line (the tooltip's first line when the addon could not read it)
            val rname = rr.optString("name", "").ifEmpty { doc?.optJSONObject("tip")?.optJSONArray("lines")?.optJSONObject(0)?.optString("t", "") ?: "" }
                .ifEmpty { "this item" }
            c.drawText(Tr.t(TipStack.strip(rname)), w / 2f, d.top + 156f, UiKit.bodyPaint(38f, Theme.quality(q)).apply { textAlign = Paint.Align.CENTER })
            c.drawText(Tr.t("This cannot be undone."), w / 2f, d.top + 202f, UiKit.bodyPaint(26f, Theme.dim).apply { textAlign = Paint.Align.CENTER })
            val yes = RectF(w / 2f - 14f - 380f, d.bottom - 72f - 111f, w / 2f - 14f, d.bottom - 72f)
            val no = RectF(w / 2f + 14f, yes.top, w / 2f + 14f + 380f, yes.bottom)
            UiKit.button(c, yes, "Yes", "rev_a", kitState("lt:yes"))
            UiKit.button(c, no, "No", UiKit.backGlyph(), kitState("act:lootno"))
            val bag = rr.optInt("bag"); val sl = rr.optInt("slot")
            val rc = lootCells(bag)?.optInt("rare", -1) ?: -1
            if (rc >= 0) hits.add(yes to "lt:yes $bag $sl $rc")
            act?.let { slotOf(it, "no") }?.let { if (it >= 0) hits.add(no to "act:lootno|$it") }
        }
    }

    // ---- QUEST LOG FULL (Interact i175; the user, 2026-11-29: "When accepting a quest and my questlog is full, I want to make a new
    // screen that pops up similar to our delete Item screen that basically let's me choose a quest to abandon to make space, sorted by
    // the quests that are low level"). MAKE SPACE'S WINDOW: the marble ground, the quest to accept on the left where Make Space names the
    // quest, the list where its bags are (one column, the add-on's order: grey first, then by level), the strip's words and its two
    // buttons, the red title. A row is the game's quest line: the level and the name in the difficulty colour, the zone and a small
    // progress hint under it. i176 (the user's pick: "Confirm like delete-item"): MAKE SPACE'S HOLD - A held 1 s on a quest abandons it
    // (the add-on's hold: its row and the cast-bar button fill), a short A only shows "Hold A to abandon"; a finger held 1 s on a row, or
    // on Hold to abandon (for the row it chose), taps that row's abandon cell at the full second; a short tap only chooses and hints.
    private val QF_ROW = 88f
    private val QF_GAP = 8f
    // the user, 2026-11-30: "When abandoning a quest do a little animation of the spot burning up and disappearing" ([QuestBurn]).
    // fix/hold-delete-anim (the user on test 1610: "its like freezing and then just abanaoning the quest, if I accpect another quest
    // right away it plays the burning animation of the old one at the strart of that"): the burn waited for the list to drop the quest,
    // and the add-on closes this screen in that very document (the game took the quest: the offer is taken again), so it never showed;
    // the quest stayed awaited, and the next Quest log full screen's first list (without it) burned it there. Now the burn STARTS as the
    // hold completes (our tap went, or the add-on's wait / answer names the quest), keyed by the quest's id and by this screen ([qfSess]:
    // a new screen forgets the last one's); it plays over the round trip; the row closes on the game's word (the list without it, the
    // add-on's "gone", or the screen closing after it: [qfOut] keeps the screen on until the burn is over); "still" / a refusal / no word
    // in [QF_END_WAIT_MS] brings the row back ([HoldEnd])
    private val QF_END_WAIT_MS = 5_000L              // (the add-on answers within its QF_LATEST 3 s)
    private val QF_END_BACK_MS = 240L
    private val qfEnd = HoldEnd(QuestBurn.BURN_MS, QuestBurn.CLOSE_MS, QF_END_BACK_MS, QF_END_WAIT_MS)
    private val qfEndRows = HashMap<Int, Pair<Int, QuestFull.Row>>()   // quest id -> its place when last listed, and its row as drawn
    private var qfSess = Int.MIN_VALUE                // the screen's own count (doc.qfull.k): a new screen = nothing of the last one's
    private var qfSaidSeen: String? = null            // the add-on's word (doc.qfull.said), as last seen: acted on once per change
    private var qfOut: JSONObject? = null             // the screen as it closed with a burn still playing (drawn frozen until it ends)
    private var qfHoldSeen: Int? = null              // the add-on's hold (doc.qfull.hold) and since when the app saw it
    private var qfHoldSeenAt = 0L
    private var qfPadHoldAt = 0L                     // the controller's A held (Home's read-only reader), on a row
    private var qfTouchHoldAt = 0L                   // (SystemClock.uptimeMillis) a finger on a row or on Hold to abandon: since when, and for which quest
    private var qfTouchId = -1
    private var qfTouchFired = false
    private var qfFireAt = 0L                        // the full second: the button's completion glow
    private var qfPick = -1                          // a finger's chosen row, while no controller press came after it
    private var qfPickNav = -1
    private var qfHintSeen = -1                      // the add-on's count of short A presses, as last seen
    private var qfHintAt = 0L

    private fun qfColour(t: QuestTier): Int = when (t) {
        QuestTier.TRIVIAL -> Theme.questGrey
        QuestTier.STANDARD -> Theme.questGreen
        QuestTier.DIFFICULT -> Theme.questYellow
        QuestTier.VERY_DIFFICULT -> Theme.questOrange
        QuestTier.IMPOSSIBLE -> Theme.questRed
        QuestTier.UNKNOWN -> Theme.gold
    }

    private fun qfScreen(): QuestFull.Screen? = doc?.optJSONObject("qfull")?.let { QuestFull.parse(it) }

    /** the row the screen works on: a finger's choice (until the controller moves), else the controller's cursor */
    private fun qfChosen(s: QuestFull.Screen): Int =
        if (qfPick >= 0 && qfPickNav == navN && s.rows.any { it.id == qfPick }) qfPick else QuestFull.idOf(cur) ?: -1

    /** a finger went down on a row ("qf:row <id>|<cell>") or on Hold to abandon: the hold starts */
    private fun qfTouchDown(hit: String) {
        val s = qfScreen() ?: return
        if (QuestFull.waiting(s) || QuestFull.done(s)) return
        qfTouchId = if (hit.startsWith("qf:row ")) hit.substring(7).substringBefore('|').toIntOrNull() ?: -1 else qfChosen(s)
        qfTouchHoldAt = SystemClock.uptimeMillis(); qfTouchFired = false
        removeCallbacks(qfTouchFire); postDelayed(qfTouchFire, QuestFull.HOLD_MS)
    }

    /** the finger let go: a full second already abandoned ([qfTouchFire]); shorter = a row chosen and the hint */
    private fun qfTouchUp(hit: String) {
        removeCallbacks(qfTouchFire)
        val held = SystemClock.uptimeMillis() - qfTouchHoldAt
        qfTouchHoldAt = 0L
        if (!qfTouchFired && held >= QuestFull.HOLD_MS && qfTouchId >= 0) qfFire(qfTouchId)       // the timer was late
        else if (!qfTouchFired) {
            if (hit.startsWith("qf:row ") && qfTouchId >= 0) { qfPick = qfTouchId; qfPickNav = navN }
            qfHintAt = System.currentTimeMillis()
        }
        qfTouchFired = false
        invalidate()
    }

    private val qfTouchFire = Runnable {
        if (!(pressed.startsWith("qf:row ") || pressed == "qf:hold") || qfTouchHoldAt <= 0L ||
            SystemClock.uptimeMillis() - qfTouchHoldAt < QuestFull.HOLD_MS - 20L) return@Runnable
        qfTouchFired = true
        if (qfTouchId >= 0) qfFire(qfTouchId)
        invalidate()
    }

    private fun qfFire(id: Int) {
        val s = qfScreen() ?: return
        val row = s.rows.firstOrNull { it.id == id } ?: run { note("Choose a quest first", false); return }
        // the hold is complete: the abandon's ONE tap, and (only when it went) the burn from this moment
        if (send("qfdel ${row.id}", row.slot)) qfCommit(row.id, fxClock(), s)
    }

    /** quest [id]'s abandon went to the game at [now] (our tap, or the add-on's wait / answer): its burn starts, once */
    private fun qfCommit(id: Int, now: Long, s: QuestFull.Screen? = qfScreen()) {
        val sc = s ?: return
        val k = sc.rows.indexOfFirst { it.id == id }
        if (k < 0) return
        if (qfEnd.start(id.toString(), now)) {
            qfEndRows[id] = k to sc.rows[k]
            qfFireAt = now
            postInvalidateOnAnimation()
        }
    }

    /** a burn (or its close) is still on screen at [now]; a row coming back is not one */
    private fun qfEndPlaying(now: Long): Boolean {
        qfEnd.prune(now, QF_END_KEEP_MS)
        return qfEnd.keys().any { qfEnd.state(it, now)?.let { st -> st.phase != HoldEnd.Phase.BACK } == true }
    }
    private val QF_END_KEEP_MS = 2_000L

    /**
     * The live screen [s] (its own count [sess]) at [now], for the burns: a new screen forgets the last one's; the add-on's wait names the
     * quest whose abandon went out (the controller's release ran it: its burn starts if ours did not); the add-on's word, once per change
     * ("still" = the game kept it: back; "gone" / "done" = gone); a burning quest the list no longer names = the game took it.
     */
    private fun qfEndsOnScreen(s: QuestFull.Screen, sess: Int, now: Long) {
        if (sess != qfSess) { qfSess = sess; qfEnd.clear(); qfEndRows.clear(); qfSaidSeen = null; qfOut = null }
        s.waitId?.let { qfCommit(it, now, s) }
        val said = s.said?.let { "$it|${s.saidTitle}" }
        if (said != qfSaidSeen) {
            qfSaidSeen = said
            when (s.said) {
                QuestFull.Said.STILL -> qfEnd.refuseAll(now)
                QuestFull.Said.GONE, QuestFull.Said.DONE -> qfEnd.confirmAll(now)
                null -> {}
            }
        }
        for (k in qfEnd.keys()) { val id = k.toInt(); if (s.rows.none { it.id == id }) qfEnd.confirm(k, now) }
        for ((i, row) in s.rows.withIndex()) if (qfEndRows.containsKey(row.id)) qfEndRows[row.id] = i to row
        qfEnd.prune(now, QF_END_KEEP_MS)
        qfEndRows.keys.retainAll(qfEnd.keys().map { it.toInt() }.toSet())
    }

    /**
     * fix/hold-delete-anim, at each document ([prevQf] = the Quest log full screen's part of the last one, [k] = what shows now): the
     * screen closing while a burn is under way = the game took the quest (the add-on closes it then and takes the offer again), so that
     * burn plays to its end over the screen as it last stood ([qfOut]); a screen gone with nothing playing forgets its burns; Make Space
     * gone (no landing either) forgets its breaks.
     */
    private fun holdEndsOnDoc(prevQf: JSONObject?, msg: JSONObject, k: Kind) {
        val now = fxClock()
        val qf = msg.optJSONObject("qfull")
        if (qf != null && prevQf != null && qf.optInt("k") != prevQf.optInt("k")) qfOut = null          // a new screen wins
        if (prevQf != null && qf == null) {
            qfEnd.confirmAll(now)
            if (qfEndPlaying(now)) qfOut = prevQf else { qfEnd.clear(); qfEndRows.clear() }
        }
        if (k != Kind.QFULL && qfOut == null) { qfEnd.clear(); qfEndRows.clear(); qfSess = Int.MIN_VALUE }
        val sp = msg.optJSONObject("loot")?.optJSONObject("space") ?: msg.optJSONObject("quest")?.optJSONObject("space")
            ?: msg.optJSONObject("craft")?.optJSONObject("space")
        if (sp == null && landing == null) { ltEnd.clear(); ltEndItems.clear() }
    }

    /** fix/hold-delete-anim Interact i189: a TEST build turns on Make Space's fire-at-fill (MakeSpaceFill; a release never taps it) */
    private var fillSentAt = 0L
    private fun fillSwitch(msg: JSONObject) {
        if (dryRun) return
        val sp = msg.optJSONObject("loot")?.optJSONObject("space") ?: msg.optJSONObject("quest")?.optJSONObject("space")
            ?: msg.optJSONObject("craft")?.optJSONObject("space") ?: return
        val cell = sp.optInt("fillCell", -1)
        val now = System.currentTimeMillis()
        if (!MakeSpaceFill.dueHere(sp.optBoolean("fill"), cell, now, fillSentAt)) return
        fillSentAt = now
        val ok = TapBridge.tap(context, msg.optJSONObject("pad") ?: padSource(), InteractRows.of(MakeSpaceFill.CMD), cell) { }
        runCatching { android.util.Log.i("WCPROBE", "app sent FILL on (Make Space cell $cell, tap ${if (ok) "out" else "NOT sent"})") }
    }

    /** the add-on's answer to [cmd] (fresh): an abandon / delete it ran from the controller starts its end; a refusal brings it back */
    private fun holdAck(cmd: String, ok: Boolean) {
        val now = fxClock()
        Regex("""^qfdel (\d+)$""").find(cmd)?.let { m ->
            val id = m.groupValues[1].toInt()
            if (ok) qfCommit(id, now) else qfEnd.refuse(id.toString(), now)
            invalidate()
            return
        }
        Regex("""^lootdel (\d+) (\d+) (\d+)$""").find(cmd)?.let { m ->
            val key = "bag ${m.groupValues[1]} ${m.groupValues[2]} ${m.groupValues[3]}"
            if (ok) ltCommit(key, now) else ltEnd.refuse(key, now)
            invalidate()
            return
        }
        // a finger's delete (the slot went as the count): refused = every break waiting in that bag comes back
        Regex("""^lootdelc (\d+)$""").find(cmd)?.let { m -> if (!ok) { ltRefuseBag(m.groupValues[1].toInt(), now); invalidate() } }
    }

    /** our tap for [cmd] never reached the game: its end comes back */
    private fun holdTapFailed(cmd: String) {
        val now = fxClock()
        Regex("""^qfdel (\d+)$""").find(cmd)?.let { qfEnd.refuse(it.groupValues[1], now) }
        Regex("""^lootdelc (\d+)$""").find(cmd)?.let { ltRefuseBag(it.groupValues[1].toInt(), now) }
        invalidate()
    }

    /** one Quest log full row's words in [box]: the level, the name, the zone and the hint, greying with the hold [rowHeld] */
    private fun qfRow(c: Canvas, row: QuestFull.Row, box: RectF, rowHeld: Float) {
        val col = qfColour(row.tier)
        val fade = (255 * (1f - 0.5f * rowHeld)).toInt()
        // the level in its colour, then the name in its colour (the game's quest line)
        val lvP = UiKit.bodyPaint(30f, col).apply { textAlign = Paint.Align.CENTER; alpha = fade }
        c.drawText(row.level?.toString() ?: "?", box.left + 42f, box.top + 54f, lvP)
        val tx = box.left + 88f
        val tw = box.right - 14f - tx
        val nameP = UiKit.bodyPaint(26f, col).apply { alpha = fade }
        c.drawText(fit(nameP, TipStack.strip(row.title), tw), tx, box.top + 36f, nameP)
        // the zone, then the hint (green when it is ready to turn in, red when failed)
        val zP = UiKit.bodyPaint(20f, Theme.textDim).apply { alpha = fade }
        val zone = if (row.zone.isNotEmpty()) Tr.t(row.zone) else ""
        var hx = tx
        if (zone.isNotEmpty()) {
            val zs = fit(zP, zone, tw * 0.45f)
            c.drawText(zs, tx, box.top + 70f, zP)
            hx = tx + zP.measureText(zs) + 14f
        }
        if (row.hint.isNotEmpty()) {
            val hP = UiKit.bodyPaint(20f, when { row.ready -> Color.rgb(30, 255, 0); row.failed -> Theme.unusable; else -> Theme.text }).apply { alpha = fade }
            c.drawText(fit(hP, (if (zone.isNotEmpty()) "- " else "") + Tr.t(row.hint), box.right - 14f - hx), hx, box.top + 70f, hP)
        }
    }

    /** [frozen]: the screen as it closed, drawn while its burn ends ([qfOut]): nothing of it is read as news */
    private fun questFull(c: Canvas, r: RectF, o: JSONObject, now: Long, frozen: Boolean = false) {
        val s = QuestFull.parse(o)
        val inner = UiKit.windowGround(c, r, marble = true)
        val top = r.top + 156f
        val waiting = QuestFull.waiting(s)
        val done = QuestFull.done(s)
        if (!frozen) {
            qfEndsOnScreen(s, o.optInt("k"), now)
            // the add-on's hold and its short presses, as they arrive
            if (s.holdId != qfHoldSeen) { qfHoldSeen = s.holdId; qfHoldSeenAt = now }
            if (s.hint != qfHintSeen) { if (qfHintSeen >= 0 && s.hint > qfHintSeen) qfHintAt = now; qfHintSeen = s.hint }
        }
        if (qfEndPlaying(now) || qfEnd.keys().any { qfEnd.state(it, now) != null }) postInvalidateOnAnimation()
        // LEFT: the quest to accept (Make Space's "For the quest"), the giver, the count in the game's red, the order
        val lw = 380f
        c.drawText(Tr.t("To accept"), inner.left + 144f, top - 44f, UiKit.bodyPaint(22f, Theme.textDim))
        val gold = UiKit.bodyPaint(26f, Theme.gold)
        c.drawText(fit(gold, TipStack.strip(s.questTitle ?: "A new quest"), lw - 130f), inner.left + 144f, top - 12f, gold)
        val x0 = inner.left + 20f
        var ly = top + 40f
        s.npc?.let { n -> val p = UiKit.bodyPaint(22f, Theme.textDim); c.drawText(fit(p, n, lw - 20f), x0, ly, p); ly += 50f }
        val full = QuestFull.full(s)
        c.drawText(Tr.t(QuestFull.countLine(s)), x0, ly, UiKit.bodyPaint(32f, if (full) Color.rgb(255, 32, 32) else Theme.gold))
        ly += 40f
        c.drawText(Tr.t(if (full) "Your quest log is full" else "There is room now"), x0, ly, UiKit.bodyPaint(22f, Theme.textDim))
        ly += 56f
        c.drawText(Tr.t("Lowest level first"), x0, ly, UiKit.bodyPaint(22f, Theme.textDim))
        ly += 34f
        c.drawText(fit(UiKit.bodyPaint(20f, Theme.dim), "Its progress will be lost.", lw - 20f), x0, ly, UiKit.bodyPaint(20f, Theme.dim))
        if (s.kept > 0) { ly += 34f; c.drawText(Tr.t("${s.kept} can't be abandoned"), x0, ly, UiKit.bodyPaint(20f, Theme.dim)) }
        if (!s.windowOpen && s.questTitle != null) {
            ly += 34f
            c.drawText(fit(UiKit.bodyPaint(20f, Theme.dim), "The quest giver's window has closed", lw - 20f), x0, ly, UiKit.bodyPaint(20f, Theme.dim))
        }
        // THE HOLD (Make Space's): the add-on's (A held, from when the app saw it), Home's reader (A down on a row), a finger's
        val chosenId = qfChosen(s)
        val ctlHeld = if (s.holdId != null) ((now - qfHoldSeenAt) / QuestFull.HOLD_MS.toFloat()).coerceIn(0f, 1f) else 0f
        val padHeld = if (qfPadHoldAt > 0L) ((now - qfPadHoldAt) / QuestFull.HOLD_MS.toFloat()).coerceIn(0f, 1f) else 0f
        val touchHeld = if (qfTouchHoldAt > 0L && (pressed.startsWith("qf:row ") || pressed == "qf:hold"))
            ((SystemClock.uptimeMillis() - qfTouchHoldAt) / QuestFull.HOLD_MS.toFloat()).coerceIn(0f, 1f) else 0f
        val heldId = when { touchHeld > 0f -> qfTouchId; s.holdId != null -> s.holdId; padHeld > 0f -> chosenId; else -> -1 }
        val held = if (waiting || done || s.combat) 0f else max(max(ctlHeld, padHeld), touchHeld)
        if (held in 0.001f..0.999f) postInvalidateOnAnimation()
        // RIGHT: the quests, one row each, the pane scrolling (Make Space's own scroll: the chosen row kept in view, a finger drags it)
        val gx = inner.left + lw + 24f
        val paneTop = top - 34f
        val paneBot = inner.bottom - UiKit.STRIP - 8f
        val paneH = paneBot - paneTop
        val curRow = s.rows.indexOfFirst { it.id == chosenId }
        val contentH = s.rows.size * (QF_ROW + QF_GAP) + 8f
        val maxScroll = max(0f, contentH - paneH)
        val chosen = if (curRow >= 0) "qf ${s.rows[curRow].id}" else null
        if (chosen != msFollowed && curRow >= 0) {
            msFollowed = chosen
            val c0 = curRow * (QF_ROW + QF_GAP) - MS_EDGE; val c1 = curRow * (QF_ROW + QF_GAP) + QF_ROW + MS_EDGE
            if (c0 < msScrollTo) msScrollTo = c0 else if (c1 > msScrollTo + paneH) msScrollTo = c1 - paneH
        }
        msScrollTo = msScrollTo.coerceIn(0f, maxScroll)
        val dtS = if (msScrollAt > 0L) (now - msScrollAt).coerceIn(0L, 100L) else 0L
        msScrollAt = now
        msScroll = if (abs(msScrollTo - msScroll) < 3f) msScrollTo
            else msScroll + (msScrollTo - msScroll) * (1f - kotlin.math.exp(-dtS / MS_SCROLL_TAU_MS)).toFloat()
        msScroll = msScroll.coerceIn(0f, maxScroll)
        if (msScroll != msScrollTo) postInvalidateOnAnimation()
        msPane = RectF(gx - 6f, paneTop, inner.right, paneBot); msPaneAt = System.currentTimeMillis()
        val sc0 = c.save()
        c.clipRect(msPane)
        val ground = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(120, 0, 0, 0) }
        var focusBox: RectF? = null
        // fix/hold-delete-anim: the rows whose abandon went out, by quest id ([qfEnd]): burning (from the hold's end), burnt away and
        // waiting on the game (the gap kept), closing (the rows under it slide up), or coming back (refused: it fades in again)
        val ends = HashMap<Int, HoldEnd.State>()
        for (k in qfEnd.keys()) qfEnd.state(k, now)?.let { ends[k.toInt()] = it }
        val listed = s.rows.mapTo(HashSet()) { it.id }
        if (s.rows.isEmpty() && ends.isEmpty()) c.drawText(Tr.t("No quest here can be abandoned"), gx + 10f, paneTop + 50f, UiKit.bodyPaint(24f, Theme.textDim))
        var yAt = paneTop - msScroll
        /** one row whose abandon went out, at [yAt]: its burn ([QuestBurn], [st].t since the hold's end), its height closing after */
        fun burnRow(id: Int, row: QuestFull.Row, st: HoldEnd.State) {
            val box = RectF(gx, yAt, inner.right - 8f, yAt + QF_ROW)
            if (box.top <= paneBot && box.bottom >= paneTop)
                QuestBurn.paint(c, box, st.t, id) { cc -> cc.drawRoundRect(box, 8f, 8f, ground); qfRow(cc, row, box, 0f) }
            yAt += (QF_ROW + QF_GAP) * (if (st.phase == HoldEnd.Phase.CLOSE) 1f - QuestBurn.ease(st.f) else 1f)
        }
        // a burning quest the list no longer names stands in its old place
        val ghostsByPlace = qfEndRows.entries.filter { it.key !in listed }.sortedBy { it.value.first }
        fun ghosts(at: Int, last: Boolean) {
            for (g in ghostsByPlace) {
                val place = g.value.first
                if (place != at && !(last && place > at)) continue
                val st = ends[g.key] ?: continue
                if (st.phase == HoldEnd.Phase.BACK) continue               // refused, yet no longer listed: nothing to bring back
                burnRow(g.key, g.value.second, st)
            }
        }
        for ((k, row) in s.rows.withIndex()) {
            ghosts(k, false)
            val st = ends[row.id]
            if (st != null && st.phase != HoldEnd.Phase.BACK) { burnRow(row.id, qfEndRows[row.id]?.second ?: row, st); continue }
            if (st == null && qfEnd.confirmed(row.id.toString())) continue   // gone for good: a late list that still names it draws nothing
            val y = yAt
            yAt += QF_ROW + QF_GAP
            if (y > paneBot || y + QF_ROW < paneTop) continue
            val box = RectF(gx, y, inner.right - 8f, y + QF_ROW)
            val backLayer = if (st != null) c.saveLayerAlpha(RectF(box).apply { inset(-2f, -2f) }, (255 * st.f).toInt().coerceIn(0, 255)) else -1
            c.drawRoundRect(box, 8f, 8f, ground)
            // the hold fills the row left to right in the cast bar's gold, the row's words greying with it (Make Space's tile sinks)
            val rowHeld = if (row.id == heldId) held else 0f
            if (rowHeld > 0f) {
                val fp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(box.left, 0f, box.right, 0f, Color.argb(150, 255, 190, 40), Color.argb(90, 255, 120, 0), Shader.TileMode.CLAMP) }
                c.drawRoundRect(RectF(box.left, box.top, box.left + box.width() * rowHeld, box.bottom), 8f, 8f, fp)
            }
            qfRow(c, row, box, rowHeld)
            if (backLayer >= 0) c.restoreToCount(backLayer)
            if (!waiting && !done && !frozen) {
                hits.add(RectF(box.left, max(box.top, msPane.top), box.right, min(box.bottom, msPane.bottom)) to "qf:row ${row.id}|${row.slot}")
                ownPrefix.add("qf:row ")
            }
            if (k == curRow) focusBox = box
        }
        ghosts(s.rows.size, true)
        focusBox?.let { if (!done) UiKit.focus(c, it) }
        c.restoreToCount(sc0)
        if (maxScroll > 1f) {
            val sh = Paint()
            if (msScroll > 1f) {
                sh.shader = LinearGradient(0f, msPane.top, 0f, msPane.top + MS_EDGE - 4f, Color.argb(150, 0, 0, 0), Color.TRANSPARENT, Shader.TileMode.CLAMP)
                c.drawRect(msPane.left, msPane.top, msPane.right, msPane.top + MS_EDGE - 4f, sh)
                UiKit.moveArrowsUpDown(c, RectF(msPane.left, msPane.top + 4f, msPane.right, msPane.top + 30f), up = true, down = false,
                    size = 18f, width = 26f, around = true)
            }
            if (msScroll < maxScroll - 1f) {
                sh.shader = LinearGradient(0f, msPane.bottom - MS_EDGE + 4f, 0f, msPane.bottom, Color.TRANSPARENT, Color.argb(150, 0, 0, 0), Shader.TileMode.CLAMP)
                c.drawRect(msPane.left, msPane.bottom - MS_EDGE + 4f, msPane.right, msPane.bottom, sh)
                UiKit.moveArrowsUpDown(c, RectF(msPane.left, msPane.bottom - 30f, msPane.right, msPane.bottom - 4f), up = false, down = true,
                    size = 18f, width = 26f, around = true)
            }
        }
        // THE STRIP: the words; Hold to abandon (A held: Make Space's cast-bar fill and its completion glow) and Back (B); after an
        // abandon that closed: Okay
        val strip = UiKit.strip(c, inner)
        val bw = 300f; val bh = strip.height() - 30f
        val back = RectF(strip.right - 8f - bw, strip.centerY() - bh / 2f + 2f, strip.right - 8f, strip.centerY() + bh / 2f + 2f)
        val ab = RectF(back.left - 16f - 340f, back.top, back.left - 16f, back.bottom)
        val backHit = if (s.back >= 0) "act:qfback|${s.back}" else "why:The game gave this no tap cell"
        var wordsRight = ab.left - 20f
        if (done) {
            UiKit.button(c, back, "Okay", UiKit.okGlyph(), kitState("act:qfback"))
            hits.add(back to backHit)
            wordsRight = back.left - 20f
        } else {
            val canHold = curRow >= 0 && !waiting && !s.combat
            val finishT = if (qfFireAt > 0L) now - qfFireAt else -1L
            val finish = if (finishT in 0 until CAST_FINISH_MS) finishT.toFloat() / CAST_FINISH_MS else -1f
            if (finish >= 0f) postInvalidateOnAnimation()
            UiKit.buttonCastFill(c, ab, QuestFull.HOLD, UiKit.okGlyph(),
                if (!canHold) UiKit.Button.DISABLED else if (held > 0f) UiKit.Button.DOWN else UiKit.Button.UP,
                if (finish >= 0f) 1f else held, finish)
            if (canHold) { hits.add(ab to "qf:hold"); ownPress.add("qf:hold") }
            if (waiting) UiKit.waitOverlay(c, ab)
            UiKit.button(c, back, "Back", UiKit.backGlyph(), kitState("act:qfback"))
            hits.add(back to backHit)
        }
        val hinting = !done && !waiting && qfHintAt > 0L && now - qfHintAt < QuestFull.HINT_MS
        if (hinting) redrawIn(250)
        val words = when {
            s.combat && !done -> "Not in a fight: abandon it after the fight"
            hinting -> QuestFull.HINT
            else -> QuestFull.stripLine(s)
        }
        if (hinting || !resultLine(c, strip.left + 20f, wordsRight, strip.centerY() + 2f, now)) {
            val wp = UiKit.bodyPaint(if (hinting) 28f else 24f, when {
                hinting -> Theme.gold
                s.said == QuestFull.Said.STILL || s.combat -> Theme.unusable
                done -> Theme.gold
                else -> Theme.textDim })
            val l = layout(Tr.t(words), wp, (wordsRight - strip.left - 20f).toInt().coerceAtLeast(60), 2f)
            if (l.lineCount <= 2) drawLayout(c, l, strip.left + 20f, strip.centerY() + 2f - l.height / 2f)
            else c.drawText(fit(wp, words, wordsRight - strip.left - 20f), strip.left + 20f, strip.centerY() + 10f, wp)
        }
        UiKit.windowFrame(c, r, QuestFull.TITLE, UiKit.tex("portrait_quest"), Color.rgb(255, 32, 32), close = false)
    }

    // ---- the BANK (UI Art's BANK_SPEC, art-kit d920870c; user, 2026-09-30: "Yes, build it"): the bank on the left (a page per
    // bought tab, its page tabs when there are more), your bags on the right in the Bags room's own tiles; the gold box walks
    // both; the strip's one action is Deposit or Withdraw by the side the cursor is on; Y Move; X Purchase. Every move is
    // Bags' own in the game (the addon calls WC.bagsMove); a finger's slot travels as the count cell before one cell.

    private val bagPaints = BagsView.Paints()
    private val bankGaps = UiKit.TabGaps(vertical = false)       // the bank's Bank / Account Bank row
    private var bkScroll = 0f
    private var bkGridScroll = 0f
    private var bkGridShown: String? = null
    private var bkGridBag = -99
    private var bkShownCur: String? = null

    /** "bkslot <bag> <slot>" -> (bag, slot) */
    private fun bkSlotOf(id: String?): Pair<Int, Int>? {
        val m = Regex("""^bkslot (-?\d+) (\d+)$""").find(id ?: return null) ?: return null
        return m.groupValues[1].toInt() to m.groupValues[2].toInt()
    }

    private fun bankTap(what: String) {
        val bk = doc?.optJSONObject("bank") ?: return
        val cells = bk.optJSONObject("cells")
        fun cell(bag: Int, k: String) = cells?.optJSONObject(bag.toString())?.optInt(k, -1) ?: -1
        when {
            what.startsWith("slot ") -> {
                val id = "bkslot " + what.substring(5)
                val hand = bk.optJSONObject("hand")
                if (hand != null) {
                    val (bag, sl) = bkSlotOf(id) ?: return
                    send("bkput $bag", cell(bag, "put"), sl)
                } else {
                    // issue 781: the slot's description; the same slot again puts it away (it lies over the other side)
                    selected = if (selected == id && cur == null) null else id
                    val (bag, sl) = bkSlotOf(id) ?: return
                    val look = cell(bag, "look")
                    if (selected != null && look >= 0 && sl in 1..40 && !dryRun)
                        TapBridge.taps(context, doc?.optJSONObject("pad"), listOf("iqty" to sl - 1, InteractRows.of("bklook") to look)) { }
                }
            }
            what == "go" -> {
                val (bag, sl) = bkSlotOf(cur ?: selected) ?: run { note("Choose a slot first", false); return }
                send("bkdo $bag", cell(bag, "go"), sl)
            }
            what == "move" -> {
                val (bag, sl) = bkSlotOf(cur ?: selected) ?: run { note("Choose a slot first", false); return }
                send("bkpick $bag", cell(bag, "pick"), sl)
            }
        }
    }

    private fun bankWindow(c: Canvas, r: RectF, bk: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val act = bk.optJSONObject("act")
        val purse = bk.optLong("money", 0)
        val acct = bk.optBoolean("acct")
        // ---- the top tabs: Bank, and the account bank while the game allows it
        val ty = r.top + 94f; val th = 108f
        // LB / RB switch these two (the add-on, only with an account bank): the kit's gap only beside the CHOSEN tab, animated when
        // it changes (the user after b118: "the spacing should only be between the currently selected tab. swaping between tabs
        // should animate this spacing"), the shoulder glyph in it (art-kit 494b1830)
        val hasAcct = bk.optBoolean("account")
        val row = bankGaps.row(if (hasAcct) 2 else 1, 176f, inner.right - 20f, ty + 4f, th - 4f, 290f, if (acct) 1 else 0, this)
        val tb = RectF(row[0]).apply { if (acct) top = ty + 12f }
        UiKit.tab(c, tb, "Bank", !acct)
        act?.let { slotOf(it, "char") }?.let { if (it >= 0) hits.add(tb to "act:bktab char|$it") }
        if (hasAcct) {
            val ta = RectF(row[1]).apply { if (!acct) top = ty + 12f }
            UiKit.tab(c, ta, "Account Bank", acct)
            act?.let { slotOf(it, "acct") }?.let { if (it >= 0) hits.add(ta to "act:bktab acct|$it") }
            bankGaps.badges(c)          // L and R on the row's outsides, always (the user, 15 Oct)
        }
        pFill.color = Color.rgb(96, 80, 50)
        c.drawRect(inner.left - 6f, ty + th, inner.right + 6f, ty + th + 2f, pFill)
        val top = ty + th + 10f
        val strip = UiKit.strip(c, inner)
        val bot = strip.top - 10f
        val half = (inner.left + inner.right) / 2f
        val hand = bk.optJSONObject("hand")
        val handId = hand?.let { "bkslot ${it.optInt("bag")} ${it.optInt("slot")}" }
        val pointed = cur ?: selected
        var pointedBox: RectF? = null
        var pointedItem: JSONObject? = null

        // ---- left: the bank
        val bkr = RectF(inner.left + 4f, top, half - 8f, bot)
        UiKit.bankGround(c, bkr)
        val pages = bk.optInt("pages", 1); val page = bk.optInt("page", 1)
        val tabW = if (pages > 1) 70f else 0f
        if (pages > 1) {
            val tabs = arr(bk, "tabs")
            val pc = bk.optJSONArray("pageCells")
            for (p in 0 until pages) {
                val rr = RectF(bkr.right - 72f, bkr.top + 10f + p * 80f, bkr.right - 2f, bkr.top + 86f + p * 80f)
                UiKit.sideTab(c, rr, Icons.get(tabs.getOrNull(p)?.optInt("icon", 0)?.takeIf { it > 0 }), p + 1 == page,
                    cursor = cur == "bkpage ${p + 1}")
                val col = pc?.optInt(p, -1) ?: -1
                if (col >= 0) hits.add(rr to "act:bkpage ${p + 1}|$col")
            }
        }
        val head = if (acct) "Account Bank" else "Bank"
        c.drawText(Tr.t(if (pages > 1) "$head: page $page" else head), bkr.left + 22f, bkr.top + 38f, UiKit.bodyPaint(28f, Theme.gold))
        val sz = if (pages > 1) 68f else 72f
        val gx0 = bkr.left + 16f; val gw = bkr.right - 16f - tabW - gx0
        val cellW = gw / 7f
        val bag = bk.optInt("bag", -99)
        val n = bk.optInt("n", 0)
        val items = HashMap<Int, JSONObject>()
        for (it in arr(bk, "slots")) items[it.optInt("slot")] = it
        // the grid scrolls with the cursor when a tab has more slots than fit (UI Art: the 98-slot account tab), clipped
        // above the divider; the page tabs stay the way between pages
        val gTop = bkr.top + 58f
        val gMax = bkr.bottom - 210f                    // room kept for the divider, the bag slots and the cost
        val gRows = (n + 6) / 7
        val gContent = gRows * 80f
        val gView = min(gContent, max(80f, gMax - gTop))
        val pk = bkSlotOf(pointed)?.takeIf { it.first == bag }?.second
        if (pk != null && pointed != bkGridShown) {
            bkGridShown = pointed
            val rt = ((pk - 1) / 7) * 80f
            if (rt < bkGridScroll) bkGridScroll = rt else if (rt + 80f > bkGridScroll + gView) bkGridScroll = rt + 80f - gView
        }
        if (bag != bkGridBag) { bkGridBag = bag; bkGridScroll = 0f }
        bkGridScroll = bkGridScroll.coerceIn(0f, max(0f, gContent - gView))
        val gClip = RectF(bkr.left, gTop - 6f, bkr.right - tabW, gTop + gView)
        var rowsBottom = gTop + gView - 8f
        c.save(); c.clipRect(gClip)
        for (sl in 1..n) {
            val k = sl - 1
            val x = gx0 + (k % 7) * cellW + (cellW - sz) / 2f
            val y = gTop + (k / 7) * 80f - bkGridScroll
            if (y + sz < gClip.top || y > gClip.bottom) continue
            val box = RectF(x, y, x + sz, y + sz)
            val it = items[sl]
            val id = "bkslot $bag $sl"
            UiKit.bankSlot(c, box, if (id == handId) null else it?.let { o -> Icons.get(o.optInt("icon", 0).takeIf { v -> v > 0 }) },
                it?.optInt("quality", -1) ?: -1, it?.optInt("count", 0) ?: 0)
            hits.add(RectF(box.left, max(box.top, gClip.top), box.right, min(box.bottom, gClip.bottom)) to "bk:slot $bag $sl")
            if (pointed == id) { pointedBox = box; pointedItem = it }
        }
        c.restore()
        UiKit.bankDivider(c, bkr.left + 14f, bkr.right - 14f - tabW, rowsBottom + 14f)
        val gold24 = UiKit.bodyPaint(24f, Theme.gold)
        c.drawText(Tr.t("Bag Slots:"), bkr.left + 22f, rowsBottom + 14f + 42f, gold24)
        val tabs = arr(bk, "tabs")
        val maxTabs = bk.optInt("maxTabs", tabs.size)
        val bagRowY = rowsBottom + 14f + 58f
        val bw = (bkr.right - 16f - tabW - (bkr.left + 16f)) / 6f
        for (k in 1 until min(maxTabs, 7)) {
            val x = bkr.left + 16f + (k - 1) * bw + (bw - 64f) / 2f
            val box = RectF(x, bagRowY, x + 64f, bagRowY + 64f)
            val t = tabs.getOrNull(k)
            UiKit.bankSlot(c, box, t?.let { Icons.get(it.optInt("icon", 0).takeIf { v -> v > 0 }) }, bag = true, locked = t == null)
        }
        val cost = bk.optLong("cost", -1)
        if (cost >= 0 && tabs.size < maxTabs) {
            val cy0 = bagRowY + 64f + 34f
            c.drawText(Tr.t("Cost:"), bkr.left + 22f, cy0 + 8f, gold24)
            UiKit.money(c, cost, bkr.left + 100f, cy0, 26f, if (cost <= purse) Theme.text else Theme.unusable)
            val pb = RectF(bkr.right - tabW - 250f, cy0 - 40f, bkr.right - tabW - 16f, cy0 + 40f)
            // issue 667 (Interact i192): Purchase is ONE secure click of the game's own Purchase button (the add-on's itrain cell 2, armed
            // only while it would buy this tab: bank.buy); the game asks its own "purchase a Bank tab" and the player's Yes there buys
            val canBuy = bk.optBoolean("buy") && cost <= purse
            UiKit.button(c, pb, "Purchase", "rev_x", kitState("sec:itrain|2", if (canBuy) UiKit.Button.UP else UiKit.Button.DISABLED))
            if (canBuy) hits.add(pb to "sec:itrain|$BANK_BUY_COL")
        }

        // ---- right: your bags, in the Bags room's own tiles (BagsView.drawSlot), 7 to a row; they scroll with the cursor
        val br = RectF(half + 8f, top, inner.right - 4f, bot)
        c.drawText(Tr.t("Your Bags"), br.left + 22f, br.top + 38f, UiKit.bodyPaint(28f, Theme.gold))
        val view = RectF(br.left, br.top + 52f, br.right, br.bottom)
        val bcw = (br.width() - 32f) / 7f
        val list = ArrayList<Pair<String, JSONObject?>>()
        for (e in arr(bk, "bags")) {
            val b = e.optInt("bag"); val its = HashMap<Int, JSONObject>()
            for (it in arr(e, "items")) its[it.optInt("slot")] = it
            for (sl in 1..e.optInt("slots", 0)) list.add("bkslot $b $sl" to its[sl])
        }
        val rows = (list.size + 6) / 7
        val content = rows * 80f + 6f
        val pIdx = list.indexOfFirst { it.first == pointed }
        if (pIdx >= 0 && pointed != bkShownCur) {
            bkShownCur = pointed
            val rt = (pIdx / 7) * 80f
            if (rt < bkScroll) bkScroll = rt else if (rt + 80f > bkScroll + view.height()) bkScroll = rt + 80f - view.height()
        }
        bkScroll = bkScroll.coerceIn(0f, max(0f, content - view.height()))
        UiKit.asNumber(bagPaints.count, shadow = false)
        c.save(); c.clipRect(view)
        for ((k, pr) in list.withIndex()) {
            val x = br.left + 16f + (k % 7) * bcw + (bcw - 72f) / 2f
            val y = view.top + 6f + (k / 7) * 80f - bkScroll
            if (y + 72f < view.top || y > view.bottom) continue
            val box = RectF(x, y, x + 72f, y + 72f)
            BagsView.drawSlot(c, box, if (pr.first == handId) null else pr.second, bagPaints, dimmed = pr.second?.optBoolean("locked") == true)
            hits.add(RectF(box.left, max(box.top, view.top), box.right, min(box.bottom, view.bottom)) to "bk:slot ${pr.first.removePrefix("bkslot ")}")
            if (pointed == pr.first) { pointedBox = box; pointedItem = pr.second }
        }
        c.restore()

        // ---- the cursor (the gold box) and the item in the hand riding its corner
        pointedBox?.let { b ->
            UiKit.focus(c, b)
            if (hand != null) {
                val hb = hand.optInt("bag"); val hs = hand.optInt("slot")
                val hit = if (hb == bag) items[hs] else arr(bk, "bags").firstOrNull { it.optInt("bag") == hb }?.let { e -> arr(e, "items").firstOrNull { it.optInt("slot") == hs } }
                UiKit.slot(c, hit?.let { Icons.get(it.optInt("icon", 0).takeIf { v -> v > 0 }) }, b.left - 22f, b.top - 22f, 52f)
            }
        }

        // ---- issue 781: the description of the item the cursor (or a finger) is on, over the other side; none while one is in the hand
        if (hand == null && !bk.optBoolean("box") && pointedItem != null) tipFor(pointed)?.let { t ->
            val onBank = bkSlotOf(pointed)?.first == bag
            val tw = 540f
            drawTip(c, if (onBank) half + 12f else bkr.left + 8f, pointedBox?.top ?: top, tw, arr(t, "lines").firstOrNull()?.optString("t") ?: "Item", pointedItem?.optInt("quality", 1) ?: 1, t,
                top, bot, inner.right)
        }

        // ---- the strip: your money; Deposit / Withdraw by the side the cursor is on; Y Move (the hand: A Put here, B Cancel)
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        c.drawText(Tr.t("Your money"), inner.left + 24f, cy - 14f, UiKit.bodyPaint(22f, Theme.dim))
        UiKit.money(c, purse, inner.left + 24f, cy + 20f, 30f)
        if (hand != null) {
            val hx = UiKit.hints(c, bx - 16f, cy, "rev_a" to "Put here", UiKit.backGlyph() to "Cancel")
            act?.let { slotOf(it, "cancel") }?.let { if (it >= 0) hits.add(RectF(hx, cy - 44f, bx, cy + 44f) to "act:bkcancel|$it") }
        } else {
            val onBank = bkSlotOf(pointed)?.first == bag
            val label = if (onBank) "Withdraw" else "Deposit"
            val ok = pointedItem != null
            val gb = RectF(bx - 280f, cy - 55f, bx, cy + 56f)
            val gst = kitState("bk:go", if (ok && pendingCmd == null) UiKit.Button.UP else UiKit.Button.DISABLED)
            if (cur != null) UiKit.button(c, gb, label, "rev_a", gst) else UiKit.button(c, gb, label, gst)
            if (ok) { hits.add(gb to "bk:go"); glyphHits["rev_a"] = "bk:go" }
            val mx = UiKit.hints(c, bx - 300f, cy, "rev_y" to "Move")
            if (ok) { hits.add(RectF(mx, cy - 44f, bx - 290f, cy + 44f) to "bk:move"); glyphHits["rev_y"] = "bk:move" }
        }
        resultLine(c, inner.left + 260f, bx - 480f, cy, now)

        // ---- the purchase box (the next bank tab), its Yes = the game's PurchaseBankTab
        if (bk.optBoolean("box")) {
            hits.clear()
            UiKit.cover(c, r)
            val box = RectF(r.centerX() - 520f, 215f, r.centerX() + 520f, 215f + 390f)
            val ib = UiKit.dialog(c, box)
            // the game's own words (CONFIRM_BUY_CHARACTER_BANK_TAB / CONFIRM_BUY_ACCOUNT_BANK_TAB), then the cost
            val words = if (acct) "Do you want to purchase an Account Bank tab for:" else "Do you want to purchase a Bank tab for:"
            val tp = TextPaint(UiKit.bodyPaint(30f, Color.WHITE))
            val lay = StaticLayout.Builder.obtain(Tr.span(words), 0, Tr.span(words).length, tp, (ib.width() - 80f).toInt()).setAlignment(Layout.Alignment.ALIGN_CENTER).build()
            c.save(); c.translate(ib.left + 40f, ib.top + 30f); lay.draw(c); c.restore()
            val mw = UiKit.moneyWidth(max(0L, cost), 34f)
            UiKit.money(c, max(0L, cost), ib.centerX() - mw / 2f, ib.top + 60f + lay.height + 20f, 34f, Color.WHITE)
            val yb = ib.bottom - 111f - 24f
            val yes = RectF(ib.centerX() - 400f, yb, ib.centerX() - 20f, yb + 111f)
            val no = RectF(ib.centerX() + 20f, yb, ib.centerX() + 400f, yb + 111f)
            UiKit.button(c, yes, "Yes", "rev_a", kitState("act:bkbuy", if (cost in 0..purse) UiKit.Button.UP else UiKit.Button.DISABLED))
            UiKit.button(c, no, "No", UiKit.backGlyph(), kitState("act:bkcancel"))
            act?.let { slotOf(it, "buy") }?.let { if (it >= 0 && cost in 0..purse) hits.add(yes to "act:bkbuy|$it") }
            act?.let { slotOf(it, "cancel") }?.let { if (it >= 0) hits.add(no to "act:bkcancel|$it") }
        }
        val name = bk.optJSONObject("npc")?.optString("name", "")?.takeIf { it.isNotEmpty() } ?: "Bank"
        UiKit.windowFrame(c, r, name, UiKit.tex("mm_banker"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
    }

    // ---- the FLIGHT MASTER (UI Art's FLIGHT_SPEC 2; user 2026-09-30: "1, the game's view: the whole continent")
    // The continent's map (the Map session's assets/maps/<uiMap>.webp, 0..1 = the game's own node positions), the chosen
    // point's route under the points, the cursor's ring, the game's tooltip at the point's top right; Fly in the strip.

    private var taxiArtId = -1
    private var taxiArt: Bitmap? = null

    private fun taxiMap(id: Int): Bitmap? {
        if (id != taxiArtId) {
            taxiArtId = id
            // the continent's painted map from the art harvest (MapHarvestSteps.WORLD_MAP: worldmap/<uiMap>/base.webp, 0..1 = the
            // uiMap's own space, as the bundled assets/maps picture was; a continent's art is complete in its base layer). The APK
            // carries no game art since the harvest (the user 2026-10-09).
            taxiArt = try { ArtHarvest.file("worldmap/$id/base.webp").takeIf { it.isFile }?.let { BitmapFactory.decodeFile(it.path) } }
                catch (e: Exception) { null }
        }
        return taxiArt
    }

    private fun taxiWindow(c: Canvas, r: RectF, tx: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val purse = tx.optLong("money", 0)
        val nodes = arr(tx, "nodes")
        val top = r.top + 100f; val bot = inner.bottom - UiKit.STRIP - 6f
        val art = taxiMap(tx.optInt("map", 0))
        // the picture's OWN shape, fitted to the room there is (user, 2026-09-30: the map looked "Too flat": on the
        // Thor the game's flight map is uiMap 1463, a SQUARE picture, which was stretched to the continents' 1.5)
        val aspect = if (art != null && art.height > 0) art.width.toFloat() / art.height else 1002f / 668f
        var h = bot - top; var w = h * aspect
        val maxW = inner.width() - 8f
        if (w > maxW) { w = maxW; h = w / aspect }
        val dst = RectF(r.centerX() - w / 2f, top, r.centerX() + w / 2f, top + h)
        if (art != null) c.drawBitmap(art, null, dst, pArt) else UiKit.ahPanel(c, dst, "ah_bg_index")
        UiKit.flightEdge(c, dst)        // the game's own soft inner edge over the map (UI Art, art-kit 07e855c0)
        fun sx(x: Double) = dst.left + x.toFloat() * dst.width()
        fun sy(y: Double) = dst.top + y.toFloat() * dst.height()
        val byI = nodes.associateBy { it.optInt("i") }
        val here = byI[tx.optInt("cur", -1)]
        val pick = (cur?.takeIf { it.startsWith("taxi ") } ?: selected?.takeIf { it.startsWith("taxi ") } ?: here?.let { "taxi ${it.optInt("i")}" })
        val chosen = pick?.substringAfter("taxi ")?.toIntOrNull()?.let { byI[it] }
        val size = 40f
        // the chosen point's route, under the points: from where you are, through each stop
        if (chosen != null && here != null && chosen.optString("state") == "reachable") {
            val pts = ArrayList<android.graphics.PointF>()
            pts.add(android.graphics.PointF(sx(here.optDouble("x")), sy(here.optDouble("y"))))
            chosen.optJSONArray("hops")?.let { a -> for (k in 0 until a.length()) byI[a.optInt(k)]?.let { n -> pts.add(android.graphics.PointF(sx(n.optDouble("x")), sy(n.optDouble("y")))) } }
            if (pts.size == 1) pts.add(android.graphics.PointF(sx(chosen.optDouble("x")), sy(chosen.optDouble("y"))))
            UiKit.taxiRoute(c, pts, 22f)
        }
        for (n in nodes) {
            val st = when (n.optString("state")) { "current" -> UiKit.Taxi.HERE; "reachable" -> UiKit.Taxi.CAN; else -> UiKit.Taxi.CANNOT }
            val x = sx(n.optDouble("x")); val y = sy(n.optDouble("y"))
            UiKit.taxiNode(c, x, y, size, st)
            hits.add(RectF(x - 34f, y - 34f, x + 34f, y + 34f) to "sel:taxi ${n.optInt("i")}")
        }
        // the strip: your money; Fly
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        c.drawText(Tr.t("Your money"), inner.left + 24f, cy - 14f, UiKit.bodyPaint(22f, Theme.dim))
        UiKit.money(c, purse, inner.left + 24f, cy + 20f, 30f)
        val e = pick?.let { p -> entries().firstOrNull { it.cmd == p } }
        val cost = chosen?.optLong("cost", 0) ?: 0L
        val state = chosen?.optString("state")
        val ok = e != null && state == "reachable" && e.slot >= 0 && cost <= purse
        stripButton(c, RectF(bx - 250f, cy - 55f, bx, cy + 56f), "Fly", "go", ok, pendingCmd == e?.cmd, "rev_a")
        goCmd = e.takeIf { ok }
        if (!ok) goWhy = when (state) {
            "current" -> "You are here"
            "unreachable" -> "Not discovered"
            null -> "Choose a flight point"
            else -> if (cost > purse) "Not enough money" else "The game gave this no tap cell"
        }
        resultLine(c, inner.left + 260f, bx - 280f, cy, now)
        // the cursor's ring and the game's tooltip at the point's top right, over everything on the map
        if (chosen != null) {
            val x = sx(chosen.optDouble("x")); val y = sy(chosen.optDouble("y"))
            UiKit.focusRing(c, x, y, size * 0.52f)
            val lines = when (state) {
                "current" -> listOf(UiKit.TipLine("You are here"))
                "reachable" -> listOf(UiKit.TipLine("", money = cost))
                else -> listOf(UiKit.TipLine("Not Discovered", Color.rgb(255, 32, 32)))
            }
            val tw = 360f
            val name = chosen.optString("name", "")
            val probe = UiKit.tooltip(c, 0f, -9999f, tw, name, Theme.gold, lines, alpha = 0)
            val tx0 = min(x + size * 0.5f, inner.right - tw - 6f)
            val ty0 = max(top, y - size * 0.5f - probe.height())
            UiKit.tooltip(c, tx0, ty0, tw, name, Theme.gold, lines)
        }
        val title = tx.optJSONObject("npc")?.optString("name", "")?.takeIf { it.isNotEmpty() } ?: "Flight Master"
        UiKit.windowFrame(c, r, title, UiKit.tex("mm_flightmaster"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
    }

    /** the game's BuyDialog: the item and how many, the total, Buy Now (A, the purchase) / Cancel (B); greyed while it prices */
    private fun ahBox(c: Canvas, r: RectF, item: JSONObject, qty: Int, total: Long, waiting: Boolean, buyE: Entry?, act: JSONObject?) {
        hits.clear()                            // the box owns every touch while it is up (the frame's X is added after)
        UiKit.cover(c, r)
        val box = RectF(r.centerX() - 470f, 215f, r.centerX() + 470f, 215f + 390f)
        if (waiting) { UiKit.dialogWaiting(c, box, "Asking the auction house for the price"); return }
        val inn = UiKit.dialog(c, box)
        val np = UiKit.bodyPaint(32f, Color.WHITE)
        val words = item.optString("name", "") + if (qty > 1) " x$qty" else ""
        val ww = 64f + 18f + np.measureText(words)
        val x0 = inn.centerX() - ww / 2f
        UiKit.slot(c, itemIcon(item), x0, inn.top + 14f, 64f)
        c.drawText(Tr.t(words), x0 + 82f, inn.top + 46f - (np.ascent() + np.descent()) / 2f, np)
        val mw = UiKit.moneyWidth(total, 36f)
        UiKit.money(c, total, inn.centerX() - mw / 2f, inn.top + 130f, 36f)
        val by = box.bottom - 70f - 111f
        val yes = RectF(box.centerX() - 400f, by, box.centerX() - 20f, by + 111f)
        val no = RectF(box.centerX() + 20f, by, box.centerX() + 400f, by + 111f)
        val ok = buyE != null && buyE.slot >= 0
        stripButton(c, yes, "Buy Now", if (ok) "do:${buyE!!.cmd}" else "why:The game gave this no tap cell", ok, AhList.waiting(pendingCmd, buyE?.cmd), "rev_a", always = true)
        val back = act?.let { slotOf(it, "back") } ?: -1
        stripButton(c, no, "Cancel", if (back >= 0) "act:ahback|$back" else "why:Press ${Glyphs.name("b")}", true, false, UiKit.backGlyph(), always = true)
    }

    // ---- a vendor: the game's frame round a scrolling list, tabs on top, rows like the game's

    /**
     * HOW MANY of a vendor item one purchase may be repeated: steps of the vendor's stack, up to its
     * purchase limit, what the purse covers and what the vendor has left (the limits of the game's own
     * split-stack box), and the touch cells. 1 = no quantity (arrows and shot: one stack of 200 per
     * purchase, and one press is one game action).
     */
    private fun mostOf(m: JSONObject, e: Entry, purse: Long): Int {
        val o = e.o
        if (e.kind != K_BUY || o.optBoolean("ext") || m.optInt("qtyMax", 0) <= 0) return 1
        val stack = max(1, o.optInt("stack", 1))
        val unit = o.optLong("price", 0)
        // one stack per purchase (arrows, shot): no quantity; each Buy is one stack (user, 2026-09-29
        // 13:28: "No quantity on arrows"; one arrow purchase is whatever the game allows)
        var most = max(1, o.optInt("max", stack) / stack)
        if (unit > 0) most = min(most.toLong(), max(1L, purse / unit)).toInt()
        if (o.optInt("avail", -1) > 0) most = min(most, o.optInt("avail"))
        return min(most, m.optInt("qtyMax"))
    }

    /**
     * The vendor strip's figures ([vendorSlots]: bags, then ammo while a quiver / ammo pouch is worn), right-aligned to [right] on [cy]:
     * each the icon in the game's slot well and "have / of" beside it ([VendorSlots.text]), in its tone (red = bags full / no ammo,
     * amber = ammo low). One cell = one row at full size; two (a hunter's bags + ammo) = STACKED, bags over ammo, smaller, so the wider
     * "1850 / 3200" leaves Repair and Junk their room and the block never changes shape with them. Shown only, never a touch. Returns
     * the block's left edge ([right] = nothing drawn).
     */
    private fun vendorSlotsCells(c: Canvas, right: Float, cy: Float): Float {
        val cells = vendorSlots?.cells ?: return right
        if (cells.isEmpty()) return right
        val stacked = cells.size > 1
        val s = if (stacked) SLOTS_ICON_2 else SLOTS_ICON; val well = s * 0.31f      // UiKit.slot's well: 0.31 of the icon out each side
        val paints = cells.map {
            UiKit.numberPaint(if (stacked) SLOTS_TEXT_2 else SLOTS_TEXT, when (it.tone) {
                VendorSlots.Tone.OUT -> Theme.unusable; VendorSlots.Tone.LOW -> Theme.warn; VendorSlots.Tone.PLAIN -> Theme.text
            })
        }
        val texts = cells.map { VendorSlots.text(it) }                  // figures: no words, no Tr
        val left = right - (well + s + well + SLOTS_PAD + cells.indices.maxOf { paints[it].measureText(texts[it]) })
        for ((i, cell) in cells.withIndex()) {
            val ry = cy + (i - (cells.size - 1) / 2f) * SLOTS_ROW
            UiKit.slot(c, Icons.getOrUnknown(cell.icon), left + well, ry - s / 2f, s)
            val p = paints[i]
            c.drawText(texts[i], left + well + s + well + SLOTS_PAD, ry - (p.ascent() + p.descent()) / 2f, p)
        }
        return left
    }

    private fun vendorWindow(c: Canvas, r: RectF, m: JSONObject, now: Long) {
        val inner = UiKit.windowGround(c, r, marble = true)
        val block = blocked(now)
        val act = m.optJSONObject("act")
        val purse = m.optLong("money", 0)

        // ---- the tabs stand on top of the list, right of the ring; the purse ends their row
        val ty = r.top + 94f; val th = 108f
        val nSell = arr(m, "sell").size; val nBack = arr(m, "buyback").size
        // L and R on the row's outsides, always (the user, 15 Oct): the row starts one glyph's room further right
        val te = UiKit.TAB_END_W
        val spans = listOf(Triple(Tab.BUY, 176f + te, 366f + te), Triple(Tab.SELL, 362f + te, 552f + te), Triple(Tab.BACK, 548f + te, 798f + te))
        for ((t, x0, x1) in spans) {
            val on = t == tab
            val tr = RectF(x0, ty + (if (on) 4f else 12f), x1, ty + th)
            val (label, n, id) = when (t) {
                Tab.BUY -> Triple("Buy", 0, "tab buy"); Tab.SELL -> Triple("Sell", nSell, "tab sell")
                Tab.BACK -> Triple("Buyback", nBack, "tab back")
            }
            UiKit.tab(c, tr, label, on, n, cursor = cur == id)
            hits.add(RectF(x0, ty, x1, ty + th) to "tab:${t.name}")
        }
        UiKit.tabEnds(c, RectF(spans[0].second, ty + 12f, spans[0].third, ty + th), RectF(spans[2].second, ty + 12f, spans[2].third, ty + th))
        pFill.color = Color.rgb(96, 80, 50)
        c.drawRect(inner.left - 6f, ty + th, inner.right + 6f, ty + th + 2f, pFill)
        val pm = UiKit.bodyPaint(22f, Theme.dim).apply { textAlign = Paint.Align.RIGHT }
        val purseX = UiKit.money(c, purse, inner.right - 16f, ty + th / 2f + 6f, 30f, fromRight = true)
        // the words before the coins, measured; left out when they would reach the R glyph (the coins say it alone)
        val wordsR = inner.right - 16f - UiKit.moneyWidth(purse, 30f) - 14f
        if (wordsR - pm.measureText("Your money") > 798f + 2f * te + 8f) c.drawText(Tr.t("Your money"), wordsR, ty + th / 2f + 14f, pm)

        // ---- the list: two columns, row-major, dragged; the last row is cut by the strip
        val list = entries()
        val stripTop = inner.bottom - UiKit.STRIP
        val ly0 = ty + th + 8f; val ly1 = stripTop - 4f
        val lw = inner.width() - 50f
        val cw = (lw - 14f) / 2f
        viewA = RectF(inner.left - 6f, ly0, inner.right + 6f, ly1)
        contentA = ((list.size + 1) / 2) * VROW + 8f
        val at = list.indexOfFirst { it.cmd == cur }
        follow(if (at < 0) -1 else at / 2, VROW, viewA.height())
        scrollA = scrollA.coerceIn(0f, max(0f, contentA - viewA.height()))
        c.save(); c.clipRect(viewA)
        if (list.isEmpty()) c.drawText(Tr.t(when (tab) {
            Tab.BUY -> "This vendor has nothing for sale."
            Tab.SELL -> "Nothing in your bags that this vendor will buy."
            Tab.BACK -> "Nothing to buy back."
        }), inner.left + 24f, ly0 + 56f, UiKit.bodyPaint(27f, Theme.dim))
        for ((i, e) in list.withIndex()) {
            val x = inner.left + 4f + (i % 2) * (cw + 14f)
            val y = ly0 + 4f + (i / 2) * VROW - scrollA
            val row = RectF(x, y, x + cw, y + 124f)
            if (row.bottom < ly0 || row.top > ly1) continue
            val o = e.o
            val usable = !o.has("usable") || o.optBoolean("usable", true)
            val buyable = e.kind != K_BUY || (o.optBoolean("buyable", true) && o.optInt("avail", -1) != 0)
            val n = if (e.kind == K_BUY) o.optInt("stack", 1) else o.optInt("n", 1)
            val unit = o.optLong("price", 0)
            // fix/trade-currency (Interact i194): a currency / item cost is drawn (icon + amount) beside any money part; red when short
            val costs = if (e.kind == K_BUY && o.optBoolean("ext")) VendorCosts.of(o) else emptyList()
            val price = if (o.optBoolean("ext") && costs.isEmpty()) -1L else if (e.kind == K_SELL) unit * max(1, n) else unit
            var name = o.optString("name", "Item")
            if (e.kind == K_BUY && o.optInt("avail", -1) > 0) name += " (${o.optInt("avail")})"
            // THE QUANTITY LIVES ON THE ITEM (user, 2026-09-29 11:36: "move the quantity buttons to live on
            // the currently highlighted Item, and adjust that Item price with the QTY adjustment"): on the
            // one tile that is highlighted or selected, when it has a quantity; its price is the total
            val most = if (e.cmd == selected) mostOf(m, e, purse) else 1
            val q = if (most > 1) qty.coerceIn(1, most) else 0
            val shown = if (q > 0 && price >= 0) price * q else price
            val pad = cur != null && cur == e.cmd
            // the icon's number follows the quantity too (user, 12:37: "the vendor sells 5 waters, if I
            // change to 2, then it should show 10 on the Icon")
            // the press (a finger, or A on it: the user, b114 "Sell and buy with vendors still arent doing it") pushes the tile in
            UiKit.pressed(c, row, isPressed("sel:${e.cmd}")) {
                UiKit.itemPlate(c, row, itemIcon(o), name, Theme.quality(o.optInt("q", 1)), if (q > 0) n * q else n, shown,
                    affordable = e.kind == K_SELL || (shown <= purse && VendorCosts.short(costs) == null), selected = e.cmd == selected,
                    unusable = !usable, available = buyable, qty = q, canLess = q > 1, canMore = q < most,
                    lessGlyph = "rev_x".takeIf { pad && q > 0 }, moreGlyph = "rev_y".takeIf { pad && q > 0 },
                    costs = costs.takeIf { it.isNotEmpty() }?.map { Icons.getOrUnknown(it.icon.takeIf { i -> i > 0 }) to VendorCosts.num(it.n) })
                if (cur == e.cmd) UiKit.focus(c, row)
            }
            ownPress.add("sel:${e.cmd}")
            val clip = RectF(row.left, max(row.top, ly0), row.right, min(row.bottom, ly1))
            if (clip.height() > 0f) hits.add(clip to "sel:${e.cmd}")
            if (q > 0) {
                // after the row's own area: the last area that holds a finger wins
                val (less, count, more) = UiKit.plateQty(row)
                if (less.bottom > ly0 && less.top < ly1) {
                    hits.add(less to "qty:-"); hits.add(count to "qty:max"); hits.add(more to "qty:+")
                }
            }
        }
        c.restore()
        UiKit.scrollBar(c, RectF(inner.right - 40f, ly0, inner.right - 2f, ly1),
            if (contentA > 0f) scrollA / contentA else 0f,
            if (contentA > 0f) min(1f, (scrollA + viewA.height()) / contentA) else 1f)

        // ---- THE TOOLTIP of the highlighted / selected item (user, 2026-09-30: "Always, for the highlighted
        // item"; compare "Automatically, like the game"), over the OTHER column so the tile stays in sight
        // (UI Art's placement). The addon sends it for the controller's highlight, or for what a finger selected.
        val shownCmd = cur ?: selected
        val ti = list.indexOfFirst { it.cmd == shownCmd }
        if (ti >= 0) tipFor(shownCmd)?.let { t ->
            val o = list[ti].o
            // two thirds of a column (user, 2026-09-30: "I like the 2/3rds"), against the highlighted column's side
            val tw = cw * 2f / 3f
            val otherLeft = inner.left + 4f + (1 - ti % 2) * (cw + 14f)
            val tx = if (ti % 2 == 0) otherLeft else otherLeft + cw - tw
            val rowTop = ly0 + 4f + (ti / 2) * VROW - scrollA
            val ty0 = rowTop.coerceIn(ly0, max(ly0, ly1 - TIP_MIN_ROOM))
            val curLeft = inner.left + 4f + (ti % 2) * (cw + 14f)
            val cx0 = if (ti % 2 == 0) curLeft + cw - tw else curLeft
            drawTip(c, tx, ty0, tw, o.optString("name", "Item"), o.optInt("q", 1), t, ly0, ly1, cx0, takesTouch = true)
        }

        // ---- the strip: what can be done. Repair and junk on the left, the ONE action on the right.
        val strip = UiKit.strip(c, inner)
        val cy = strip.centerY() + 2f
        val bx = inner.right - 8f
        val btn = RectF(bx - 250f, cy - 55f, bx, cy + 56f)
        val e = list.firstOrNull { it.cmd == selected }
        val word = when (tab) { Tab.BUY -> "Buy"; Tab.SELL -> "Sell"; Tab.BACK -> "Buyback" }
        qtyMost = 1
        // THE BAG / AMMO FIGURES (feat/vendor-bag-slots; the user, 2026-11-16: "when talking to a vendor in the buy screen I should see
        // my bag slots available as well as ammo slots available (if applicable)", then "It should show like bag slots out of how many
        // available and for ammo it should show ammo/total available space"): on every tab, just left of the action button, so a buy,
        // a sale or a buyback shows its change beside the button that made it; the result line and Repair / Junk keep the rest
        val leftEnd = vendorSlotsCells(c, btn.left - 24f, cy).let { if (it < btn.left - 24f) it - 28f else it }
        if (e == null) {
            goWhy = "Select an item first"
            stripButton(c, btn, word, "go", enabled = false, busy = false, id = "go")
        } else {
            val o = e.o
            val unit = o.optLong("price", 0)
            qtyMost = mostOf(m, e, purse)
            qty = qty.coerceIn(1, qtyMost)
            val price = when (e.kind) { K_SELL -> unit * max(1, o.optInt("n", 1)); K_BUY -> unit * qty; else -> unit }
            val short = if (e.kind == K_BUY && o.optBoolean("ext")) VendorCosts.short(VendorCosts.of(o), qty) else null
            val why = when {
                short != null -> VendorCosts.shortWords(short)
                e.kind == K_BUY && !o.optBoolean("buyable", true) -> "The vendor will not sell you this"
                e.kind == K_BUY && o.optInt("avail", -1) == 0 -> "Sold out"
                e.kind != K_SELL && price > purse -> "Not enough money"
                e.slot < 0 -> "The game gave this no tap cell"
                else -> null
            }
            if (why == null) goCmd = e else goWhy = why
            stripButton(c, btn, word, "go", why == null && (block == null || pendingCmd == e.cmd),
                pendingCmd == e.cmd, glyph = "rev_a".takeIf { cur != null && cur == e.cmd }, id = "go")
        }
        // issue 756: Repair all and Sell junk stay, each in its own place, whatever the last action says (VendorStrip)
        val plan = VendorStrip.plan(inner.left + 8f, leftEnd, m.optBoolean("canRepair"), m.optBoolean("needsRepair"), m.optInt("junk", 0) > 0)
        // on the Buy / Sell / Buyback tabs X = Repair All and Y = Sell Junk (user, 2026-10-01): their glyphs on the icons
        val onTab = cur?.startsWith("tab ") == true
        plan.repair?.let { sp ->
            val x = sp.left
            val cost = m.optLong("repairCost", 0)
            val slot = act?.let { slotOf(it, "repair") } ?: -1
            val box = RectF(x, cy - 54f, sp.right, cy + 54f)
            UiKit.tex("icon_repair")?.let { c.drawBitmap(it, null, RectF(x, cy - 52f, x + 104f, cy + 52f), UiKit.pixel) }
            val rp = UiKit.bodyPaint(24f)
            c.drawText(fit(rp, "Repair all", sp.right - (x + 118f)), x + 118f, cy - 10f, rp)
            if (onTab) UiKit.pad(c, "rev_x", x + 14f, cy - 38f, 40f)
            UiKit.money(c, cost, x + 118f, cy + 18f, 25f, if (cost <= purse) Theme.text else Theme.unusable)
            if (pendingCmd == "repair" || pressed.startsWith("act:repair")) UiKit.glow(c, box, Theme.gold, 0.4f)
            if (cur == "repair") UiKit.focus(c, box)
            val rh = when {
                cost > purse -> "why:Not enough money to repair"
                slot < 0 -> "why:The game gave this no tap cell"
                else -> "act:repair|$slot"
            }
            hits.add(box to rh)
            if (onTab && !rh.startsWith("why:")) glyphHits["rev_x"] = rh      // X = Repair All: its press shows here
        }
        // review (feat/vendor-bag-slots): the free-slot cells took the strip's spare room, and with two two-digit counts the full
        // 270 box no longer fitted - Sell junk vanished. It gives up its slack instead, never pushed out by the counts
        var words = plan.words
        plan.junk?.let { sp ->
            val x = sp.left
            val slot = act?.let { slotOf(it, "junk") } ?: -1
            val box = RectF(x, cy - 54f, sp.right, cy + 54f)
            UiKit.slot(c, UiKit.tex("icon_junk"), x + 8f, cy - 44f, 88f)
            // the words run past the box in French ("Vendre la camelote"); with the free-slot cells to the right they would touch
            // the bag cell, so they shrink (to 20) and then cut to end before leftEnd
            val jRoom = leftEnd - (x + 112f)
            if (jRoom >= 40f) {
                val jp = UiKit.bodyPaint(24f); val jw = jp.measureText(Tr.t("Sell junk"))
                if (jw > jRoom) jp.textSize = max(20f, 24f * jRoom / jw)
                val jt = fit(jp, "Sell junk", jRoom); val jv = m.optLong("junkValue", 0)
                c.drawText(jt, x + 112f, cy - 10f, jp)
                UiKit.money(c, jv, x + 112f, cy + 18f, 25f)
                // the answer right of it starts past these words too
                words = words?.let { VendorStrip.after(it, x, x + 112f + max(jp.measureText(jt), UiKit.moneyWidth(jv, 25f))) }
            }
            if (onTab) UiKit.pad(c, "rev_y", x + 22f, cy - 30f, 40f)
            if (pendingCmd == "junk" || pressed.startsWith("act:junk")) UiKit.glow(c, box, Theme.gold, 0.4f)
            if (cur == "junk") UiKit.focus(c, box)
            hits.add(box to if (slot >= 0) "act:junk|$slot" else "why:The game gave this no tap cell")
            if (onTab && slot >= 0) glyphHits["rev_y"] = "act:junk|$slot"     // Y = Sell Junk: its press shows here
        }
        vendorResult(c, strip, words, now)
        UiKit.windowFrame(c, r, m.optJSONObject("npc")?.optString("name", "") ?: "Vendor",
            UiKit.tex("portrait_vendor"), Theme.gold, closeDown = pressed == "x", closeB = closeB())
    }

    companion object {
        /** i161: the words fields X opens on the voice page (never To, the money or the level range) */
        val VOICE_FIELDS = setOf("mailsubject", "mailbody", "ahtext")
        /** feat/text-input: the boxes the suggestion strip and autocorrect help (words, not numbers; To has its own name chips) */
        val TYPING_FIELDS = setOf("mailsubject", "mailbody", "ahtext")
        /** a finger on a field's microphone: its voice page when the field opens this soon after */
        const val VOICE_WANT_MS = 4000L
        /** i177: B's hand-over of a mail box ([mailAfterField]): nothing runs after it */
        const val MAIL_CLOSE = "close"
        const val SPK_EVERY_MS = 3_000L
        /** i172: the auction rows a finger can star (the add-on's iqty cells name rows 1..40, QTY_MAX); past it, Select */
        const val FAV_PICK_MAX = 40
        const val PAPER_GOLD = 2            // UI Art's gold selection look; the user's pick replaces it
        const val CLOSE_B_LOOK = 1
        const val TIP_STEP = 90f                // px the tooltip stack moves per right-stick step
        const val TIP_MIN_ROOM = 260f           // a tooltip starts no lower than this above the list's foot        // the user's pick (2026-09-29 11:23, replacing 2): a small B on the X's corner
        const val LINE_H = 111f           // a line of a gossip page: 48 dp, the touch floor
        const val VROW = 132f             // a vendor row and the gap under it
        /** the vendor strip's bag / ammo figures (feat/vendor-bag-slots): one cell = the icon and the figures' size, icon-to-figures gap */
        const val SLOTS_ICON = 58f
        const val SLOTS_TEXT = 36f
        const val SLOTS_PAD = 6f
        /** two cells, stacked: the icon, the figures' size, centre to centre (36 px icons in their wells: 58 px each, end to end) */
        const val SLOTS_ICON_2 = 36f
        const val SLOTS_TEXT_2 = 30f
        const val SLOTS_ROW = 58f

        const val DISMISS_BACK_MS = 2_500L
        const val STALE_MS = 40_000L      // the addon re-sends every 15 s; two missed = the game is gone
        const val TRUST_TRIES = 3             // taps of the trust cell per load of the addon
        const val TRUST_GAP_MS = 6_000L       // and the least time between two of them
        const val LIVE_MS = 25_000L       // actions need a document this recent
        const val PENDING_TIMEOUT_MS = 8_000L
        /** i168: the Sell form's Post is Start (the kit's Start / Menu glyph, as DialogView draws PADFORWARD) */
        const val POST_GLYPH = "rev_plus"
        const val PENDING_FOLD_MS = 1_500L    // no document at all this long after an action: the window folds away
        const val PRESS_MIN_MS = 160L         // a press stays visibly DOWN at least this long
        const val ALOUD_W = 158f        // the NPC page's Read aloud (the Y glyph and the speaker)
        private val PAD_FACES = setOf("PAD1", "PAD2", "PAD3", "PAD4")
        /** the room for an LB / RB glyph outside the mailbox's tab pair */
        private const val MAIL_GLYPH_W = 64f
        /** issue 733: the mail attachment chooser's grid: a tile, the gap between tiles, the grid's own margin inside the dialog's pad */
        const val PICK_SZ = 96f
        const val PICK_GAP = 18f
        const val PICK_IN = 30f
        /** the chooser's columns: eight where they fit */
        const val PICK_COLS = 8
        private const val PICK_COLS_MIN = 4
        /**
         * issue 733: the chooser's columns and its box's width on a window [roomW] px wide. Each side holds UiKit.dialog's content pad
         * (70 * DIALOG) and the grid's own [PICK_IN]; the box keeps 20 px off each edge of the window. Eight columns where they fit (1055 px
         * on the Thor), else as many as the width leaves (at least four) - a column dropped, never one cropped.
         */
        fun pickerCols(roomW: Float): Pair<Int, Float> {
            val pad = 70f * UiKit.DIALOG + PICK_IN
            val room = roomW - 40f
            val per = ((room - 2f * pad + PICK_GAP) / (PICK_SZ + PICK_GAP)).toInt().coerceIn(PICK_COLS_MIN, PICK_COLS)
            // the grid's own width plus both sides: within [room] whenever [per] came from it (only the four-column floor goes past)
            return per to per * PICK_SZ + (per - 1) * PICK_GAP + 2f * pad
        }
        /** the trade window's bag grid: the add-on's N.trd.BAG_COLS */
        private const val TRADE_BAG_COLS = 5
        /** the game's INBOXITEMS_TO_DISPLAY */
        private const val PER_PAGE = 7
        /** the keyboard's D-pad repeat (Bags' values) */
        private const val KB_REPEAT_FIRST_MS = 280L
        private const val KB_REPEAT_MS = 70L
        private val FACE_SLOTS = listOf(PadInput.SLOT_FACE_BOTTOM to "PAD1", PadInput.SLOT_FACE_RIGHT to "PAD2",
                                        PadInput.SLOT_FACE_LEFT to "PAD3", PadInput.SLOT_FACE_TOP to "PAD4")
        const val PAD_ECHO_MS = 700L          // the document's nav.last within this long of the reader's own edge is that same press
        const val LOCKOUT_MS = 500L       // one touch = one action: a double tap is one touch
        const val NOTE_MS = 4_000L
        const val SCROLL_STEP = 170f      // one D-pad step of the quest text: about five lines

        private const val K_OPTION = 0; private const val K_AVAIL = 1; private const val K_ACTIVE = 2
        private const val K_CHOICE = 3; private const val K_BUY = 4; private const val K_SELL = 5
        /** i141: the pet trainer's secure Train click waits this long after the select */
        private const val PET_TRAIN_MS = 300L
        /** issue 667 (Interact i192): the bank's Purchase, the add-on's itrain row's third cell (the game's own Purchase button) */
        const val BANK_BUY_COL = 2
        /** issue 713 (Interact i199): the partner's "Will not be traded" slot as a waiting spell's target, the itrain row's fourth cell */
        const val TRADE_ENCH_COL = KitTarget.TRADE7_COL
        /** i142: the gap between the game's row click and its Train button (the selection lands in between) */
        private const val PET_ROW_MS = 350L
        /** feat/text-input: the auction house's search bar row over the categories and the results (its 84 px and the gap under it) */
        const val AH_BAR_H = 96f
        private const val K_BACK = 6; private const val K_TRAIN = 7; private const val K_PET = 8; private const val K_MAIL = 9; private const val K_AH = 10; private const val K_TAXI = 11; private const val K_LOOT = 12

        private val DAYS_BEFORE = intArrayOf(0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334)
    }
}

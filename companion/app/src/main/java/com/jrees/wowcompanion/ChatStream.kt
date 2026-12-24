package com.jrees.wowcompanion

/**
 * TYPED CHAT AND QUICK CHAT GO THROUGH THE ADD-ON (the user, 2026-10-07: "Send from the add-on, like quick chat"; it replaced the
 * 09-28 typed-chat route, whose injected letters made Android's keyboard app show itself over the companion). Chat.lua chat12 keeps
 * a BUFFER that this class fills one pad tap per character as the player types, and sends with ONE SendChatMessage inside the tap
 * on its Send cell (the hardware event). The cells are Chat.lua's (rows "chq" / "chr" / "chs", namespace "chat"):
 *   chq 0-11 presets, 12 delete, 13 clear, 14 / 15 the letters spell the whisper target / the message, 16-22 the type, 23 SEND,
 *   24-39 the characters 32-47; chr 0-39 the characters 48-87; chs 0-38 the characters 88-126 but "|" (chat13);
 *   chs 39 SHOWS the chat on the top screen (the add-on's own frame, chat13), chs 36 hides it.
 *
 * THE ADD-ON'S BUFFER IS THE TRUTH (Quests' condition: a tap can land on the sink, and a lost letter is silent). Every typed pick is
 * answered with the buffer's length + hash ([hash], the same sum in Lua), never the text. Letters are answered lazily (one flush
 * after a pause in typing), so this class only CHECKS before a send: it taps 15 ("report now"), and sends only when the answer
 * matches what the player wrote; otherwise it clears and types it all again (twice at most), then gives up with the text kept.
 *
 * A cell swallows a second press within 0.25 s, and taps queue, so a letter that may land too soon after its own last press
 * ("ll", and since the launcher's taps cost nothing also "lol", "that") goes as ONE spaced batch [spacer, letter]. The spacer is the
 * top-screen cell that matches what shows (39 while it shows, 36 while hidden), so it changes nothing.
 *
 * Pure Kotlin, tested off the device (tools/chat_test): [taps] hands cells to TapBridge (gap in ms between a batch's taps), [now]
 * is the clock, and the view feeds the add-on's answers to [heard].
 *
 * #477 (UTF-8 chat, Chat.lua chat43): a character of another script (Cyrillic, Greek, CJK ...: [Voice.keepsScript]) goes as its UTF-8
 * BYTES, each byte a prefix cell on the command row ([HI_A] = 0x80 + the next letter's code - 32, [HI_B] = 0xC0 + it; letters 32..95)
 * and then that letter cell. The add-on's buffer is bytes (WoW's chat is UTF-8), so the length, hash and limits here are UTF-8 bytes
 * ([bytes]); a delete takes the whole last character there, as here. Printable ASCII is one cell, as before.
 *
 * [field] (chat22, 1.0.8: Send Mail and the auction-house search): the same rows fill ONE field another add-on borrowed from Chat.lua
 * (WC.chatField) while it holds the controller; Send hands the text to that add-on. No type, no target, no top-screen chat: the type
 * is "FIELD" (what Chat.lua reports while a field is open), a resync is the body alone, and nothing here ever shows or hides the
 * chat on the top screen. [maxLen] is the field's own limit (Chat.lua's field.max).
 */
class ChatStream(
    private val taps: (cells: List<Pair<String, Int>>, gapMs: Long) -> Boolean,
    private val now: () -> Long = { System.currentTimeMillis() },
    val field: Boolean = false,
    private val maxLen: Int = MAX,
    /** issue 708: the game is streamed from a PC (PlayGate.streamingNow): answers take longer, so the wait is longer and a lost check is asked again */
    private val streaming: () -> Boolean = { false },
    /** issue 738: the taps handed over are still going out (TapBridge.goingOut), to the PC or, on the device, one by one from the shell */
    private val goingOut: () -> Boolean = { false },
) {
    companion object {
        const val BACK = 12; const val CLEAR = 13; const val TGT = 14; const val BODY = 15; const val SEND = 23
        val TOP_ON = "chs" to 39
        val TOP_OFF = "chs" to 36
        /** how soon the top screen's state is asked for again when an answer says it is not what was asked */
        const val TOP_RETRY_MS = 2000L
        const val REPEAT_GAP_MS = 300L
        const val BATCH_GAP_MS = 150L
        /** TapBridge's rest after every batch: the least time between two batches' taps (S3: the launcher's taps take no time) */
        // (80 until the 1690 review: behind a backlog two single letters are only 16 + 30 ms apart on Desktop, 20 + 30 in the launcher, and a letter
        // that came again four places later fell into the pad's repeat guard: the check failed and the whole message was typed a second time)
        const val REST_MS = 46L
        /** how long a check (15) or a send (23) may go unanswered before the send is given up, the text kept */
        const val ANSWER_MS = 4000L
        /** issue 708: the same wait while the game is streamed from a PC (the stream's own delay both ways) */
        const val STREAM_ANSWER_MS = 7000L
        /** issue 738: the longest the wait stays open for taps still going out: half as long again as their least time ([busy]: a tap counted as
         *  150 ms here takes the PC 166 and more) and this much, should [goingOut] ever hang */
        const val GOING_SLACK_MS = 5000L
        /** issue 708: the refusals' wording (never "the add-on" alone: a player read that as "the add-on is not working") */
        const val NO_ANSWER = "No answer from the game. Try Send again."
        const val LETTERS_LOST = "Some letters were lost on the way. Try Send again."
        /** the Chat room was left while a message was going out (Home says it) */
        const val LEFT_EARLY = "Not sent: open Chat to send it"
        /** ... and it was a spoken line (hold to talk), whose words are not in the bar */
        const val LINE_DROPPED = "Not sent: Chat was left too soon"
        /** the same for a [field] stream (a rename, the mail field): those rooms have no Send button, so no "Try Send again" */
        const val NO_ANSWER_FIELD = "No answer from the game"
        const val LETTERS_LOST_FIELD = "Some letters were lost on the way"
        const val MAX = 255
        const val TARGET_MAX = 48
        /** the types and their cells; WHISPER goes to the spelt target */
        val TYPES = linkedMapOf("SAY" to 16, "PARTY" to 17, "RAID" to 18, "GUILD" to 19, "YELL" to 20, "REPLY" to 21, "WHISPER" to 22,
            "CHANNEL" to 11)       // chat16: a joined channel, its NUMBER spelt as the target (setTarget("2"))

        /** the cell that types [ch], or null for a character chat cannot carry (printable ASCII only, and not "|": chat13) */
        fun cellOf(ch: Char): Pair<String, Int>? = when (ch.code) {
            in 32..47 -> "chq" to ch.code - 8
            in 48..87 -> "chr" to ch.code - 48
            124 -> null
            in 88..126 -> "chs" to ch.code - 88
            else -> null
        }

        /** #477: the prefix cells (Chat.lua chat43, the command row's columns 2 / 3): the next letter types byte 0x80 / 0xC0 + its code - 32 */
        val HI_A = "chcmd" to 2
        val HI_B = "chcmd" to 3

        /**
         * the cells that type [ch]: printable ASCII but "|" = its one cell; another script's character ([Voice.keepsScript]) = its UTF-8
         * bytes, each [HI_A] or [HI_B] then the letter cell of (byte & 0x3F) + 32; null = chat cannot carry it (an emoji, a control)
         */
        fun cellsOf(ch: Char): List<Pair<String, Int>>? {
            cellOf(ch)?.let { return listOf(it) }
            if (!Voice.keepsScript(ch) && !latinLetter(ch)) return null
            val out = ArrayList<Pair<String, Int>>(6)
            for (b in ch.toString().toByteArray(Charsets.UTF_8)) {
                val v = b.toInt() and 0xFF
                if (v < 0x80) return null
                out.add(if (v < 0xC0) HI_A else HI_B)
                out.add(cellOf(((v and 0x3F) + 32).toChar()) ?: return null)
            }
            return out
        }

        /**
         * Issue 606's feature (the owner's pick 2026-12-01, accented letters for EU names): a Latin letter with an accent (Latin-1 and
         * Latin Extended-A, U+00C0..U+017F, letters only: é ñ ü ß æ œ ł ...) goes as its UTF-8 bytes too (2 bytes, the same byte cells).
         * The keyboard's picker types them; a To suggestion's name may hold them. Voice still folds them to ASCII (Voice.fold).
         */
        fun latinLetter(ch: Char): Boolean = ch.code in 0xC0..0x17F && ch.isLetter()

        /** [s]'s length as the add-on counts it (Lua's #: UTF-8 bytes) */
        fun bytes(s: String): Int = s.toByteArray(Charsets.UTF_8).size

        /** Chat.lua's hashOf: h = (h * 31 + byte) mod 16777213 over the UTF-8 bytes (ASCII: one byte a character, as before) */
        fun hash(s: String): Int {
            var h = 0L
            for (b in s.toByteArray(Charsets.UTF_8)) h = (h * 31 + (b.toInt() and 0xFF)) % 16777213L
            return h.toInt()
        }

        /** only what chat can carry ([cellsOf]), no more than [max] UTF-8 bytes (never half a character) */
        fun carry(s: String, max: Int): String {
            val sb = StringBuilder()
            var n = 0
            for (ch in s) {
                if (cellsOf(ch) == null) continue
                val b = if (ch.code < 0x80) 1 else if (ch.code < 0x800) 2 else 3
                if (n + b > max) break
                sb.append(ch); n += b
            }
            return sb.toString()
        }
    }

    /** one answer of the add-on's: {"type":"chatt"} (typed) or {"type":"chatq"} (presets, types) */
    data class Heard(val kind: String, val op: String, val ok: Boolean, val why: String?, val ty: String,
                     val len: Int = -1, val h: Int = -1, val tlen: Int = -1, val th: Int = -1, val into: String = "",
                     val top: Boolean? = null,
                     /** chat32: the add-on armed its /command cell with this body (the check's answer) */
                     val cmd: Boolean = false,
                     /** issue 714: the add-on's own count of its chatt answers (Chat.lua tack's `n`), -1 = not said; diagnostics only */
                     val n: Int = -1)

    /**
     * Issue 714 (every Party send while streaming ended "no_answer step=check checks=4 retypes=2": two checks answered with a buffer
     * that did not match, then silence): the LAST chatt answer heard before a give-up, for the refusal's line. Never the text: the
     * answer's op (a code: body / key / send ...), the add-on's own answer count, whether its length was the mirror's, and how long
     * before the give-up it came. [op] "" = no chatt answer heard at all since this chat started; [answers] = heard during this send.
     */
    data class LastHeard(val op: String, val n: Int, val lenOk: Boolean, val msBefore: Long, val answers: Int)

    /**
     * Issue 708: what the last refusal was, for the WCCHAT log line and the problem report (ChatRefusals). Never the text, never the
     * game's own reason (it can name a player): a short code, the step it stopped at, the full re-types, ms since the tap, stream or not.
     */
    data class Refusal(val reason: String, val step: String, val retypes: Int, val sinceTapMs: Long, val streaming: Boolean, val asked: Int,
                       /** issue 714: the last chatt answer heard before it ([LastHeard]); null = not recorded (the line leaves it out) */
                       val heard: LastHeard? = null,
                       /** the message's own type (the open tab's may be another by the time this is read) */
                       val type: String = "")

    sealed class Event {
        object Sent : Event() { override fun toString() = "Sent" }
        data class Refused(val why: String) : Event()
        data class QuickSent(val k: Int) : Event()
    }

    var onEvent: (Event) -> Unit = {}

    /** issue 708: the last refusal's facts, set just before its [Event.Refused] */
    var lastRefusal: Refusal? = null; private set

    /** issue 708: how long a check or a send may go unanswered: longer while streaming (and counted from when its taps have gone out: [tick]),
     *  today's timing on the device */
    fun answerMs(): Long = if (isStreaming()) STREAM_ANSWER_MS else ANSWER_MS
    /** issue 708: the no-answer wording: Chat's own sends say "Try Send again", a [field] stream the plain words */
    private fun noAnswer() = if (field) NO_ANSWER_FIELD else NO_ANSWER
    private fun isStreaming(): Boolean = try { streaming() } catch (_: Throwable) { false }

    /** a refusal: its facts kept ([lastRefusal]), then the event; [reason] a short code, [at] when the tap was */
    private fun refuse(why: String, reason: String, stepName: String, at: Long) {
        val t = now()
        val last = lastHeard?.let { h -> LastHeard(h.op, h.n, h.len == lastHeardBytes, (t - lastHeardAt).coerceAtLeast(0L), heardInSend) }
            ?: LastHeard("", -1, false, -1L, heardInSend)
        lastRefusal = Refusal(reason, stepName, lastRetypes, (t - at).coerceAtLeast(0L), isStreaming(), checkAsks, last, type)
        onEvent(Event.Refused(why))
    }

    // ---- issue 714: the last chatt answer heard (logging only: nothing is decided on it), the mirror's byte length when it came, the
    // answers heard since the send began
    private var lastHeard: Heard? = null
    private var lastHeardAt = 0L
    private var lastHeardBytes = -1
    private var heardInSend = 0

    // ---- what the add-on will hold once every tap so far has landed (the optimistic mirror)
    var body = ""; private set
    var target = ""; private set
    var type = if (field) "FIELD" else "SAY"; private set
    /** the chat on the top screen (the add-on's frame) is to show */
    var top = false; private set
    private var topAt = 0L
    private var into = "body"
    /** the cells handed over last, newest last, each with the least time that comes before it (the queue may only add to it) */
    private val recent = ArrayList<Pair<Pair<String, Int>, Long>>()

    // ---- the add-on's last word on the typed buffer and on the type
    var heardType: String? = null; private set
    private var heardT: Heard? = null

    // ---- a send in progress
    private enum class Step { NONE, CHECK, SEND }
    private var step = Step.NONE
    private var stepAt = 0L
    private var tries = 0
    /** issue 708: checks (15) asked for this send; while streaming a check nobody answered is asked once more */
    private var checkAsks = 0
    private var reasked = false
    private var pendingQuick = -1        // a preset waiting for its type to be confirmed
    // 15s handed over and not answered yet: a check's answer is the one that answers the LAST 15 (a resync taps one of its own)
    private var pendingBody = 0
    private var quickAt = 0L
    /** a message (or a preset waiting for its type) is on its way */
    val sending: Boolean get() = step != Step.NONE || pendingQuick >= 0

    /**
     * FROM SEND ON THE MESSAGE IS LOCKED (the 1690 review, 2026-12-22): its words, its chat and its person stay what they were when Send was
     * pressed, until the answer is there. A tab opened under "Sending…" (All, to see whether it went; a change of group by itself) or the bar
     * edited changed them under the send: the check no longer matched, everything was typed again with the NEW type, and a Guild message went
     * out in Say, or to the person whose tab was opened. 1.0.62 could do it with a short message; a long one on a stream is on its way for up to
     * a minute now (issue 738). What the view asks for meanwhile waits here (the last word counts) and is typed when the send is over
     * ([settled]). A [field] has one place to go to: its text follows the player as before.
     */
    private val locked: Boolean get() = sending && !this.field
    private var lateBody: String? = null
    private var lateTarget: String? = null
    private var lateType: String? = null

    /** the send is over: what was asked for meanwhile goes to the add-on now */
    private fun settled() {
        if (locked) return
        val b = lateBody; val g = lateTarget; val t = lateType
        lateBody = null; lateTarget = null; lateType = null
        if (g != null) setTarget(g)
        if (t != null) setType(t)
        if (b != null) setBody(b)
    }

    // ---- ptt-speed timing of the last send (the user, 2026-11-18: "I see the message on screen and push A and there's a solid 5-6
    // seconds before it shows up in chat"): ms, never the words. [lastCheckMs] = the check (15) handed over -> its matching answer
    // (the letters still queued in front of it included), [lastSendMs] = Send (23) handed over -> the add-on's "sent", [lastRetypes]
    // = full re-types after a check that did not match, [lastQueuedMs] = how long the letters still had to land when send() came
    var lastCheckMs = -1L; private set
    var lastSendMs = -1L; private set
    var lastRetypes = 0; private set
    var lastQueuedMs = 0L; private set
    private var checkStart = 0L

    /**
     * Hands [cells] over, in order, clear of every cell's repeat guard (0.25 s). Only the least times are counted ([BATCH_GAP_MS]
     * inside a batch, [REST_MS] between batches; S3: the launcher's taps cost nothing more), since a queue may only add to them. A
     * cell less than [REPEAT_GAP_MS] after its own last press: inside a batch a spacer before it, when that is enough; else it goes
     * as its own batch [spacer, cell] with [REPEAT_GAP_MS] between.
     */
    private fun go(cells: List<Pair<String, Int>>): Boolean {
        if (cells.isEmpty()) return true
        val batch = ArrayList<Pair<String, Int>>()
        fun flush(): Boolean {
            if (batch.isEmpty()) return true
            val ok = taps(ArrayList(batch), if (batch.size > 1) BATCH_GAP_MS else 0L)
            if (ok) busy(batch.size, if (batch.size > 1) BATCH_GAP_MS else 0L)
            batch.clear()
            return ok
        }
        fun handed(c: Pair<String, Int>, before: Long) { recent.add(c to before); if (recent.size > 8) recent.removeAt(0) }
        val spacer = if (top) TOP_ON else TOP_OFF
        for (c in cells) {
            val before = if (batch.isEmpty()) REST_MS else BATCH_GAP_MS
            val since = sinceOwn(c, before)
            when {
                since >= REPEAT_GAP_MS -> { batch.add(c); handed(c, before) }
                batch.isNotEmpty() && since + BATCH_GAP_MS >= REPEAT_GAP_MS -> {
                    batch.add(spacer); handed(spacer, before); batch.add(c); handed(c, BATCH_GAP_MS)
                }
                else -> {
                    if (!flush()) return false
                    if (!taps(listOf(spacer, c), REPEAT_GAP_MS)) return false
                    busy(2, REPEAT_GAP_MS)
                    handed(spacer, REST_MS); handed(c, REPEAT_GAP_MS)
                }
            }
        }
        if (!flush()) return false
        pendingBody += cells.count { it == "chq" to BODY }
        return true
    }

    /**
     * VOICE'S GOLD FILL (the user's pick 2026-11-16, the voice sheet: "A gold fill on Send shows copy progress"): when the taps handed over
     * so far will all have landed, at the least times above (the queue may only add to them). An estimate for the drawing only: the send
     * still waits for the add-on's own length and hash check.
     */
    private var busyUntil = 0L
    private fun busy(n: Int, gap: Long) {
        val t = now()
        busyUntil = maxOf(busyUntil, t) + REST_MS + (n - 1).coerceAtLeast(0) * gap
        goingUntil = maxOf(goingUntil, t + (busyUntil - t) * 3 / 2 + GOING_SLACK_MS)
    }

    /** issue 738: the latest the taps handed over may count as still going out, and when they last did ([tick]) */
    private var goingUntil = 0L
    private var goingAt = 0L

    /** how long the taps handed over so far still take to land (0 = all landed, as far as the least times tell) */
    fun copyLeftMs(): Long = (busyUntil - now()).coerceAtLeast(0L)

    /** the least time between [c]'s last press and a press [before] ms after the newest one (enough = [REPEAT_GAP_MS]) */
    private fun sinceOwn(c: Pair<String, Int>, before: Long): Long {
        var t = before
        for (i in recent.indices.reversed()) {
            if (recent[i].first == c) return t
            t += recent[i].second
            if (t >= REPEAT_GAP_MS) return t
        }
        return REPEAT_GAP_MS
    }

    private fun letters(s: String): List<Pair<String, Int>> = s.flatMap { cellsOf(it) ?: emptyList() }

    /** only what chat can carry, and no more than the game takes (UTF-8 bytes: the add-on's limits are Lua lengths) */
    fun clean(s: String, max: Int = MAX): String = carry(s, max)

    /**
     * The message as the player has it now. Sends what differs: deletes back to the common start, then the new characters.
     * Returns false when a tap could not be handed over (the game not live, an add-on without the rows).
     */
    fun setBody(want0: String): Boolean {
        val want = clean(want0, maxLen)
        if (locked) { lateBody = want.takeIf { it != body }; return true }
        return typeBody(want)
    }

    private fun typeBody(want: String): Boolean {
        if (want == body) return true
        val cells = ArrayList<Pair<String, Int>>()
        if (into != "body") { cells.add("chq" to BODY); into = "body" }
        val common = body.commonPrefixWith(want).length
        val deletes = body.length - common
        // a long way back is a clear and a retype when that is fewer taps; after a [drop] nobody knows how much of it had landed
        // (the 1690 review: a delete costs about two and a half letters - its own spacer against the pad's repeat guard: a spoken line said again was
        // typed as 36 single deletes and 45 letters, 18.7 s, where one clear and 45 letters take 6.7 s)
        if (halfTyped || deletes > 1 && letters(want).size * 2 < deletes * 5) {
            halfTyped = false
            cells.add("chq" to CLEAR)
            cells.addAll(letters(want))
        } else {
            repeat(deletes) { cells.add("chq" to BACK) }
            cells.addAll(letters(want.substring(common)))
        }
        body = want
        return go(cells)
    }

    /** the whisper target ("" for none): spelt into the add-on's second buffer, then back to the message */
    fun setTarget(want0: String): Boolean {
        val want = clean(want0, TARGET_MAX)
        if (locked) { lateTarget = want.takeIf { it != target }; return true }
        return typeTarget(want)
    }

    private fun typeTarget(want: String): Boolean {
        if (want == target && !targetUnsure) return true
        targetUnsure = false
        val cells = ArrayList<Pair<String, Int>>()
        cells.add("chq" to TGT)
        cells.add("chq" to CLEAR)
        cells.addAll(letters(want))
        cells.add("chq" to BODY)
        target = want; into = "body"
        return go(cells)
    }

    /** the chat on the top screen: the add-on's frame shows ([on]) or goes; one tap, no game action */
    fun setTop(on: Boolean): Boolean {
        if (on == top) return true
        top = on
        topAt = now()
        return go(listOf(if (on) TOP_ON else TOP_OFF))
    }

    /** some of a dropped message's letters are in the add-on's buffer: the next text clears it first */
    private var halfTyped = false
    /** the person's name may have been among the letters dropped: spelt again before the next whisper (a quick phrase goes to whatever name is there) */
    private var targetUnsure = false

    /** a message is on its way and its Send has not been handed over: it can still be called back ([drop]) */
    val canCallBack: Boolean get() = step == Step.CHECK || pendingQuick >= 0

    /** the message on its way is given up by the player (hold to talk's B, the bar emptied): nothing more is asked, typed or sent for it. The
     *  letters still on their way are the caller's to stop ([TapBridge.dropTyping]) */
    fun drop() {
        if (!sending) return
        step = Step.NONE; pendingQuick = -1; strayed(); tries = 0; quickOut = false
        lateBody = null; lateTarget = null; lateType = null
        body = ""; halfTyped = true; targetUnsure = true; into = ""
        heardT = null; heardType = null
        busyUntil = 0L; goingUntil = 0L
    }

    /** nothing is on its way, but what the add-on's buffers hold is nobody's any more, or unsure (a spoken line dropped or refused away from the
     *  room, a draft whose letters were stopped): the next text clears them first, the next whisper spells its person again */
    fun forget() {
        if (sending) return
        body = ""; halfTyped = true; targetUnsure = true; into = ""
        heardT = null; heardType = null; strayed()
        busyUntil = 0L; goingUntil = 0L
    }

    /**
     * the add-on this stream talked to is gone (a /reload, a logout, the game started again): a new one stands on Say with empty buffers, and
     * nothing heard before counts. A quick phrase went by the old one's last word ("on Whisper, to this person") and came out in Say
     */
    fun addonGone() {
        heardT = null; heardType = null; targetUnsure = true
        forget()                                        // (a message on its way keeps its words: its check finds the new add-on out)
    }

    /** the chat type (SAY .. WHISPER): one tap, no game action */
    fun setType(t: String): Boolean {
        val col = TYPES[t] ?: return false
        if (locked) { lateType = t.takeIf { it != type }; return true }
        if (t == type && heardType == t) return true
        type = t
        return go(listOf("chq" to col))
    }

    /** everything again: the add-on's buffers cleared and refilled from the mirror (after a reload, or a lost tap) */
    fun resync(): Boolean {
        val cells = ArrayList<Pair<String, Int>>()
        if (field) {
            cells.add("chq" to BODY); cells.add("chq" to CLEAR); cells.addAll(letters(body))
            into = "body"
            return go(cells)
        }
        cells.add("chq" to TGT); cells.add("chq" to CLEAR); cells.addAll(letters(target))
        cells.add("chq" to BODY); cells.add("chq" to CLEAR); cells.addAll(letters(body))
        cells.add("chq" to (TYPES[type] ?: 16))
        into = "body"; halfTyped = false; targetUnsure = false
        return go(cells)
    }

    /** the add-on's buffers as the last answer has them, against the mirror */
    fun matches(h: Heard? = heardT): Boolean = h != null && h.len == bytes(body) && h.h == hash(body) &&
        h.tlen == bytes(target) && h.th == hash(target) && h.ty == type

    /**
     * SEND the message: check first (15, answered at once), then the ONE game action (23). False when there is nothing to send or a
     * send is already on its way. The outcome comes as [Event.Sent] or [Event.Refused].
     */
    fun send(): Boolean {
        if (sending || body.isBlank()) return false
        tries = 0; checkAsks = 0; reasked = false; heardInSend = 0
        lastCheckMs = -1L; lastSendMs = -1L; lastRetypes = 0; lastQueuedMs = copyLeftMs(); checkStart = now()
        return check().also { settled() }
    }

    private fun check(): Boolean {
        step = Step.CHECK; stepAt = now()
        if (strays > 0 && now() < strayUntil) { checkHeld = true; return true }
        strays = 0
        return ask()
    }

    private fun askHeld() { if (checkHeld && step == Step.CHECK) { stepAt = now(); ask() }; checkHeld = false }

    private fun ask(): Boolean {
        checkHeld = false; checkAsks++
        if (!go(listOf("chq" to BODY))) { step = Step.NONE; refuse("The game is not ready", "not_ready", "check", checkStart); return false }
        into = "body"
        return true
    }

    /** a preset's own cell is out and not answered: only then is a refused chatq "send" that phrase's (a TYPE cell pressed while nobody holds the
     *  chat is answered the same way: Home then said "Not sent" for a message that had just gone out) */
    private var quickOut = false
    private var quickOutAt = 0L
    /** a phrase was handed over a moment ago: the letters in front of it (its person's name) must not be stopped any more, or it goes to a cut name */
    val phraseGoing: Boolean get() = quickOut && now() - quickOutAt < answerMs()

    /** 15s of a text given up ([drop], [forget]) that may still be answered: such an answer is no check's. The next check waits for them, not longer
     *  than [strayUntil] (they may have been stopped with the letters): judged on one, a text with a letter lost was sent as whole */
    private var strays = 0
    private var strayUntil = 0L
    private var checkHeld = false
    private fun strayed() {
        if (pendingBody > 0) { strays += pendingBody; strayUntil = now() + if (isStreaming()) 2_500L else 600L }
        pendingBody = 0; checkHeld = false
    }

    /**
     * a preset (0-11) on the current type; the type is confirmed by the add-on first. At once only when nothing of ours is still on its way: the
     * person just picked may still be spelt by the letters going out, or be dropped with them (the bar emptied meanwhile), and the phrase went to
     * whoever was spelt there before. Else the add-on is asked what it holds (15): the phrase goes only on an answer with this very type and, for a
     * whisper, this very person - a tab opened just before has an answer of its own on the way, and on that the phrase went to "Anna" for Annabelle
     */
    fun quick(k: Int): Boolean {
        if (k !in ChatLinks.PRESETS.indices || sending) return false
        if (heardType == type && copyLeftMs() == 0L && !goingOut() && (type != "WHISPER" || !targetUnsure && heardT?.let { named(it) } == true))
            return phrase(k)
        pendingQuick = k; quickAt = now(); quickTries = 0; lastRetypes = 0; checkAsks = 0; heardInSend = 0   // a quick refusal's facts are its own, not the last send's (issue 714 review: its answer count too)
        return askQuick()
    }

    private var quickTries = 0
    private fun askQuick(): Boolean {
        if (targetUnsure) typeTarget(target)
        into = "body"
        return go(listOf("chq" to (TYPES[type] ?: 16), "chq" to BODY))
    }
    /** the add-on stands on this very type and, for a whisper, this very person */
    private fun fits(h: Heard) = h.ty == type && (type != "WHISPER" || named(h))

    private fun phrase(k: Int): Boolean = go(listOf("chq" to k)).also { if (it) { quickOut = true; quickOutAt = now(); onEvent(Event.QuickSent(k)) } }

    /** the answer has this very person in the add-on's second buffer */
    private fun named(h: Heard) = h.tlen == bytes(target) && h.th == hash(target)

    /** an answer from the add-on (the view parses the JSON) */
    fun heard(h: Heard) { hear(h); settled() }

    private fun hear(h: Heard) {
        if (h.op == "bounce") return       // issue 716: a note, not an answer to any tap
        heardType = h.ty
        if (h.kind == "chatq") {
            if (h.op == "send") {
                val phrases = quickOut || pendingQuick >= 0
                quickOut = false
                if (!h.ok && phrases) { pendingQuick = -1; refuse(h.why ?: "The game refused it", "game_refused", "quick", quickAt) }
            }
            return
        }
        // refused (nobody held the chat: a fight's room before its ENTER): the person's name may have been among it - spelt again before the next
        // whisper; a quick phrase went to whoever stood there from the spoken line before
        if (!h.ok && h.op != "send") targetUnsure = true
        heardT = h
        lastHeard = h; lastHeardAt = now(); lastHeardBytes = bytes(body); if (step != Step.NONE) heardInSend++   // issue 714: logging only
        // everything handed over has gone out and the add-on holds exactly this: that is the answer, whatever 15 it belongs to (a 15 stopped with
        // its letters never comes back: counted as still owed, the real answer was thrown away for it)
        val out = copyLeftMs() == 0L && !goingOut()
        if (h.op == "body" && h.ok && out && (step == Step.CHECK && !checkHeld && matches(h) || pendingQuick >= 0 && fits(h))) { strays = 0; pendingBody = 1 }
        if (h.op == "body" && strays > 0) {
            if (now() < strayUntil) { if (--strays == 0) askHeld(); return }
            strays = 0
        }
        if (h.op == "body") pendingBody = maxOf(0, pendingBody - 1)
        if (h.op == "body" && pendingQuick >= 0) {
            if (h.ok && fits(h)) { val k = pendingQuick; pendingQuick = -1; phrase(k) }
            else if (h.ok) {
                // a letter of the name was lost: spelt again, twice at most (it never went, however often Send was pressed)
                if (out && pendingBody == 0 && quickTries < 2) { quickTries++; quickAt = now(); targetUnsure = type == "WHISPER"; askQuick() }
            } else { pendingQuick = -1; refuse(h.why ?: "The game refused it", "game_refused", "quick", quickAt) }
            return
        }
        // the top screen not as asked (a lost tap, the add-on's own hide): asked again, not more often than every 2 s
        if (!field && h.top != null && h.top != top && now() - topAt > TOP_RETRY_MS) {
            topAt = now()
            go(listOf(if (top) TOP_ON else TOP_OFF))
        }
        when {
            step == Step.CHECK && h.op == "body" && pendingBody > 0 -> {}       // an earlier 15's answer: the check's is still coming
            // chat33 (#183): the check itself REFUSED (the chat does not hold the controller; with no capture at all "Interact add-on
            // not running"): the add-on's own reason at once, never two more full re-types ending in "did not get all the letters"
            step == Step.CHECK && h.op == "body" && !h.ok -> {
                step = Step.NONE
                refuse(h.why ?: "The game refused it", "check_refused", "check", checkStart)
            }
            step == Step.CHECK && h.op == "body" -> {
                if (matches(h)) {
                    // chat32: a /command runs from the add-on's command cell (as the game's chat box would run it), never Send
                    val command = !field && body.startsWith("/")
                    if (command && !h.cmd) { step = Step.NONE; refuse("Commands can't be sent during a fight", "command_fight", "check", checkStart); return }
                    step = Step.SEND; stepAt = now(); lastCheckMs = stepAt - checkStart
                    if (!go(listOf(if (command) "chcmd" to 0 else "chq" to SEND))) { step = Step.NONE; refuse("The game is not ready", "not_ready", "send", checkStart) }
                } else if (++tries > 2) {
                    step = Step.NONE
                    refuse(if (field) LETTERS_LOST_FIELD else LETTERS_LOST, "letters_lost", "check", checkStart)
                } else {
                    lastRetypes++
                    resync(); check()
                }
            }
            step == Step.SEND && h.op == "send" -> {
                step = Step.NONE
                lastSendMs = now() - stepAt
                if (h.ok) {
                    // words written behind it while it went: those alone are the next message (ChatView.sent makes the same cut). The whole bar was
                    // typed here first, the message a second time: 37 s for 200 letters on a stream, the controller held as long
                    val was = body
                    lateBody = lateBody?.let { if (it.startsWith(was)) it.substring(was.length).trim() else it }
                    body = ""
                    onEvent(Event.Sent)
                } else refuse(h.why ?: "The game refused it", "game_refused", "send", checkStart)
            }
        }
    }

    /** the view's clock tick: a check or send nobody answered is given up, the text kept */
    fun tick() { giveUp(); settled() }

    private fun giveUp() {
        val t = now()
        if (checkHeld && t >= strayUntil) { strays = 0; askHeld() }
        val wait = answerMs()
        // issue 738 (2026-12-21): the wait starts once the taps have gone out. A long message takes up to a minute on a stream; typed again after
        // a lost letter it outlasted the wait, and the first Send ended in "Not sent" while its letters were still landing
        if (goingAt > t) goingAt = 0L                          // (the clock was set back: every later wait would last until it had caught up)
        // (the 1690 review: on the device too. A spoken line sent straight away is typed at 0.17 s a letter, so from about 30 letters on the 4 s were over
        // before its check had even been tapped: "No answer from the game", and pressed again it could be said twice)
        if (t < goingUntil && goingOut()) goingAt = t
        if (step != Step.NONE && t - maxOf(stepAt, goingAt) > wait) {
            val was = step
            pendingBody = 0             // whatever was lost stays lost: the next send starts counting afresh
            // issue 708: while streaming, a check nobody answered is asked ONCE more (a check is no game action; a Send never is)
            if (was == Step.CHECK && isStreaming() && !reasked) { reasked = true; check() }
            else {
                step = Step.NONE
                refuse(noAnswer(), "no_answer", if (was == Step.CHECK) "check" else "send", checkStart)
            }
        }
        if (pendingQuick >= 0 && t - maxOf(quickAt, goingAt) > wait) {
            pendingQuick = -1; targetUnsure = true
            refuse(noAnswer(), "no_answer", "quick", quickAt)
        }
    }

    /** a new add-on (a /reload, the game restarted): its buffers are empty, so the mirror is sent again */
    /**
     * A field opened in the add-on with [text] already in it (Chat.lua's open copies the owner's value): the mirror starts there, so
     * the next [setBody] sends only what the player changes. Any answer heard before is stale.
     */
    fun startField(text: String) {
        body = clean(text, maxLen); target = ""; into = "body"
        heardT = null; pendingBody = 0; strays = 0; checkHeld = false; step = Step.NONE; tries = 0; pendingQuick = -1; quickOut = false
        lateBody = null; lateTarget = null; lateType = null; halfTyped = false; targetUnsure = false
    }

    fun addonRestarted() {
        heardT = null; heardType = null; pendingBody = 0; strays = 0; halfTyped = false; targetUnsure = false
        val b = body; val t = target
        body = ""; target = ""
        if (t.isNotEmpty()) typeTarget(t)              // (the locked message too: it is what this add-on has to hold)
        typeBody(b)
    }
}

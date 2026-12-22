package com.jrees.wowcompanion

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * "SEND REPORT" WITHOUT LEAVING THE GAME (board f-problem-report; the user's pick "In-game upload via my own receiver"): the report,
 * already redacted on the device, POSTed to the project's own receiver (tools/report-worker, a Cloudflare Worker that opens the GitHub
 * issue with a token only it holds). Nothing secret is in the APK: [key] only keeps casual traffic out of the receiver.
 * [endpoint] empty (a build without dsfReportEndpoint) = the earlier behaviour: save, then the pre-filled issue in the browser.
 * Only ever called for the player's own Send press, or their Record 5 minutes ending by itself.
 */
object ReportUpload {
    /** the receiver's /report address, from the build (dsfReportEndpoint); "" = no upload */
    @Volatile var endpoint: String = runCatching { BuildConfig.REPORT_ENDPOINT }.getOrDefault("")
    @Volatile var key: String = runCatching { BuildConfig.REPORT_KEY }.getOrDefault("")

    val enabled: Boolean get() = endpoint.startsWith("https://")

    // the receiver's limits (tools/report-worker/src/worker.js LIMITS), kept with a margin
    const val MAX_WORDS = 2_000
    const val MAX_REPORT = 58_000
    const val MAX_LOGS = 140_000
    /** the start-up diagnostics ([StartupDiag.MAX] and a margin; the receiver's LIMITS.maxDiag) */
    const val MAX_DIAG = 42_000

    data class Sent(val number: Int, val url: String)

    /** the request's JSON: the versions, the device, the words, report.txt and logs.txt (the NEWEST lines kept when it is too long) */
    fun request(report: ProblemReport.Report, words: String, facts: ProblemReport.Facts, recorded: Boolean,
                names: Collection<String> = Redact.names()): String {
        fun file(name: String) = report.files.firstOrNull { it.first == name }?.second ?: ""
        // DXVK's log goes LAST into the logs field (the trims below and the receiver keep the NEWEST end, so it survives them: it is the
        // one a load crash needs; b-dxvk-load-crash), after the newest of our own lines
        val dxvk = file("dxvk.txt").let { if (it.isBlank()) "" else "\n\n===== dxvk.txt =====\n" + it.takeLast(40_000) }
        var logs = file("logs.txt").let { if (it.length > MAX_LOGS - dxvk.length) "[older lines cut]\n" + it.takeLast(MAX_LOGS - dxvk.length) else it }
            .let { it + dxvk }
        // the crash records, ours (DS Forever's) and the game's heads, at the very END: the trims keep the newest end (issue #9)
        // an ANR's main thread first (LogSieve.traceFirst: #153 #177 #191 were cut inside the runtime's stats before it)
        // a record's own memory part (CrashLogs.memoryPart: the killed run's mem.log lines) is kept apart from the record's cut
        val records = report.files.filter { it.first.startsWith("crashes/") || it.first.startsWith("game-crashes/") }
        val crashText = records
            .joinToString("") { (n, t) -> "\n\n===== $n =====\n" + LogSieve.traceFirst(splitMemory(t).first).take(15_000) }.takeLast(30_000)
        // the memory watch's lines before them: the 1.0.25 / 1.0.26 low-memory reports (#187 #188) carried 1 - 4 WCMEM lines of the
        // killed run (the logcat ring had dropped the rest); memory.txt was in the saved zip only. The newest record's own memory part
        // when it has one (the review: #164 #167 #171 #182 were made 8 min - 4 h after the restart, so mem.log's newest lines were the
        // new run's), else mem.log's newest lines
        val mem = records.firstNotNullOfOrNull { (n, t) -> splitMemory(t).second?.let { n to it } }
            ?.let { (n, m) -> memoryBlock("before the end, from ${n.substringAfterLast('/')}", m) }
            ?: memoryTail(file("memory.txt"))
        logs = logs.takeLast(MAX_LOGS - crashText.length - mem.length) + mem + crashText
        val head = file("report.txt").let { if (it.length > MAX_REPORT) it.take(MAX_REPORT) + "\n[cut]" else it }
        val diag = file("diagnostics.txt").let { if (it.length > MAX_DIAG) it.take(MAX_DIAG - 8) + "\n[cut]" else it }
        fun json() = JSONObject()
            .put("version", facts.app)
            .put("addons", facts.addons.take(40))
            .put("device", facts.device.take(120))
            .put("words", Redact.text(words.trim(), names).take(MAX_WORDS))       // the same names as the report's own pass
            .put("report", head)
            .put("diag", diag)
            .put("logs", logs)
            .put("recorded", recorded)
            .toString()
        // JSON's escapes (every newline, every quote) grow the text: the oldest log lines go until it fits the receiver's 200 KB
        var out = json()
        while (out.length > MAX_REQUEST && logs.length > 1_000) {
            logs = "[older lines cut]\n" + logs.takeLast((logs.length * 4) / 5)
            out = json()
        }
        return out
    }

    /** the memory watch's last [MEM_LINES] lines (6 minutes at 5 s), "" = none; at most [MEM_MAX] characters, the newest kept */
    const val MEM_LINES = 72
    const val MEM_MAX = 30_000
    fun memoryTail(memory: String): String = memoryBlock("the newest", memory)

    private fun memoryBlock(what: String, memory: String): String {
        // issue 56 (the 1690 review): a storm of lost tops writes four "keep top" lines a loss - eighteen of them left not one memory sample here:
        // on their own count, as in a killed run's record ([MemWatch.withEvents])
        val (tops, rest) = memory.lineSequence().filter { it.isNotBlank() }.withIndex().partition { (_, l) -> l.length > 15 && MemWatch.isKeepTop(l.substring(15)) }
        val top = tops.takeLast(MemWatch.RECORD_TOPS)
        val ls = (rest.takeLast(MEM_LINES - top.size) + top).sortedBy { it.index }.map { it.value }
        if (ls.isEmpty()) return ""
        return "\n\n===== memory.txt ($what: ${ls.size} lines) =====\n" + ls.joinToString("\n").takeLast(MEM_MAX)
    }

    /** where a crash record's memory part starts (CrashLogs.memoryPart writes it last) */
    const val MEMORY_MARK = "---------- Memory before the end (mem.log) ----------"

    /** a record without its memory part, and that part (null = none); the part runs to the next "----------" heading (the trace) */
    fun splitMemory(record: String): Pair<String, String?> {
        val i = record.indexOf(MEMORY_MARK)
        if (i < 0) return record to null
        val from = i + MEMORY_MARK.length
        val end = record.indexOf("\n----------", from).let { if (it < 0) record.length else it }
        val before = record.substring(0, i).trimEnd('\n', ' ')
        val after = record.substring(end).trimStart('\n')
        return (before + "\n" + if (after.isEmpty()) "" else "\n" + after) to record.substring(from, end).trim()
    }

    /** under the receiver's 200 000 (tools/report-worker LIMITS.maxBytes) */
    const val MAX_REQUEST = 190_000

    /** the receiver's answer: the issue, or the reason it gave */
    fun parse(status: Int, body: String): Result<Sent> = runCatching {
        val o = runCatching { JSONObject(body) }.getOrNull()
        if (status in 200..299 && o != null && o.optInt("number", 0) > 0) Sent(o.getInt("number"), o.optString("url"))
        else error(o?.optString("error")?.ifEmpty { null } ?: "the receiver answered $status")
    }

    /** POSTs [json] (off the main thread); the issue, or why not in the player's words */
    fun send(json: String): Result<Sent> {
        if (!enabled) return Result.failure(IllegalStateException("no receiver in this build"))
        return runCatching {
            val c = URL(endpoint).openConnection() as HttpURLConnection
            try {
                c.requestMethod = "POST"; c.doOutput = true
                c.connectTimeout = 15_000; c.readTimeout = 30_000
                c.setRequestProperty("Content-Type", "application/json")
                if (key.isNotEmpty()) c.setRequestProperty("X-DSF-Key", key)
                c.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                val status = c.responseCode
                val body = (if (status in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
                parse(status, body).getOrThrow()
            } finally { c.disconnect() }
        }.recoverCatching { e ->
            throw IllegalStateException(when (e) {
                is java.net.UnknownHostException -> "no internet connection"
                is java.net.SocketTimeoutException -> "the receiver did not answer"
                else -> e.message ?: e.javaClass.simpleName
            })
        }
    }
}

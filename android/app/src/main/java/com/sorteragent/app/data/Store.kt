package com.sorteragent.app.data

import android.content.Context
import com.sorteragent.app.core.Classifier
import com.sorteragent.app.core.ReportEntry
import com.sorteragent.app.core.RunRecord
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Small JSON files in private app storage: processed index, report rows, run records, WhatsApp holding manifest. */
class Store(private val ctx: Context) {
    private val dir get() = ctx.filesDir
    private val processedF get() = File(dir, "processed.json")
    private val entriesF get() = File(dir, "entries.json")
    private val heldF get() = File(dir, "held.json")
    private fun runsF(day: String) = File(dir, "runs-$day.json")
    private fun dupF(day: String) = File(dir, "dups-$day.json")
    private val historyF get() = File(dir, "history.json")

    /** One finished run as shown in the summary notification; kept so it can be read later. */
    data class HistoryEntry(val timeMs: Long, val title: String, val text: String)

    /** Newest first. */
    @Synchronized fun history(): List<HistoryEntry> = arr(historyF).let { a -> (0 until a.length()).mapNotNull { i ->
        try { a.getJSONObject(i).let { HistoryEntry(it.getLong("t"), it.getString("h"), it.getString("x")) } } catch (e: Exception) { null } } }

    @Synchronized fun addHistory(title: String, text: String) {
        val l = (listOf(HistoryEntry(System.currentTimeMillis(), title, text)) + history()).take(300)
        atomicWrite(historyF, JSONArray(l.map { JSONObject().put("t", it.timeMs).put("h", it.title).put("x", it.text) }).toString())
    }

    @Synchronized fun clearHistory() { historyF.delete() }

    /** Statement-style log: one line per operation. */
    data class LogEntry(val timeMs: Long, val op: String, val sorted: Int, val unsorted: Int, val cleaned: Int, val freed: Long, val note: String)
    private val ledgerF get() = File(dir, "ledger.json")
    @Synchronized fun ledger(): List<LogEntry> = arr(ledgerF).let { a -> (0 until a.length()).mapNotNull { i -> try { a.getJSONObject(i).let {
        LogEntry(it.getLong("t"), it.getString("op"), it.optInt("s"), it.optInt("u"), it.optInt("c"), it.optLong("f"), it.optString("n")) } } catch (e: Exception) { null } } }
    @Synchronized fun addLedger(op: String, sorted: Int = 0, unsorted: Int = 0, cleaned: Int = 0, freed: Long = 0, note: String = "") {
        val l = (ledger() + LogEntry(System.currentTimeMillis(), op, sorted, unsorted, cleaned, freed, note)).takeLast(1000)
        atomicWrite(ledgerF, JSONArray(l.map { JSONObject().put("t", it.timeMs).put("op", it.op).put("s", it.sorted).put("u", it.unsorted)
            .put("c", it.cleaned).put("f", it.freed).put("n", it.note) }).toString())
    }

    @Synchronized private fun atomicWrite(f: File, s: String) {
        val tmp = File(f.parentFile, f.name + ".tmp"); tmp.writeText(s); if (!tmp.renameTo(f)) { f.writeText(s); tmp.delete() }
    }
    private fun arr(f: File): JSONArray = try { JSONArray(f.readText()) } catch (e: Exception) { JSONArray() }
    private fun strings(f: File) = arr(f).let { a -> (0 until a.length()).map { a.getString(it) } }

    fun defaultKeywords(): String = ctx.assets.open("default_keywords.json").bufferedReader().use { it.readText() }
    fun classifier(): Classifier = Classifier.fromJson(defaultKeywords())

    fun processed(): MutableSet<String> = strings(processedF).toMutableSet()
    fun saveProcessed(s: Set<String>) = atomicWrite(processedF, JSONArray(s.toList().takeLast(60000)).toString())

    fun entries(): MutableList<ReportEntry> = arr(entriesF).let { a -> (0 until a.length()).mapNotNullTo(ArrayList()) { try { ReportEntry.fromJson(a.getJSONObject(it)) } catch (e: Exception) { null } } }
    fun saveEntries(l: List<ReportEntry>) = atomicWrite(entriesF, JSONArray(l.map { it.toJson() }).toString())

    fun runs(day: String): MutableList<RunRecord> = arr(runsF(day)).let { a -> (0 until a.length()).mapNotNullTo(ArrayList()) { try { RunRecord.fromJson(a.getJSONObject(it)) } catch (e: Exception) { null } } }
    fun addRun(day: String, r: RunRecord) { val l = runs(day); l.add(r); atomicWrite(runsF(day), JSONArray(l.map { it.toJson() }).toString()) }

    fun dupLines(day: String): List<String> = strings(dupF(day))
    fun addDupLines(day: String, lines: List<String>) { if (lines.isNotEmpty()) atomicWrite(dupF(day), JSONArray(dupLines(day) + lines).toString()) }

    data class Held(val original: String, val held: String, val kept: String, val size: Long, val day: String)
    fun held(): MutableList<Held> = arr(heldF).let { a -> (0 until a.length()).mapTo(ArrayList()) { a.getJSONObject(it).let { o ->
        Held(o.getString("o"), o.getString("h"), o.getString("k"), o.getLong("s"), o.getString("d")) } } }
    fun saveHeld(l: List<Held>) = atomicWrite(heldF, JSONArray(l.map { JSONObject().put("o", it.original).put("h", it.held).put("k", it.kept).put("s", it.size).put("d", it.day) }).toString())
}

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

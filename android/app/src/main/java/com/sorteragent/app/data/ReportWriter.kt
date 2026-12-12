package com.sorteragent.app.data

import android.content.Context
import com.sorteragent.app.core.Locations
import com.sorteragent.app.core.Reports
import java.io.File
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Writes Documents/Sorter Report/: Sorting Report.xlsx, Daily Logs/Sorter Log <day>.docx and WHERE ARE MY FILES.txt.
 * Each file is written independently (temp file + rename), so one failure never blocks the others,
 * and it is called in a finally block after every run, even when sorting, Gemini or WhatsApp failed.
 */
class ReportWriter(private val ctx: Context) {
    private val store = Store(ctx)
    private val prefs = Prefs(ctx)
    val loc = Locations(FileOps.root.absolutePath)

    companion object { fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    private fun atomic(path: String, write: (OutputStream) -> Unit) {
        val f = File(path); f.parentFile?.mkdirs()
        val tmp = File(f.parentFile, ".${f.name}.tmp")
        tmp.outputStream().use(write)
        if (f.exists()) f.delete()
        if (!tmp.renameTo(f)) { tmp.copyTo(f, true); tmp.delete() }
        FileOps.scan(ctx, f)
    }

    /** Returns problems encountered (empty = all three written). */
    fun writeAll(day: String = today()): List<String> {
        val problems = ArrayList<String>()
        val agent = Identity.agentName(ctx)
        val folders = prefs.allSourceFolders()
        val entries = try { store.entries() } catch (e: Exception) { problems.add("Could not read stored rows: ${e.message}"); mutableListOf() }
        try { atomic(loc.xlsx) { Reports.writeSortingXlsx(entries, agent, loc, folders, it) } }
        catch (e: Exception) { problems.add("Sorting Report.xlsx not written: ${e.message}") }
        try {
            val dayEntries = entries.filter { it.runDay == day }
            atomic(loc.dailyLog(day)) { Reports.writeDailyLog(day, store.runs(day), dayEntries, store.dupLines(day), agent, loc, folders, it) }
        } catch (e: Exception) { problems.add("Daily log not written: ${e.message}") }
        try { atomic(loc.whereFile) { it.write(loc.guideText(agent, folders).toByteArray()) } }
        catch (e: Exception) { problems.add("Guide not written: ${e.message}") }
        return problems
    }
}

package com.sorteragent.app.core

import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Where everything lives. Same layout on Android (/sdcard) and Linux (~). */
class Locations(val root: String) {
    val reportDir get() = "$root/Documents/Sorter Report"
    val xlsx get() = "$reportDir/Sorting Report.xlsx"
    val logDir get() = "$reportDir/Daily Logs"
    fun dailyLog(day: String) = "$logDir/Sorter Log $day.docx"
    val whereFile get() = "$reportDir/WHERE ARE MY FILES.txt"
    val holdRoot get() = "$root/Sorter Holding/WhatsApp duplicates"
    fun sortedDir(sourceFolder: String, category: String) = "$root/${sourceFolder.trim('/')}/sorted/$category"
    fun rel(p: String) = p.removePrefix(root).trimStart('/')

    fun guide(sourceFolders: List<String>): List<Pair<String, String>> = listOf(
        "Sorted screenshots / photos" to sourceFolders.joinToString("\n") { "${it.trim('/')}/sorted/<Topic>/" },
        "Items waiting for a decision" to sourceFolders.joinToString("\n") { "${it.trim('/')}/sorted/Unclear/" },
        "Sorting report (Excel)" to rel(xlsx),
        "Daily activity logs (Word)" to "${rel(logDir)}/Sorter Log <yyyy-MM-dd>.docx",
        "WhatsApp duplicates waiting for your approval" to "${rel(holdRoot)}/<date>/  (deleted only after you approve the list)",
        "This guide" to rel(whereFile),
    )

    fun guideText(agent: String, sourceFolders: List<String>): String = buildString {
        appendLine("$agent: where your files are")
        appendLine("(paths are inside ${if (root.startsWith("/storage") || root.startsWith("/sdcard")) "the phone's internal storage" else root})")
        appendLine()
        guide(sourceFolders).forEach { (k, v) -> appendLine("$k:"); v.lines().forEach { appendLine("  $it") }; appendLine() }
        appendLine("Photos of people stay where they were. Private and banking folders are never opened.")
        appendLine("Nothing is deleted without your approval. Copy mode keeps every original in place.")
    }
}

object Reports {
    val SORT_COLUMNS = listOf(
        "#", "Date & time", "Phone location (original)", "Sorted to", "Source folder", "Source app",
        "Channel / page name", "Link (if visible)", "Topic", "Category", "Content summary", "Keywords",
        "Images in row", "Files", "Read by", "Sort day",
    )
    private val SORT_WIDTHS = listOf(5.0, 17.0, 42.0, 42.0, 18.0, 14.0, 20.0, 30.0, 36.0, 18.0, 50.0, 30.0, 8.0, 40.0, 16.0, 11.0)

    private fun dt() = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    private fun tm() = SimpleDateFormat("HH:mm", Locale.US)

    data class Profile(val categoryCounts: List<Pair<String, Int>>, val topKeywords: List<Pair<String, Int>>,
                       val sourceCounts: List<Pair<String, Int>>, val totalShots: Int, val status: List<String>)

    fun profile(entries: List<ReportEntry>): Profile {
        val cat = HashMap<String, Int>(); val kw = HashMap<String, Int>(); val src = HashMap<String, Int>(); var total = 0
        for (e in entries) {
            val n = e.items.size; total += n
            cat[e.category] = (cat[e.category] ?: 0) + n
            src[e.source] = (src[e.source] ?: 0) + n
            if (e.category != "Finance") e.keywords.forEach { kw[it] = (kw[it] ?: 0) + 1 }
        }
        fun top(m: Map<String, Int>, k: Int) = m.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key }).take(k).map { it.key to it.value }
        val cats = top(cat, 30)
        val interest = cats.filter { it.first !in setOf("Other", "Social_Chat", "Finance", Pass1.UNCLEAR) }
        val status = interest.take(3).mapIndexed { i, (c, n) ->
            val pct = if (total == 0) 0 else n * 100 / total
            val level = when { i == 0 && pct >= 25 -> "Strong"; pct >= 10 -> "Regular"; else -> "Occasional" }
            "$level interest: ${c.replace('_', ' ')} ($n images, $pct%)"
        }.ifEmpty { listOf("Not enough content yet to estimate interests.") }
        return Profile(cats, top(kw, 20), top(src, 12), total, status)
    }

    /** One sheet row per entry; a run of sequential screenshots from one video/post is ONE row. */
    fun row(i: Int, e: ReportEntry, loc: Locations): List<Any?> {
        val d = dt(); val first = e.items.first(); val last = e.items.last()
        val time = if (e.isGroup) "${d.format(Date(first.timeMs))} → ${tm().format(Date(last.timeMs))}" else d.format(Date(first.timeMs))
        val orig = if (e.isGroup) loc.rel(first.originalPath).substringBeforeLast('/') + "/  (${e.items.size} files)" else loc.rel(first.originalPath)
        val sortedTo = if (first.path == first.originalPath) "(left in place)" else
            if (e.isGroup) loc.rel(first.path).substringBeforeLast('/') + "/" else loc.rel(first.path)
        val summary = e.summary ?: if (e.category == "Finance") "Finance-related (details withheld)" else e.keywords.take(6).joinToString(", ").ifEmpty { null }
        val readBy = e.items.map { it.readBy }.distinct().joinToString(" + ")
        return listOf(i, time, orig, sortedTo, first.sourceFolder, e.source, e.channel ?: "", e.link ?: "", e.topic,
            if (e.category == Pass1.UNCLEAR) "Unclear (waiting)" else e.category.replace('_', ' '),
            summary ?: "", e.keywords.joinToString(", "), e.items.size, e.items.joinToString("\n") { it.fileName }, readBy, e.runDay)
    }

    fun writeSortingXlsx(entries: List<ReportEntry>, agent: String, loc: Locations, sourceFolders: List<String>, out: OutputStream) {
        val x = XlsxWriter(agent)
        val ordered = entries.sortedWith(compareByDescending<ReportEntry> { it.runDay }.thenBy { it.items.first().timeMs })
        val main = x.sheet("Sorting Report", SORT_COLUMNS, SORT_WIDTHS)
        ordered.forEachIndexed { i, e -> main.rows.add(row(i + 1, e, loc)) }

        val unclear = x.sheet("Unclear queue", listOf("#", "Date & time", "Phone location (original)", "Waiting in", "Source app", "Offline guess", "Why unclear"),
            listOf(5.0, 17.0, 45.0, 45.0, 14.0, 36.0, 40.0))
        var n = 0
        ordered.flatMap { it.items }.filter { it.unclear }.forEach { s ->
            unclear.row(++n, dt().format(Date(s.timeMs)), loc.rel(s.originalPath), loc.rel(s.path), s.source, s.topic,
                "Offline reading was not confident. Pass 2 (Gemini) can clarify it if you add a key and allow it; otherwise sort it by hand.")
        }

        val p = profile(entries)
        val sum = x.sheet("Summary", listOf("Item", "Value"), listOf(34.0, 70.0))
        sum.row("Generated by", agent)
        sum.row("Last updated", dt().format(Date()))
        sum.row("Report rows", ordered.size)
        sum.row("Images indexed", p.totalShots)
        sum.row("Still unclear", n)
        p.status.forEach { sum.row("Interest profile", it) }
        p.categoryCounts.forEach { (c, k) -> sum.row("Category: ${c.replace('_', ' ')}", k) }
        p.sourceCounts.forEach { (c, k) -> sum.row("Source: $c", k) }
        if (p.topKeywords.isNotEmpty()) sum.row("Top keywords", p.topKeywords.joinToString(", ") { "${it.first} (${it.second})" })

        val where = x.sheet("Where files are", listOf("What", "Where (inside internal storage)"), listOf(40.0, 80.0))
        loc.guide(sourceFolders).forEach { (k, v) -> where.row(k, v) }
        x.write(out, "Sorting Report")
    }

    /** The daily Word log: everything done that day across all runs. Text + simple tables, Roboto. */
    fun writeDailyLog(day: String, runs: List<RunRecord>, dayEntries: List<ReportEntry>, dupLines: List<String>,
                      agent: String, loc: Locations, sourceFolders: List<String>, out: OutputStream) {
        val d = DocxWriter(author = agent); val t = tm()
        d.title("Sorter Activity Log — $day")
        d.labeled("Generated by", agent)
        d.labeled("Last updated", dt().format(Date()))
        d.labeled("This file", loc.rel(loc.dailyLog(day)))

        fun sum(f: (RunRecord) -> Int) = runs.sumOf(f)
        val scanned = runs.flatMap { it.scannedByFolder.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
        val sorted = runs.flatMap { it.sortedByFolder.entries }.groupBy({ it.key }, { it.value }).mapValues { it.value.sum() }
        val errors = runs.flatMap { it.errors }
        d.h1("Today at a glance")
        val modes = runs.map { it.mode }.filter { it == "Copy" || it == "Move" }.distinct()
        d.bullet("Runs today: ${runs.size}" + if (modes.isNotEmpty()) " (sorting mode: ${modes.joinToString("/")})" else "")
        d.bullet("Images scanned: ${scanned.values.sum()}")
        val firstSorted = runs.filter { it.mode == "Copy" || it.mode == "Move" }.sumOf { it.sortedByFolder.values.sum() }
        val verb = when (modes) { listOf("Copy") -> "copied"; listOf("Move") -> "moved"; else -> "copied/moved" }
        d.bullet("Files $verb into sorted folders (offline pass): $firstSorted")
        d.bullet("Left in place (photos of people / no readable content): ${sum { it.leftInPlace }}")
        d.bullet("Skipped without opening (private / banking / never-touch folders): ${sum { it.excludedSkipped }}")
        d.bullet("Put in the Unclear queue (pass 1): ${sum { it.unclearQueued }}")
        d.bullet("Clarified by Gemini (pass 2): ${sum { it.aiResolved }}")
        d.bullet("WhatsApp exact duplicates found: ${sum { it.duplicatesFound }}, moved to holding: ${sum { it.duplicatesHeld }} (${Duplicates.human(runs.sumOf { it.duplicateBytes })}), deleted after your approval: ${sum { it.duplicatesDeleted }}")
        d.bullet("Errors: ${errors.size}")

        d.h1("Runs")
        if (runs.isEmpty()) d.text("No runs recorded today.")
        else d.table(listOf("Started", "Finished", "Trigger", "Mode", "Scanned", "Sorted", "Unclear", "Gemini", "Errors"),
            runs.map { r -> listOf(t.format(Date(r.startedMs)), t.format(Date(r.finishedMs)), r.trigger, r.mode, r.scannedByFolder.values.sum().toString(),
                r.sortedByFolder.values.sum().toString(), r.unclearQueued.toString(), r.aiResolved.toString(), r.errors.size.toString()) },
            listOf(800, 800, 1700, 800, 1000, 900, 1000, 900, 800))

        d.h1("What was scanned")
        if (scanned.isEmpty()) d.text("Nothing new to scan.")
        else d.table(listOf("Folder", "Images examined"), scanned.map { listOf(it.key, it.value.toString()) }, listOf(7000, 2600))

        d.h1("Where each output went")
        if (sorted.isEmpty()) d.text("No files were copied or moved today.")
        else d.table(listOf("Destination folder", "Files"), sorted.entries.sortedBy { it.key }.map { listOf(loc.rel(it.key), it.value.toString()) }, listOf(7600, 2000))

        val items = dayEntries.flatMap { e -> e.items.map { e to it } }.sortedBy { it.second.timeMs }
        d.h1("Files handled today (${items.size})")
        if (items.isEmpty()) d.text("None.")
        else {
            d.table(listOf("Time", "File", "From", "To", "Topic / category"),
                items.take(300).map { (e, s) -> listOf(t.format(Date(s.timeMs)), s.fileName, loc.rel(s.originalPath).substringBeforeLast('/'),
                    if (s.path == s.originalPath) "(left in place)" else loc.rel(s.path).substringBeforeLast('/'),
                    "${e.topic} [${if (s.unclear) "Unclear" else s.category.replace('_', ' ')}]") },
                listOf(700, 2600, 2000, 2300, 2000))
            if (items.size > 300) d.text("…and ${items.size - 300} more. Every file is listed in ${loc.rel(loc.xlsx)}.", italic = true)
        }

        val unclear = items.filter { it.second.unclear }
        d.h1("Unclear queue")
        if (unclear.isEmpty()) d.text("Nothing is waiting.")
        else {
            d.text("${unclear.size} item(s) wait in the sorted/Unclear folders. Pass 2 (Gemini, optional) or you can decide them.")
            unclear.take(100).forEach { (_, s) -> d.bullet(loc.rel(s.path)) }
        }

        d.h1("WhatsApp duplicates")
        if (dupLines.isEmpty()) d.text("No WhatsApp duplicate work today (or the WhatsApp feature is off).")
        else dupLines.take(300).forEach { d.bullet(it) }

        d.h1("Errors")
        if (errors.isEmpty()) d.text("No errors.") else errors.forEach { d.bullet(it) }

        val notes = runs.flatMap { it.notes }.distinct()
        if (notes.isNotEmpty()) { d.h1("Notes"); notes.forEach { d.bullet(it) } }

        d.h1("Reports and files written")
        (runs.flatMap { it.outputs } + loc.xlsx + loc.dailyLog(day)).distinct().forEach { d.bullet(loc.rel(it)) }

        d.h1("Where to find everything")
        loc.guide(sourceFolders).forEach { (k, v) -> d.labeled(k, v.replace("\n", "; ")) }
        d.write(out, "Sorter Activity Log $day")
    }
}

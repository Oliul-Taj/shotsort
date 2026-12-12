package com.sorteragent.app.core

import java.util.Locale

/**
 * Groups sequential screenshots (same source + channel, taken within [gapMs] of each other, and
 * similar text or same named channel) into a single report entry with the channel/topic once.
 */
object Grouper {
    const val DEFAULT_GAP_MS = 3 * 60 * 1000L

    fun similar(a: ShotItem, b: ShotItem, gapMs: Long): Boolean {
        if (a.source != b.source) return false
        if (a.sourceFolder != b.sourceFolder || a.source == "Camera") return false
        if (a.unclear != b.unclear) return false
        if (kotlin.math.abs(b.timeMs - a.timeMs) > gapMs) return false
        // OCR may drop spaces ("Robotics BD" vs "RoboticsBD"), so compare letters and digits only.
        val na = norm(a.channel); val nb = norm(b.channel)
        val sameChannel = na.isNotEmpty() && na == nb
        if (na.isNotEmpty() && nb.isNotEmpty() && !sameChannel) return false
        val sim = TextUtil.jaccard(a.textSig, b.textSig)
        return sameChannel || sim >= 0.15 || (a.category == b.category && a.category != "Other" && sim >= 0.08)
    }

    fun group(items: List<ShotItem>, runDay: String, gapMs: Long = DEFAULT_GAP_MS): List<ReportEntry> {
        val sorted = items.sortedBy { it.timeMs }
        val runs = mutableListOf<MutableList<ShotItem>>()
        for (it in sorted) {
            val last = runs.lastOrNull()?.lastOrNull()
            if (last != null && similar(last, it, gapMs)) runs.last().add(it) else runs.add(mutableListOf(it))
        }
        return runs.map { toEntry(it, runDay) }
    }

    private fun toEntry(run: List<ShotItem>, runDay: String): ReportEntry {
        if (run.size == 1) {
            val s = run[0]
            return ReportEntry(runDay, s.source, s.channel, s.category, s.topic, s.keywords, run, s.summary)
        }
        val category = run.groupingBy { it.category }.eachCount().maxByOrNull { it.value }!!.key
        val channel = run.mapNotNull { it.channel }.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key
        val kwCounts = HashMap<String, Int>()
        run.forEach { s -> s.keywords.forEach { kwCounts[it] = (kwCounts[it] ?: 0) + 1 } }
        val keywords = kwCounts.entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(8).map { it.key }
        val topic = run.firstOrNull { it.topic != "(no clear topic)" }?.topic ?: keywords.take(3).joinToString(", ")
        val mins = (run.last().timeMs - run.first().timeMs) / 60000.0
        val aiSum = run.mapNotNull { it.summary }.distinct().take(3).joinToString(" ")
        val summary = "${run.size} sequential screenshots over ${"%.1f".format(Locale.US, mins)} min" +
            (if (keywords.isNotEmpty()) " covering: ${keywords.take(5).joinToString(", ")}" else "") + "." +
            (if (aiSum.isNotEmpty()) " $aiSum" else "")
        return ReportEntry(runDay, run[0].source, channel, category, topic, keywords, run, summary)
    }

    private fun norm(c: String?): String = c?.lowercase()?.filter { it.isLetterOrDigit() } ?: ""
}

package com.sorteragent.app.core

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pass-2 protocol (pure, testable): request body + response parsing for Gemini Flash-Lite.
 * Only used AFTER the offline pass, only for the Unclear queue, only with the user's own key and permission.
 * WhatsApp files, banking/private items and camera photos of people are never sent.
 */
object Gemini {
    const val DEFAULT_MODEL = "gemini-flash-lite-latest"
    const val DEFAULT_BASE = "https://generativelanguage.googleapis.com"
    fun endpoint(model: String, base: String = DEFAULT_BASE) = "${base.trimEnd('/')}/v1beta/models/${model.trim()}:generateContent"

    data class Result(val sourceApp: String?, val channel: String?, val link: String?, val category: String,
                      val topic: String, val summary: String?, val keywords: List<String>, val text: String?)

    fun prompt(categories: List<String>, ocrHint: String): String = """
You are helping sort a phone screenshot for a personal report. Read the image carefully and extract text precisely.
Reply with ONLY a JSON object with these keys:
"source_app" (app the screenshot was taken in, e.g. Instagram, Facebook, YouTube, LinkedIn, Chrome, or null),
"channel" (page / channel / account name if visible, else null),
"link" (URL if visible on screen, else null),
"category" (exactly one of: ${categories.joinToString(", ")}),
"topic" (short title, max 12 words),
"summary" (1-2 sentences describing the content),
"keywords" (up to 6 lowercase keywords),
"text" (the main readable text, precisely, max 600 characters).
Do not include account numbers, card numbers, phone numbers or passwords anywhere.
Offline OCR guess (may be wrong or empty): ${ocrHint.take(800)}
""".trim()

    fun requestBody(base64Jpeg: String, categories: List<String>, ocrHint: String): String = JSONObject()
        .put("contents", JSONArray().put(JSONObject().put("role", "user").put("parts", JSONArray()
            .put(JSONObject().put("text", prompt(categories, ocrHint)))
            .put(JSONObject().put("inline_data", JSONObject().put("mime_type", "image/jpeg").put("data", base64Jpeg))))))
        .put("generationConfig", JSONObject().put("temperature", 0.1).put("responseMimeType", "application/json").put("maxOutputTokens", 700))
        .toString()

    /** Parses the API response; returns null when unusable. Category is forced into the allowed list. */
    fun parse(responseJson: String, categories: List<String>): Result? = try {
        val text = JSONObject(responseJson).getJSONArray("candidates").getJSONObject(0)
            .getJSONObject("content").getJSONArray("parts").getJSONObject(0).getString("text")
        val raw = text.trim().removePrefix("```json").removePrefix("```").removeSuffix("```").trim()
        val o = JSONObject(raw.substring(raw.indexOf('{'), raw.lastIndexOf('}') + 1))
        fun s(k: String) = if (o.has(k) && !o.isNull(k)) o.optString(k).trim().takeIf { it.isNotEmpty() && it.lowercase() != "null" } else null
        val cat0 = s("category") ?: "Other"
        val cat = categories.firstOrNull { it.equals(cat0, true) || it.replace('_', ' ').equals(cat0, true) } ?: "Other"
        val kws = o.optJSONArray("keywords")?.let { a -> (0 until a.length()).map { a.optString(it).lowercase().trim() } }
            ?.filter { it.isNotEmpty() }?.map { TextUtil.maskNumbers(it) }?.take(6) ?: emptyList()
        Result(s("source_app"), s("channel")?.let(TextUtil::maskNumbers), s("link"), cat,
            TextUtil.maskNumbers(s("topic") ?: "(no clear topic)"), s("summary")?.let(TextUtil::maskNumbers), kws,
            s("text")?.let(TextUtil::maskNumbers))
    } catch (e: Exception) { null }

    /** Applies a Gemini result to an Unclear item (pass 2). The row keeps its identity; only fields change. */
    fun apply(item: ShotItem, r: Result, newPath: String): ShotItem = item.copy(
        path = newPath,
        source = if (item.source == "Unknown source" || item.source == "Browser") r.sourceApp ?: item.source else item.source,
        channel = item.channel ?: r.channel, link = item.link ?: r.link, category = r.category, topic = r.topic,
        keywords = if (r.keywords.isNotEmpty()) r.keywords else item.keywords, summary = r.summary,
        readBy = "Gemini Flash-Lite (pass 2)", unclear = false,
    )
}

/** WhatsApp duplicate planning: exact content duplicates only (same size + SHA-256), newest copy kept. */
object Duplicates {
    data class FileInfo(val path: String, val size: Long, val mtime: Long, val hash: String)
    data class Group(val hash: String, val keep: FileInfo, val older: List<FileInfo>) { val bytes get() = older.sumOf { it.size } }

    fun plan(files: List<FileInfo>): List<Group> = files.filter { it.size > 0 }.groupBy { it.size to it.hash }.values
        .filter { it.size > 1 }
        .map { g ->
            val sorted = g.sortedWith(compareByDescending<FileInfo> { it.mtime }.thenBy { it.path.length }.thenBy { it.path })
            Group(sorted[0].hash, sorted[0], sorted.drop(1))
        }.sortedByDescending { it.bytes }

    /** Where a held file goes: holdRoot/<date>/<path relative to storage root>, so it can be restored exactly. */
    fun holdPath(holdRoot: String, day: String, root: String, original: String): String =
        holdRoot.trimEnd('/') + "/" + day + "/" + original.removePrefix(root).trimStart('/')

    fun human(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
        bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
        else -> "$bytes B"
    }
}

/** Pass 2 updates EXISTING report rows in place (same row count, same order); it never adds duplicates. */
object Pass2Merge {
    fun merge(entries: List<ReportEntry>, updated: Map<String, ShotItem>): List<ReportEntry> = entries.map { e ->
        if (e.items.none { it.originalPath in updated }) return@map e
        val items = e.items.map { updated[it.originalPath] ?: it }
        val resolved = items.filter { !it.unclear }
        if (resolved.isEmpty()) return@map e.copy(items = items)
        val lead = resolved.first()
        val cat = resolved.groupingBy { it.category }.eachCount().maxByOrNull { it.value }!!.key
        val kws = resolved.flatMap { it.keywords }.distinct().take(8)
        val summary = if (items.size > 1) {
            "${items.size} sequential screenshots. " + resolved.mapNotNull { it.summary }.distinct().take(3).joinToString(" ")
        } else lead.summary
        e.copy(source = lead.source, channel = lead.channel ?: e.channel, category = if (items.any { it.unclear }) Pass1.UNCLEAR else cat,
            topic = lead.topic, keywords = kws.ifEmpty { e.keywords }, items = items, summary = summary?.trim())
    }
}

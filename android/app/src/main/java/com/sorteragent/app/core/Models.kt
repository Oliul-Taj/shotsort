package com.sorteragent.app.core

import org.json.JSONArray
import org.json.JSONObject

/** One image after pass-1 (offline OCR + classification), possibly refined by pass-2 (Gemini). */
data class ShotItem(
    val fileName: String,
    val path: String,            // current path (sorted copy/move target, or original if left in place)
    val timeMs: Long,
    val source: String,          // source app (Instagram, YouTube, ...) or "Camera"
    val channel: String?,
    val category: String,        // topic folder name; "Unclear" while waiting for pass 2
    val topic: String,
    val keywords: List<String>,
    val textSig: Set<String>,
    val originalPath: String = path,   // phone location where the image was found
    val sourceFolder: String = "",     // e.g. DCIM/Screenshots or DCIM/Camera
    val link: String? = null,
    val summary: String? = null,
    val readBy: String = "Offline OCR",
    val unclear: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject().put("f", fileName).put("p", path).put("t", timeMs).put("s", source)
        .put("c", channel ?: JSONObject.NULL).put("cat", category).put("topic", topic)
        .put("kw", JSONArray(keywords)).put("sig", JSONArray(textSig.toList()))
        .put("op", originalPath).put("sf", sourceFolder).put("ln", link ?: JSONObject.NULL)
        .put("sum", summary ?: JSONObject.NULL).put("rb", readBy).put("u", unclear)

    companion object {
        private fun JSONObject.str(k: String): String? = if (!has(k) || isNull(k)) null else optString(k)
        fun fromJson(o: JSONObject) = ShotItem(
            o.getString("f"), o.getString("p"), o.getLong("t"), o.getString("s"),
            o.str("c"), o.getString("cat"), o.getString("topic"),
            o.getJSONArray("kw").let { a -> (0 until a.length()).map { a.getString(it) } },
            o.optJSONArray("sig")?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() } ?: emptySet(),
            o.str("op") ?: o.getString("p"), o.optString("sf", ""), o.str("ln"), o.str("sum"),
            o.optString("rb", "Offline OCR"), o.optBoolean("u", false)
        )
    }
}

/** A report row: one image, or a run of sequential screenshots from the same video/post. */
data class ReportEntry(
    val runDay: String,
    val source: String,
    val channel: String?,
    val category: String,
    val topic: String,
    val keywords: List<String>,
    val items: List<ShotItem>,
    val summary: String?,
) {
    val isGroup get() = items.size > 1
    val link: String? get() = items.firstNotNullOfOrNull { it.link }
    fun toJson(): JSONObject = JSONObject().put("day", runDay).put("s", source).put("c", channel ?: JSONObject.NULL)
        .put("cat", category).put("topic", topic).put("kw", JSONArray(keywords))
        .put("items", JSONArray(items.map { it.toJson() })).put("sum", summary ?: JSONObject.NULL)

    companion object {
        fun fromJson(o: JSONObject) = ReportEntry(
            o.getString("day"), o.getString("s"), if (o.isNull("c")) null else o.optString("c"),
            o.getString("cat"), o.getString("topic"),
            o.getJSONArray("kw").let { a -> (0 until a.length()).map { a.getString(it) } },
            o.getJSONArray("items").let { a -> (0 until a.length()).map { ShotItem.fromJson(a.getJSONObject(it)) } },
            if (o.isNull("sum")) null else o.optString("sum")
        )
    }
}

/** Everything that happened in one run; several runs of a day are merged into that day's .docx log. */
data class RunRecord(
    val startedMs: Long,
    val finishedMs: Long,
    val mode: String,                         // "Copy" / "Move"
    val trigger: String,                      // "Manual" / "Schedule" / "Pass 2 (Gemini)"
    val scannedByFolder: Map<String, Int>,    // source folder -> images examined
    val sortedByFolder: Map<String, Int>,     // destination folder -> files copied/moved
    val leftInPlace: Int,                     // people photos / no text
    val excludedSkipped: Int,                 // private / banking items not opened
    val unclearQueued: Int,
    val aiResolved: Int,
    val duplicatesFound: Int,
    val duplicatesHeld: Int,
    val duplicateBytes: Long,
    val duplicatesDeleted: Int,
    val outputs: List<String>,                // report/log/holding paths written
    val errors: List<String>,
    val notes: List<String> = emptyList(),
) {
    fun toJson(): JSONObject {
        fun m(x: Map<String, Int>) = JSONObject().apply { x.forEach { (k, v) -> put(k, v) } }
        return JSONObject().put("st", startedMs).put("fi", finishedMs).put("mode", mode).put("tr", trigger)
            .put("scan", m(scannedByFolder)).put("sort", m(sortedByFolder)).put("left", leftInPlace)
            .put("ex", excludedSkipped).put("uq", unclearQueued).put("ai", aiResolved).put("df", duplicatesFound)
            .put("dh", duplicatesHeld).put("db", duplicateBytes).put("dd", duplicatesDeleted)
            .put("out", JSONArray(outputs)).put("err", JSONArray(errors)).put("notes", JSONArray(notes))
    }

    companion object {
        fun fromJson(o: JSONObject): RunRecord {
            fun m(k: String): Map<String, Int> = o.optJSONObject(k)?.let { j -> j.keys().asSequence().associateWith { j.getInt(it) } } ?: emptyMap()
            fun l(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) } } ?: emptyList()
            return RunRecord(o.getLong("st"), o.getLong("fi"), o.getString("mode"), o.getString("tr"), m("scan"), m("sort"),
                o.optInt("left"), o.optInt("ex"), o.optInt("uq"), o.optInt("ai"), o.optInt("df"), o.optInt("dh"),
                o.optLong("db"), o.optInt("dd"), l("out"), l("err"), l("notes"))
        }
    }
}

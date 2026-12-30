package com.sorteragent.app.data

import android.content.Context
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import com.sorteragent.app.core.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

/**
 * Pass 2 — optional, runs only AFTER pass 1 has sorted everything, only for the Unclear queue, only when the
 * user has entered their own Gemini key and allowed it. Updates the existing report rows in place.
 * Never sends: WhatsApp files (they are never in the queue), Finance items, camera photos.
 */
class AiPass(private val ctx: Context) {
    private val prefs = Prefs(ctx)
    private val store = Store(ctx)

    fun online(): Boolean = try {
        val cm = ctx.getSystemService(ConnectivityManager::class.java)
        cm.getNetworkCapabilities(cm.activeNetwork)?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
    } catch (e: Exception) { false }

    /** Why pass 2 cannot run right now, or null if it can. */
    fun blocker(): String? = when {
        !prefs.aiKeyReady -> "AI pass skipped: no API key set. Unclear items stay in sorted/Unclear."
        prefs.aiMode == "off" -> "Gemini pass skipped: AI is turned off in Settings."
        !online() -> "Gemini pass skipped: no internet. Unclear items stay queued for next time."
        else -> null
    }

    fun run(trigger: String, progress: (Int, Int) -> Unit = { _, _ -> }): RunRecord {
        val started = System.currentTimeMillis()
        val errors = ArrayList<String>(); val notes = ArrayList<String>(); val sortedTo = LinkedHashMap<String, Int>()
        val loc = Locations(FileOps.root.absolutePath)
        blocker()?.let { return RunRecord(started, started, if (prefs.moveFiles) "Move" else "Copy", trigger, emptyMap(), emptyMap(), 0, 0, 0, 0, 0, 0, 0, 0, emptyList(), emptyList(), listOf(it)) }
        val entries = store.entries()
        val queue = entries.flatMap { it.items }.filter { it.unclear && it.source != "Camera" && it.category != "Finance" && File(it.path).exists() }
            .take(prefs.aiMaxPerRun)
        val updated = LinkedHashMap<String, ShotItem>()
        for ((i, item) in queue.withIndex()) {
            progress(i + 1, queue.size)
            try {
                val bmp = Engine.decode(File(item.path), 1280) ?: run { errors.add("${item.fileName}: could not open for pass 2"); null } ?: continue
                val b64 = ByteArrayOutputStream().use { o -> bmp.compress(Bitmap.CompressFormat.JPEG, 80, o); bmp.recycle(); Base64.getEncoder().encodeToString(o.toByteArray()) }
                val hint = listOfNotNull(item.topic, item.summary).joinToString(" | ")
                val custom = prefs.aiProvider == "custom"
                val (code, body) = if (custom) post(prefs.customBase + "/chat/completions", OpenAiCompat.requestBody(prefs.customModel, b64, Classifier.CATEGORIES, hint), prefs.customKey, true)
                    else post(Gemini.endpoint(prefs.geminiModel, prefs.geminiBase), Gemini.requestBody(b64, Classifier.CATEGORIES, hint), prefs.geminiKey, false)
                if (code == 401 || code == 403) { errors.add("Gemini rejected the API key (HTTP $code). Pass 2 stopped."); break }
                if (code == 429) { notes.add("Gemini quota/rate limit reached (HTTP 429). Remaining items stay queued."); break }
                if (code !in 200..299) { errors.add("${item.fileName}: Gemini HTTP $code"); continue }
                val r = Gemini.parse(if (custom) OpenAiCompat.toGeminiShape(body) else body, Classifier.CATEGORIES) ?: run { errors.add("${item.fileName}: Gemini reply not understood"); null } ?: continue
                val dest = File(loc.sortedDir(item.sourceFolder, r.category))
                val target = FileOps.move(ctx, File(item.path), dest)   // moves OUR copy out of sorted/Unclear
                if (target == null) { errors.add("${item.fileName}: could not move to ${FileOps.rel(dest)}"); continue }
                sortedTo[dest.absolutePath] = (sortedTo[dest.absolutePath] ?: 0) + 1
                updated[item.originalPath] = Gemini.apply(item, r, target.absolutePath)
            } catch (e: Exception) { errors.add("${item.fileName}: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()) }
        }
        if (updated.isNotEmpty()) store.saveEntries(Pass2Merge.merge(entries, updated))   // same rows, updated in place
        val left = entries.flatMap { it.items }.count { it.unclear } - updated.size
        if (left > 0) notes.add("$left item(s) still in the Unclear queue.")
        notes.add(0, "Gemini read ${queue.size} unclear item(s) after the offline pass; ${updated.size} re-sorted and their report rows updated.")
        return RunRecord(started, System.currentTimeMillis(), "Gemini re-sort", trigger, emptyMap(),
            sortedTo, 0, 0, 0, updated.size, 0, 0, 0, 0, emptyList(), errors, notes)
    }

    private fun post(url: String, json: String, key: String, bearer: Boolean): Pair<Int, String> {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"; c.connectTimeout = 20000; c.readTimeout = 60000; c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json"); if (bearer) c.setRequestProperty("Authorization", "Bearer $key") else c.setRequestProperty("x-goog-api-key", key)
            c.outputStream.use { it.write(json.toByteArray()) }
            val code = c.responseCode
            val body = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() } ?: ""
            return code to body
        } finally { c.disconnect() }
    }
}

package com.sorteragent.app.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.sorteragent.app.core.*
import java.io.File
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * Pass 1 — fully offline: scan Screenshots + Camera folders → on-device OCR + face check → classify →
 * copy/move into <source>/sorted/<Topic> (or sorted/Unclear) → add report rows. No network is used here.
 */
class Engine(private val ctx: Context) {
    private val prefs = Prefs(ctx)
    private val store = Store(ctx)

    data class Pass1Result(val record: RunRecord, val remaining: Int, val unclearTotal: Int)

    companion object {
        val IMG_EXT = setOf("jpg", "jpeg", "png", "webp")
        private val NAME_DATE = Regex("(20\\d{2})-?(\\d{2})-?(\\d{2})[-_]?(\\d{2})-?(\\d{2})-?(\\d{2})")
        fun shotTime(f: File): Long {
            NAME_DATE.find(f.name)?.let { m ->
                try { val (y, mo, d, h, mi, s) = m.destructured; return SimpleDateFormat("yyyyMMddHHmmss", Locale.US).parse("$y$mo$d$h$mi$s")!!.time } catch (_: Exception) {}
            }
            return f.lastModified()
        }
        fun key(f: File) = "${f.absolutePath}|${f.length()}|${f.lastModified()}"

        fun decode(f: File, maxSide: Int = 2400): Bitmap? {
            val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(f.absolutePath, o)
            if (o.outWidth <= 0) return null
            var sample = 1
            while (maxOf(o.outWidth, o.outHeight) / sample > maxSide) sample *= 2
            return BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample })
        }
    }

    fun unclearCount(): Int = store.entries().sumOf { e -> e.items.count { it.unclear } }

    fun pass1(trigger: String, progress: (Int, Int) -> Unit = { _, _ -> }): Pass1Result {
        val started = System.currentTimeMillis()
        val rules = Exclusions.parse(prefs.exclusions)
        val loc = Locations(FileOps.root.absolutePath)
        val processed = store.processed()
        val errors = ArrayList<String>(); val notes = ArrayList<String>()
        val scanned = LinkedHashMap<String, Int>(); val sortedTo = LinkedHashMap<String, Int>()
        var excluded = 0; var left = 0; var unclear = 0

        // 1) candidates (top level of each source folder; our own sorted/ subfolder is never rescanned)
        val camFolders = if (prefs.scanCamera) prefs.lines(prefs.cameraFolders).toSet() else emptySet()
        val cands = ArrayList<Pair<String, File>>()
        for (folder in prefs.allSourceFolders().distinct()) {
            val d = File(FileOps.root, folder)
            if (!d.isDirectory) continue
            if (FileOps.excluded(d, rules)) { excluded++; notes.add("Skipped never-touch folder: $folder"); continue }
            d.listFiles()?.forEach { f ->
                if (f.isFile && f.extension.lowercase() in IMG_EXT && !f.name.startsWith(".") && key(f) !in processed) cands.add(folder to f)
            }
        }
        cands.sortBy { shotTime(it.second) }
        // v2.1: no per-run cap. Earlier versions stopped at prefs.batchLimit (400 by default) and relied on the
        // worker chaining a "Continue" run, which WorkManager dropped (KEEP policy while the run was still active),
        // so the remaining images were never sorted. Every unsorted image is processed in this run.
        val batch = cands
        val classifier = store.classifier()
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        val faces = FaceDetection.getClient(FaceDetectorOptions.Builder().setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setMinFaceSize(0.12f).build())
        val newItems = ArrayList<ShotItem>()
        try {
            batch.forEachIndexed { i, (folder, f) ->
                progress(i + 1, batch.size)
                scanned[folder] = (scanned[folder] ?: 0) + 1
                try {
                    val pkg = SourceDetector.packageFromFileName(f.name)
                    if (SourceDetector.isBankPackage(pkg)) { processed.add(key(f)); excluded++; return@forEachIndexed }  // bank apps: never opened
                    val isCam = folder in camFolders
                    val bmp = decode(f) ?: run { errors.add("${f.name}: could not open image"); processed.add(key(f)); return@forEachIndexed }
                    val text: String; var faceFrac = 0.0; var faceCount = 0
                    try {
                        val img = InputImage.fromBitmap(bmp, 0)
                        text = try { Tasks.await(recognizer.process(img)).text } catch (e: Exception) { "" }
                        try {
                            val fl = Tasks.await(faces.process(img)); faceCount = fl.size
                            faceFrac = fl.maxOfOrNull { it.boundingBox.width().toDouble() * it.boundingBox.height() / (bmp.width.toDouble() * bmp.height) } ?: 0.0
                        } catch (_: Exception) {}
                    } finally { bmp.recycle() }
                    val people = if (isCam) faceCount > 0 else faceCount > 0 && (!TextUtil.hasMeaningfulText(text) || faceFrac > 0.08)
                    val src = SourceDetector.detect(f.name, text)
                    val c = if (text.isBlank()) null else classifier.classify(text, src.source)
                    when (Pass1.decide(isCam, people, text, c)) {
                        Decision.LEAVE_IN_PLACE -> { left++; processed.add(key(f)) }
                        else -> {
                            val isUnclear = Pass1.decide(isCam, people, text, c) == Decision.UNCLEAR
                            val cat = if (isUnclear) Pass1.UNCLEAR else c!!.category
                            val dest = File(loc.sortedDir(folder, cat))
                            val target = if (prefs.moveFiles) FileOps.move(ctx, f, dest) else FileOps.copy(ctx, f, dest)
                            if (target == null) { errors.add("${f.name}: could not ${if (prefs.moveFiles) "move" else "copy"} to ${FileOps.rel(dest)}"); return@forEachIndexed }
                            processed.add(key(f)); if (prefs.moveFiles) processed.add(key(target))
                            sortedTo[dest.absolutePath] = (sortedTo[dest.absolutePath] ?: 0) + 1
                            if (isUnclear) unclear++
                            val sig = TextUtil.meaningfulWords(text).groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.take(25).map { it.key }.toSet()
                            newItems.add(ShotItem(f.name, target.absolutePath, shotTime(f), if (isCam) "Camera" else src.source,
                                src.channel?.let { TextUtil.maskNumbers(it) }, cat, c?.topic ?: "(no readable text)", c?.keywords ?: emptyList(), sig,
                                f.absolutePath, folder, SourceDetector.findLink(text),
                                if (c?.category == "Finance") null else TextUtil.excerpt(text), "Offline OCR", isUnclear))
                        }
                    }
                } catch (e: Exception) { errors.add("${f.name}: ${e.javaClass.simpleName} ${e.message ?: ""}".trim()) }
            }
        } finally {
            try { recognizer.close() } catch (_: Exception) {}
            try { faces.close() } catch (_: Exception) {}
            // Rows are saved even if something above failed half-way.
            val day = ReportWriter.today()
            if (newItems.isNotEmpty()) { val all = store.entries(); all.addAll(Grouper.group(newItems, day)); store.saveEntries(all) }
            store.saveProcessed(processed)
        }
        val remaining = cands.size - batch.size
        if (remaining > 0) notes.add("$remaining image(s) wait for the next run (batch limit ${prefs.batchLimit}).")
        val rec = RunRecord(started, System.currentTimeMillis(), if (prefs.moveFiles) "Move" else "Copy", trigger, scanned, sortedTo,
            left, excluded, unclear, 0, 0, 0, 0, 0, listOf(), errors, notes)
        return Pass1Result(rec, remaining, unclearCount())
    }
}

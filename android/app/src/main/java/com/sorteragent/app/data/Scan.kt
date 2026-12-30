package com.sorteragent.app.data

import android.content.Context
import com.sorteragent.app.core.Exclusions
import java.io.File

/**
 * Read-only scan used by the first-run flow and later launches.
 * Counts images in the source folders (already sorted vs new), and documents and other files in shared storage.
 * Nothing is moved or deleted here. Never-touch folders are not opened.
 */
object Scan {
    data class Result(
        val images: Int,            // images in the source folders (top level)
        val alreadySorted: Int,     // of those, already handled by an earlier run
        val newImages: Int,         // of those, not handled yet
        val sortedFiles: Int,       // files now inside sorted/ folders
        val documents: Int,
        val videos: Int,
        val audio: Int,
        val archives: Int,
        val installers: Int,
        val other: Int,
        val byTopic: Map<String, Int>,
    )

    private val DOC = setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "csv", "odt", "rtf", "epub")
    private val VID = setOf("mp4", "mkv", "3gp", "webm", "avi", "mov")
    private val AUD = setOf("mp3", "m4a", "aac", "wav", "ogg", "opus", "flac")
    private val ARC = setOf("zip", "rar", "7z", "tar", "gz")
    private val APK = setOf("apk", "xapk", "apks")

    fun run(ctx: Context): Result {
        val prefs = Prefs(ctx); val store = Store(ctx)
        val rules = Exclusions.parse(prefs.exclusions)
        val root = FileOps.root
        val processed = store.processed()
        var images = 0; var done = 0; var sortedFiles = 0
        val topics = LinkedHashMap<String, Int>()
        for (folder in prefs.allSourceFolders().distinct()) {
            val d = File(root, folder)
            if (!d.isDirectory || FileOps.excluded(d, rules)) continue
            d.listFiles()?.forEach { f ->
                if (f.isFile && f.extension.lowercase() in Engine.IMG_EXT && !f.name.startsWith(".")) {
                    images++
                    if (Engine.key(f) in processed) done++
                }
            }
            val sd = File(d, "sorted")
            if (sd.isDirectory) sd.listFiles()?.filter { it.isDirectory }?.forEach { t ->
                val n = t.listFiles()?.count { it.isFile } ?: 0
                sortedFiles += n
                topics[t.name] = (topics[t.name] ?: 0) + n
            }
        }
        var docs = 0; var vids = 0; var auds = 0; var arcs = 0; var apks = 0; var other = 0
        root.walkTopDown().maxDepth(5)
            .onEnter { x ->
                val rel = x.absolutePath.removePrefix(root.absolutePath).trim('/')
                x == root || !(rel.split('/')[0] == "Android" || x.name.startsWith(".") || FileOps.excluded(x, rules))
            }
            .filter { it.isFile }
            .forEach { f ->
                when (f.extension.lowercase()) {
                    in DOC -> docs++
                    in VID -> vids++
                    in AUD -> auds++
                    in ARC -> arcs++
                    in APK -> apks++
                    in Engine.IMG_EXT -> {}
                    else -> other++
                }
            }
        return Result(images, done, images - done, sortedFiles, docs, vids, auds, arcs, apks, other, topics)
    }
}

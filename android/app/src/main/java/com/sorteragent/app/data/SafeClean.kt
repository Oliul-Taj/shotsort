package com.sorteragent.app.data

import com.sorteragent.app.core.Exclusions
import java.io.File
import java.security.MessageDigest

/**
 * On-device junk scan for the "Clean" tab.
 * - Works only inside shared storage (the same folder you see in a file manager).
 * - Has NO code that installs, uninstalls, disables or clears any app. Apps and their data are never touched.
 * - Every delete is re-checked by [isDeletable] right before it happens.
 */
object SafeClean {
    enum class Kind(val label: String, val safeByDefault: Boolean, val explain: String) {
        THUMBS("Thumbnail caches (.thumbnails)", true, "Small preview images. The Gallery rebuilds them automatically."),
        JUNK("Logs, bug reports, temp & update leftovers", true, "Debug logs, crash dumps, temporary and old system-update files."),
        EMPTY("Empty folders", true, "Folders with nothing inside. Standard folders are always kept."),
        APK("Old APK installer files in Download", false, "Installer files you already used. Installed apps are NOT affected."),
    }

    data class Item(val kind: Kind, val path: String, val bytes: Long)
    data class Scan(val items: List<Item>, val dupGroups: Int, val dupFiles: Int, val dupBytes: Long) {
        fun bytes(k: Kind) = items.filter { it.kind == k }.sumOf { it.bytes }
        fun count(k: Kind) = items.count { it.kind == k }
    }
    data class Result(val deleted: Int, val freed: Long, val skipped: Int)

    val JUNK_REL = listOf(
        "MIUI/debug_log", "MIUI/BugReportCache", "bugreports", "ramdump", "Download/downloaded_rom", "downloaded_rom",
        ".dlprovider", ".fe_tmp", "MIUI/.cache", "tencent/msflogs", "Android/data/com.miui.cleaner/cache"
    )
    val STANDARD = setOf("Android", "DCIM", "Pictures", "Movies", "Music", "Download", "Documents", "Alarms", "Audiobooks",
        "Notifications", "Podcasts", "Recordings", "Ringtones", "Sorter Holding")

    /** Pure guard (unit-tested): may the cleaner delete this path for this reason? */
    fun isDeletable(root: String, path: String, kind: Kind, rules: List<String> = emptyList()): Boolean {
        val r = root.trimEnd('/')
        val p = path.replace('\\', '/').trimEnd('/')
        if (r.isEmpty() || !p.startsWith("$r/")) return false
        val rel = p.removePrefix("$r/")
        val segs = rel.split('/')
        if (rel.isEmpty() || segs.any { it == ".." || it == "." || it.isEmpty() }) return false
        val parentRel = segs.dropLast(1).joinToString("/")
        if (kind != Kind.JUNK && parentRel.isNotEmpty() && Exclusions.isExcluded(parentRel, rules)) return false
        return when (kind) {
            Kind.THUMBS -> segs.last() == ".thumbnails" && segs[0] != "Android" && segs.size <= 3
            Kind.JUNK -> JUNK_REL.any { rel == it || rel.startsWith("$it/") }
            Kind.EMPTY -> segs.size in 1..2 && segs[0] != "Android" && segs[0] != "DCIM" && rel !in STANDARD &&
                !rel.contains("whatsapp", true) && !rel.contains("telegram", true) && !rel.contains("trash", true)
            Kind.APK -> segs.size == 2 && segs[0] == "Download" &&
                listOf(".apk", ".xapk", ".apks").any { segs[1].endsWith(it, ignoreCase = true) }
        }
    }

    private fun size(f: File): Long = if (f.isFile) f.length() else f.walkTopDown().filter { it.isFile }.sumOf { it.length() }

    fun scan(rootDir: File, rules: List<String>, progress: (String) -> Unit = {}): Scan {
        val root = rootDir.absolutePath
        val out = ArrayList<Item>()
        progress("Looking for thumbnail caches…")
        rootDir.walkTopDown().maxDepth(3)
            .onEnter { d -> d == rootDir || !(d.parentFile == rootDir && (d.name == "Android" || d.name.startsWith(".") && d.name != ".thumbnails")) }
            .filter { it.isDirectory && it.name == ".thumbnails" }
            .forEach { if (isDeletable(root, it.absolutePath, Kind.THUMBS, rules)) out += Item(Kind.THUMBS, it.absolutePath, size(it)) }
        progress("Looking for logs and leftovers…")
        for (rel in JUNK_REL) { val f = File(rootDir, rel); if (f.exists() && isDeletable(root, f.absolutePath, Kind.JUNK, rules)) out += Item(Kind.JUNK, f.absolutePath, size(f)) }
        progress("Looking for empty folders…")
        rootDir.listFiles()?.filter { it.isDirectory }?.forEach { top ->
            val cands = listOf(top) + (top.listFiles()?.filter { it.isDirectory } ?: emptyList())
            for (d in cands) if (d.listFiles()?.isEmpty() == true && isDeletable(root, d.absolutePath, Kind.EMPTY, rules)) out += Item(Kind.EMPTY, d.absolutePath, 0)
        }
        File(rootDir, "Download").listFiles()?.filter { it.isFile }?.forEach {
            if (isDeletable(root, it.absolutePath, Kind.APK, rules)) out += Item(Kind.APK, it.absolutePath, it.length())
        }
        progress("Checking for duplicate photos and files (report only)…")
        val d = duplicates(rootDir, rules)
        return Scan(out, d.first, d.second, d.third)
    }

    /** Exact duplicates (same size + same SHA-256) in DCIM, Pictures, Download, Documents. Report only, never deleted here. */
    fun duplicates(rootDir: File, rules: List<String>, maxFiles: Int = 4000): Triple<Int, Int, Long> {
        val files = ArrayList<File>()
        for (top in listOf("DCIM", "Pictures", "Download", "Documents")) {
            File(rootDir, top).walkTopDown().maxDepth(4)
                .onEnter { dir -> !dir.name.startsWith(".") && !Exclusions.isExcluded(dir.absolutePath.removePrefix(rootDir.absolutePath).trim('/'), rules) }
                .filter { it.isFile && it.length() >= 50_000 }.take(maxFiles - files.size).forEach { files += it }
        }
        var groups = 0; var extra = 0; var bytes = 0L
        files.groupBy { it.length() }.values.filter { it.size > 1 }.forEach { same ->
            same.groupBy { sha(it) }.values.filter { it.size > 1 }.forEach { g -> groups++; extra += g.size - 1; bytes += g[0].length() * (g.size - 1) }
        }
        return Triple(groups, extra, bytes)
    }

    private fun sha(f: File): String = try {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n <= 0) break; md.update(b, 0, n) } }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) { f.absolutePath }

    fun delete(rootDir: File, items: List<Item>, rules: List<String>, log: File?): Result {
        val root = rootDir.absolutePath
        var n = 0; var freed = 0L; var skipped = 0
        val lines = ArrayList<String>()
        for (it in items) {
            val f = File(it.path)
            if (!isDeletable(root, f.absolutePath, it.kind, rules) || !f.exists()) { skipped++; continue }
            val ok = when (it.kind) {
                Kind.EMPTY -> f.isDirectory && f.listFiles()?.isEmpty() == true && f.delete()
                Kind.APK -> f.isFile && f.delete()
                Kind.THUMBS, Kind.JUNK -> f.deleteRecursively()
            }
            if (ok) { n++; freed += it.bytes; lines += "deleted\t${it.kind.name}\t${f.absolutePath.removePrefix(root)}\t${it.bytes}" } else skipped++
        }
        try { log?.let { it.parentFile?.mkdirs(); it.appendText(lines.joinToString("\n", postfix = if (lines.isEmpty()) "" else "\n") { l -> "${java.util.Date()}\t$l" }) } } catch (e: Exception) { }
        return Result(n, freed, skipped)
    }
}

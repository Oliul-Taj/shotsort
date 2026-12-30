package com.sorteragent.app.data

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import com.sorteragent.app.core.Exclusions
import java.io.File
import java.security.MessageDigest

/**
 * Deeper storage scan for the Clean tab (v2.1), next to the safe junk scan in [SafeClean].
 * Finds exact duplicates, near-duplicate images, tiny (blank or broken) screenshots, cache folders and large old files.
 * Scan only lists files. Nothing is deleted until the user ticks categories and confirms the dialog.
 * For duplicates one copy is always kept (the one outside sorted/ folders, then the oldest).
 */
object DeepClean {
    enum class Kind(val label: String, val safeByDefault: Boolean, val explain: String) {
        CACHE("App and thumbnail caches", true, "Cache folders apps can rebuild: .thumbnails, .cache, Glide, image_cache, gallery disk cache."),
        DUP("Extra copies of exact duplicates", false, "Same content (SHA-256). One copy of each is kept."),
        NEAR("Near-duplicate images", false, "Same picture saved again, resized or re-compressed. One of each is kept."),
        SHOTJUNK("Tiny screenshots (under 15 KB)", false, "Usually blank, black or broken screenshots. Check the list first."),
        LARGE("Large files not changed in 90 days", false, "Files of 50 MB or more in Download, Movies, DCIM, Pictures or Documents."),
    }

    data class Item(val kind: Kind, val path: String, val bytes: Long, val keep: String? = null)
    data class Scan(val items: List<Item>) {
        fun of(k: Kind) = items.filter { it.kind == k }
        fun bytes(k: Kind) = of(k).sumOf { it.bytes }
    }
    data class Result(val deleted: Int, val freed: Long, val skipped: Int)

    private val IMG = setOf("jpg", "jpeg", "png", "webp")
    private val MEDIA_TOPS = setOf("DCIM", "Pictures", "Download", "Documents", "Movies", "Music", "Recordings")
    private val CACHE_NAMES = setOf(".thumbnails", ".cache", "glide", "image_manager_disk_cache", "image_cache", "gallery_disk_cache", ".gs_fs0")
    const val LARGE_BYTES = 50L * 1024 * 1024
    const val OLD_MS = 90L * 24 * 3600 * 1000
    const val TINY_SHOT = 15L * 1024

    private fun excludedDir(root: File, d: File, rules: List<String>): Boolean {
        val rel = d.absolutePath.removePrefix(root.absolutePath).trim('/')
        if (rel.isEmpty()) return false
        val segs = rel.split('/')
        if (segs[0] == "Android" || segs[0] == "Sorter Holding") return true
        // hidden folders are skipped, except cache folders which are hidden by name
        if (segs.any { it.startsWith(".") && it.lowercase() !in CACHE_NAMES }) return true
        return Exclusions.isExcluded(segs.filter { !it.startsWith(".") }.joinToString("/"), rules)
    }

    private fun walk(root: File, rules: List<String>, maxDepth: Int = 6): Sequence<File> =
        root.walkTopDown().maxDepth(maxDepth).onEnter { d -> d == root || !excludedDir(root, d, rules) }

    /** Pure guard (unit-tested): may this path be deleted for this reason? */
    fun isDeletable(root: String, path: String, kind: Kind, rules: List<String> = emptyList()): Boolean {
        val r = root.trimEnd('/')
        val p = path.replace('\\', '/').trimEnd('/')
        if (r.isEmpty() || !p.startsWith("$r/")) return false
        val rel = p.removePrefix("$r/")
        val segs = rel.split('/')
        if (rel.isEmpty() || segs.any { it == ".." || it == "." || it.isEmpty() }) return false
        if (segs[0] == "Sorter Holding") return false
        val parent = segs.dropLast(1)
        if (parent.any { it.startsWith(".") && it.lowercase() !in CACHE_NAMES }) return false
        if (parent.isNotEmpty() && Exclusions.isExcluded(parent.filter { !it.startsWith(".") }.joinToString("/"), rules)) return false
        val name = segs.last()
        return when (kind) {
            Kind.CACHE -> name.lowercase() in CACHE_NAMES && segs.size <= 6 &&
                (segs[0] != "Android" || rel.startsWith("Android/data/com.miui.gallery/files/gallery_disk_cache"))
            else -> {
                if (segs.size < 2 || segs[0] !in MEDIA_TOPS) return false
                if (kind == Kind.SHOTJUNK || kind == Kind.NEAR) name.substringAfterLast('.', "").lowercase() in IMG else true
            }
        }
    }

    private fun sha(f: File): String = try {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { s -> val b = ByteArray(64 * 1024); while (true) { val n = s.read(b); if (n <= 0) break; md.update(b, 0, n) } }
        md.digest().joinToString("") { "%02x".format(it) }
    } catch (e: Exception) { "unreadable:" + f.absolutePath }

    /** Which copy of a duplicate group to keep: one outside a sorted/ folder if there is one, then the oldest. */
    fun pickKeeper(paths: List<Pair<String, Long>>): String =
        paths.sortedWith(compareBy<Pair<String, Long>> { if (it.first.contains("/sorted/")) 1 else 0 }.thenBy { it.second }.thenBy { it.first }).first().first

    /** 64-bit difference hash of a 9x8 grayscale thumbnail. Null if the image cannot be decoded. */
    fun dHash(f: File): Long? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(f.absolutePath, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (maxOf(o.outWidth, o.outHeight) / sample > 256) sample *= 2
        val bmp = BitmapFactory.decodeFile(f.absolutePath, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val small = Bitmap.createScaledBitmap(bmp, 9, 8, true)
        var h = 0L
        for (y in 0 until 8) for (x in 0 until 8) {
            val a = gray(small.getPixel(x, y)); val b = gray(small.getPixel(x + 1, y))
            h = (h shl 1) or (if (a > b) 1L else 0L)
        }
        if (small !== bmp) small.recycle()
        bmp.recycle()
        return h
    }

    private fun gray(c: Int): Int = (((c shr 16) and 0xff) * 299 + ((c shr 8) and 0xff) * 587 + (c and 0xff) * 114) / 1000
    fun hamming(a: Long, b: Long) = java.lang.Long.bitCount(a xor b)

    fun scan(rootDir: File, rules: List<String>, progress: (String) -> Unit = {}, now: Long = System.currentTimeMillis()): Scan {
        val root = rootDir.absolutePath
        val out = ArrayList<Item>()

        progress("Looking for cache folders…")
        val caches = ArrayList<File>()
        walk(rootDir, rules, 5).filter { it.isDirectory && it.name.lowercase() in CACHE_NAMES }.forEach { caches += it }
        File(rootDir, "Android/data/com.miui.gallery/files/gallery_disk_cache").takeIf { it.isDirectory }?.let { caches += it }
        // keep only top-most cache folders so nested ones are not counted twice
        val tops = caches.filter { c -> caches.none { o -> o != c && c.absolutePath.startsWith(o.absolutePath + "/") } }
        for (c in tops) if (isDeletable(root, c.absolutePath, Kind.CACHE, rules)) {
            val b = c.walkTopDown().filter { it.isFile }.sumOf { it.length() }
            if (b > 0) out += Item(Kind.CACHE, c.absolutePath, b)
        }

        progress("Collecting files…")
        val files = ArrayList<File>()
        for (top in MEDIA_TOPS) {
            val d = File(rootDir, top)
            if (!d.isDirectory) continue
            d.walkTopDown().maxDepth(6).onEnter { x -> x == d || !excludedDir(rootDir, x, rules) }
                .filter { it.isFile && !it.name.startsWith(".") && it.absolutePath.split('/').none { s -> s.lowercase() in CACHE_NAMES } }
                .forEach { files += it }
        }

        progress("Comparing files for exact duplicates…")
        val inDup = HashSet<String>()
        files.filter { it.length() > 0 }.groupBy { it.length() }.values.filter { it.size > 1 }.forEach { same ->
            same.groupBy { sha(it) }.values.filter { it.size > 1 }.forEach { g ->
                val keep = pickKeeper(g.map { it.absolutePath to it.lastModified() })
                for (f in g) if (f.absolutePath != keep && isDeletable(root, f.absolutePath, Kind.DUP, rules)) {
                    out += Item(Kind.DUP, f.absolutePath, f.length(), keep); inDup += f.absolutePath
                }
                inDup += keep
            }
        }

        progress("Looking for near-duplicate images…")
        val imgs = files.filter { it.extension.lowercase() in IMG && it.length() >= TINY_SHOT && it.absolutePath !in inDup }.take(6000)
        val hashes = imgs.mapNotNull { f -> dHash(f)?.let { f to it } }
        val used = HashSet<String>()
        for (i in hashes.indices) {
            val (f, h) = hashes[i]
            if (f.absolutePath in used) continue
            val group = ArrayList<File>().apply { add(f) }
            for (j in i + 1 until hashes.size) {
                val (g, h2) = hashes[j]
                if (g.absolutePath !in used && hamming(h, h2) <= 4) group += g
            }
            if (group.size > 1) {
                val keep = pickKeeper(group.map { it.absolutePath to it.lastModified() })
                for (g in group) {
                    used += g.absolutePath
                    if (g.absolutePath != keep && isDeletable(root, g.absolutePath, Kind.NEAR, rules)) out += Item(Kind.NEAR, g.absolutePath, g.length(), keep)
                }
            }
        }

        progress("Looking for tiny screenshots and large old files…")
        val listed = out.map { it.path }.toHashSet()
        for (f in files) {
            val inShots = f.absolutePath.contains("/Screenshots/", true) || f.name.startsWith("Screenshot", true)
            if (inShots && f.extension.lowercase() in IMG && f.length() < TINY_SHOT && f.absolutePath !in listed &&
                isDeletable(root, f.absolutePath, Kind.SHOTJUNK, rules)) { out += Item(Kind.SHOTJUNK, f.absolutePath, f.length()); continue }
            if (f.length() >= LARGE_BYTES && now - f.lastModified() > OLD_MS && f.absolutePath !in listed &&
                isDeletable(root, f.absolutePath, Kind.LARGE, rules)) out += Item(Kind.LARGE, f.absolutePath, f.length())
        }
        return Scan(out)
    }

    /** Deletes only the given items, each re-checked by [isDeletable]. Every deletion is appended to [log]. */
    fun delete(rootDir: File, items: List<Item>, rules: List<String>, log: File?): Result {
        val root = rootDir.absolutePath
        var n = 0; var freed = 0L; var skipped = 0
        val lines = ArrayList<String>()
        for (it in items) {
            val f = File(it.path)
            if (!isDeletable(root, f.absolutePath, it.kind, rules) || !f.exists()) { skipped++; continue }
            // never delete the kept copy of a duplicate, even if it was listed by mistake
            if (it.keep != null && it.keep == it.path) { skipped++; continue }
            val ok = if (it.kind == Kind.CACHE) f.isDirectory && f.deleteRecursively() else f.isFile && f.delete()
            if (ok) { n++; freed += it.bytes; lines += "deleted\t${it.kind.name}\t${f.absolutePath.removePrefix(root)}\t${it.bytes}" } else skipped++
        }
        try { log?.let { it.parentFile?.mkdirs(); if (lines.isNotEmpty()) it.appendText(lines.joinToString("\n", postfix = "\n") { l -> "${java.util.Date()}\t$l" }) } } catch (e: Exception) { }
        return Result(n, freed, skipped)
    }
}

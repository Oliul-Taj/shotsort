package com.sorteragent.app.data

import android.content.Context
import com.sorteragent.app.core.Duplicates
import com.sorteragent.app.core.Exclusions
import com.sorteragent.app.core.Locations
import com.sorteragent.app.core.RunRecord
import java.io.File
import java.security.MessageDigest

/**
 * WhatsApp media: finds EXACT duplicates only (same size + SHA-256 of the content, names ignored), keeps the most
 * recent copy, moves older copies to Sorter Holding/WhatsApp duplicates/<date>/ (restorable). Deletion happens only
 * from the approval list (DuplicatesActivity). Chats/databases are never opened; files never leave the phone.
 */
class WhatsAppDedup(private val ctx: Context) {
    private val prefs = Prefs(ctx)
    private val store = Store(ctx)

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { i -> val buf = ByteArray(256 * 1024); while (true) { val n = i.read(buf); if (n < 0) break; md.update(buf, 0, n) } }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    fun run(trigger: String, day: String): RunRecord {
        val started = System.currentTimeMillis()
        val errors = ArrayList<String>(); val notes = ArrayList<String>(); val lines = ArrayList<String>()
        val rules = Exclusions.parse(prefs.exclusions) + Exclusions.parse(prefs.whatsappNeverTouch)
        val loc = Locations(FileOps.root.absolutePath)
        val files = ArrayList<File>(); var skipped = 0
        fun walk(d: File, depth: Int) {
            if (depth > 6) return
            if (FileOps.excluded(d, rules)) { skipped++; return }
            d.listFiles()?.forEach { f ->
                if (f.isDirectory) walk(f, depth + 1)
                else if (f.isFile && !f.name.startsWith(".") && f.length() > 0 && !f.name.endsWith(".nomedia")) files.add(f)
            }
        }
        prefs.lines(prefs.whatsappFolders).map { File(FileOps.root, it) }.filter { it.isDirectory }.forEach { walk(it, 0) }
        // hash only files that share a size with another file
        val infos = files.groupBy { it.length() }.values.filter { it.size > 1 }.flatten().mapNotNull { f ->
            try { Duplicates.FileInfo(f.absolutePath, f.length(), f.lastModified(), sha256(f)) } catch (e: Exception) { errors.add("${f.name}: could not read"); null }
        }
        val plan = Duplicates.plan(infos)
        val held = store.held(); var heldN = 0; var bytes = 0L
        File(loc.holdRoot).mkdirs(); File(loc.holdRoot, ".nomedia").createNewFile()
        for (g in plan) for (old in g.older) {
            val target = File(Duplicates.holdPath(loc.holdRoot, day, loc.root, old.path))
            if (FileOps.moveTo(ctx, File(old.path), target)) {
                heldN++; bytes += old.size
                held.add(Store.Held(old.path, target.absolutePath, g.keep.path, old.size, day))
                lines.add("Held ${loc.rel(old.path)} (${Duplicates.human(old.size)}) — kept newest: ${loc.rel(g.keep.path)}")
            } else errors.add("Could not move duplicate ${File(old.path).name} to holding")
        }
        store.saveHeld(held); store.addDupLines(day, lines)
        if (skipped > 0) notes.add("WhatsApp: $skipped never-touch/hidden folder(s) skipped.")
        if (heldN > 0) notes.add("WhatsApp: $heldN older duplicate(s) wait in ${loc.rel(loc.holdRoot)}/$day for your approval before deletion.")
        val found = plan.sumOf { it.older.size }
        notes.add(0, "WhatsApp: checked ${files.size} media file(s), hashed ${infos.size} same-size candidate(s).")
        return RunRecord(started, System.currentTimeMillis(), "WhatsApp check", trigger, emptyMap(), emptyMap(),
            0, skipped, 0, 0, found, heldN, bytes, 0, listOf(loc.holdRoot), errors, notes)
    }

    /** Called from the approval list. */
    fun deleteApproved(items: List<Store.Held>, day: String): Int {
        var n = 0; val lines = ArrayList<String>(); val loc = Locations(FileOps.root.absolutePath)
        val remaining = store.held()
        for (h in items) {
            val f = File(h.held)
            if (!f.exists() || f.delete()) { n++; remaining.removeAll { it.held == h.held }; lines.add("Deleted after approval: ${loc.rel(h.original)} (${Duplicates.human(h.size)})") }
        }
        store.saveHeld(remaining); store.addDupLines(day, lines)
        val now = System.currentTimeMillis()
        store.addRun(day, RunRecord(now, now, "Delete", "Your approval", emptyMap(), emptyMap(), 0, 0, 0, 0, 0, 0, 0, n, emptyList(), emptyList(), emptyList()))
        return n
    }

    fun restore(items: List<Store.Held>, day: String): Int {
        var n = 0; val lines = ArrayList<String>(); val loc = Locations(FileOps.root.absolutePath)
        val remaining = store.held()
        for (h in items) if (FileOps.moveTo(ctx, File(h.held), File(h.original))) {
            n++; remaining.removeAll { it.held == h.held }; lines.add("Restored to WhatsApp folder: ${loc.rel(h.original)}")
        }
        store.saveHeld(remaining); store.addDupLines(day, lines)
        return n
    }
}

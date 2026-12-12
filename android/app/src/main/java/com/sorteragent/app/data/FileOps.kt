package com.sorteragent.app.data

import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Moves/copies files and keeps MediaStore (Gallery) in sync. Never deletes user data except the source of a move. */
object FileOps {
    val root: File get() = Environment.getExternalStorageDirectory()

    fun uniqueTarget(dir: File, name: String): File {
        var f = File(dir, name); if (!f.exists()) return f
        val base = name.substringBeforeLast('.', name); val ext = name.substringAfterLast('.', "")
        var i = 1
        while (f.exists()) { f = File(dir, if (ext.isEmpty()) "$base ($i)" else "$base ($i).$ext"); i++ }
        return f
    }

    /** Try MediaStore RELATIVE_PATH update first (Gallery updates instantly); fall back to File rename + scan. */
    fun move(ctx: Context, src: File, destDir: File): File? {
        destDir.mkdirs()
        val target = uniqueTarget(destDir, src.name)
        if (Build.VERSION.SDK_INT >= 29 && mediaStoreMove(ctx, src, target)) return target
        val ok = src.renameTo(target) || (copyRaw(src, target) && src.delete())
        if (!ok) return null
        scan(ctx, src, target)
        return target
    }

    fun copy(ctx: Context, src: File, destDir: File): File? {
        destDir.mkdirs()
        val target = uniqueTarget(destDir, src.name)
        if (!copyRaw(src, target)) return null
        target.setLastModified(src.lastModified())
        scan(ctx, target)
        return target
    }

    private fun copyRaw(src: File, dst: File): Boolean = try {
        src.inputStream().use { i -> dst.outputStream().use { o -> i.copyTo(o, 64 * 1024) } }
        dst.length() == src.length()
    } catch (e: Exception) { dst.delete(); false }

    private fun mediaStoreMove(ctx: Context, src: File, target: File): Boolean = try {
        val uri = MediaStore.Files.getContentUri("external")
        val id = ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.DATA}=?", arrayOf(src.absolutePath), null)?.use { c -> if (c.moveToFirst()) c.getLong(0) else null }
        if (id == null) false else {
            val rel = target.parentFile!!.absolutePath.removePrefix(root.absolutePath).trim('/') + "/"
            val cv = ContentValues().apply {
                put(MediaStore.MediaColumns.RELATIVE_PATH, rel)
                put(MediaStore.MediaColumns.DISPLAY_NAME, target.name)
            }
            val n = ctx.contentResolver.update(android.content.ContentUris.withAppendedId(uri, id), cv, null, null)
            n > 0 && target.exists() && !src.exists()
        }
    } catch (e: Exception) { false }

    fun scan(ctx: Context, vararg files: File) {
        MediaScannerConnection.scanFile(ctx, files.map { it.absolutePath }.toTypedArray(), null, null)
    }

    fun rel(f: File): String = f.absolutePath.removePrefix(root.absolutePath).trim('/')

    /** Never-touch check (user rules + hidden folders) for a folder. */
    fun excluded(d: File, rules: List<String>): Boolean = com.sorteragent.app.core.Exclusions.isExcluded(rel(d), rules)

    /** Moves a file to an exact target path (used by WhatsApp holding and restore). */
    fun moveTo(ctx: Context, src: File, target: File): Boolean {
        target.parentFile?.mkdirs()
        if (target.exists()) return false
        val mt = src.lastModified()
        val ok = src.renameTo(target) || (copyRaw(src, target) && src.delete())
        if (ok) { target.setLastModified(mt); scan(ctx, src, target) }
        return ok
    }
}


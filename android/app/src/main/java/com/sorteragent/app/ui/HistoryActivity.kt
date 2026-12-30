package com.sorteragent.app.ui

import android.graphics.Typeface
import android.os.Bundle
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sorteragent.app.data.DeviceInfo
import com.sorteragent.app.data.Prefs
import com.sorteragent.app.data.Store
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * mode "notifications": every past summary notification, kept after it was swiped away.
 * mode "log": statement-style log of every operation (scan, sort, AI pass, clean) with time, counts and space freed.
 */
class HistoryActivity : AppCompatActivity() {
    private val dayFmt = SimpleDateFormat("d MMM yyyy", Locale.getDefault())
    private val timeFmt = SimpleDateFormat("d MMM yyyy, h:mm a", Locale.getDefault())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        render()
    }

    private fun render() {
        if (intent.getStringExtra("mode") == "log") renderLog() else renderNotifications()
    }

    private fun renderNotifications() {
        val ui = Ui(this)
        ui.title("Notifications")
        val runs = Store(this).history()
        if (runs.isEmpty()) ui.p("No notifications yet. Every run summary is saved here, even after you swipe it away.")
        else {
            ui.p("${runs.size} saved, newest first.", 12f)
            for (r in runs) ui.card {
                h(timeFmt.format(Date(r.timeMs)))
                p(r.title, 13f)
                p(r.text)
            }
        }
        ui.show()
    }

    private fun renderLog() {
        val ui = Ui(this)
        val pr = Prefs(this)
        val rows = Store(this).ledger()
        ui.title("Log")
        ui.card {
            val since = if (pr.operatingSince == 0L) "not started yet" else dayFmt.format(Date(pr.operatingSince))
            h("Operating since $since")
            ui.kv("Operations", rows.size.toString())
            ui.kv("Sorted (total)", rows.sumOf { it.sorted }.toString())
            ui.kv("Cleaned items (total)", rows.sumOf { it.cleaned }.toString())
            ui.kv("Space freed (total)", DeviceInfo.human(rows.sumOf { it.freed }))
        }
        if (rows.isEmpty()) ui.p("No operations yet.")
        var lastDay = ""
        for (e in rows.reversed()) {
            val d = dayFmt.format(Date(e.timeMs))
            if (d != lastDay) { ui.caption(d); lastDay = d }
            ui.card {
                val t = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(e.timeMs))
                val head = p("$t   ${e.op}")
                head.setTypeface(head.typeface, Typeface.BOLD)
                val parts = ArrayList<String>()
                if (e.op.startsWith("Scan")) { parts += "already sorted ${e.sorted}"; parts += "new ${e.unsorted}" }
                else { if (e.sorted > 0 || e.op.startsWith("Sort") || e.op.startsWith("AI")) parts += "sorted ${e.sorted}"; if (e.unsorted > 0) parts += "unsorted ${e.unsorted}" }
                if (e.cleaned > 0 || e.op.startsWith("Clean")) { parts += "cleaned ${e.cleaned}"; parts += "freed ${DeviceInfo.human(e.freed)}" }
                if (parts.isNotEmpty()) p(parts.joinToString("   ·   "), 13f)
                if (e.note.isNotBlank()) p(e.note, 12f)
            }
        }
        if (rows.isNotEmpty()) ui.button("Clear log", outlined = true) {
            MaterialAlertDialogBuilder(this).setTitle("Clear the log?")
                .setMessage("Only this list is cleared. Your files and reports stay.")
                .setPositiveButton("Clear") { _, _ -> java.io.File(filesDir, "ledger.json").delete(); Toast.makeText(this, "Log cleared.", Toast.LENGTH_SHORT).show(); render() }
                .setNegativeButton("Cancel", null).show()
        }
        ui.show()
    }
}

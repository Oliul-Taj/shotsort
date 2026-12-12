package com.sorteragent.app.ui

import android.os.Bundle
import android.widget.CheckBox
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.sorteragent.app.core.Duplicates
import com.sorteragent.app.core.Locations
import com.sorteragent.app.data.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The approval list: held WhatsApp duplicates are deleted only from here, after confirmation. */
class DuplicatesActivity : AppCompatActivity() {
    override fun onResume() { super.onResume(); render() }

    private val boxesRef = ArrayList<Pair<CheckBox, Store.Held>>()

    private fun render() {
        boxesRef.clear(); val boxes = boxesRef
        val held = Store(this).held(); val loc = Locations(FileOps.root.absolutePath); val ui = Ui(this)
        ui.title("WhatsApp duplicates to approve")
        ui.p("${held.size} older copies (${Duplicates.human(held.sumOf { it.size })}) wait in ${loc.rel(loc.holdRoot)}. " +
            "The newest copy of each file is still in WhatsApp. Tick what may be deleted permanently, or restore.")
        if (held.isNotEmpty()) ui.button("Tick all", outlined = true) { boxesRef.forEach { it.first.isChecked = true } }
        ui.card {
            if (held.isEmpty()) p("Nothing waiting.")
            held.forEach { h -> boxes.add(check("${loc.rel(h.original)}  (${Duplicates.human(h.size)})\n   kept: ${loc.rel(h.kept)}", false) to h) }
        }
        fun selected() = boxes.filter { it.first.isChecked }.map { it.second }
        if (held.isNotEmpty()) {
            ui.button("Delete selected permanently") {
                val sel = selected(); if (sel.isEmpty()) return@button
                AlertDialog.Builder(this).setTitle("Delete ${sel.size} file(s)?")
                    .setMessage("These are exact older copies (${Duplicates.human(sel.sumOf { it.size })}). This cannot be undone.")
                    .setPositiveButton("Delete") { _, _ -> lifecycleScope.launch {
                        withContext(Dispatchers.IO) { WhatsAppDedup(this@DuplicatesActivity).deleteApproved(sel, ReportWriter.today()); ReportWriter(this@DuplicatesActivity).writeAll() }
                        render() } }
                    .setNegativeButton("Cancel", null).show()
            }
            ui.button("Restore selected to WhatsApp", outlined = true) {
                val sel = selected(); lifecycleScope.launch {
                    withContext(Dispatchers.IO) { WhatsAppDedup(this@DuplicatesActivity).restore(sel, ReportWriter.today()); ReportWriter(this@DuplicatesActivity).writeAll() }
                    render() }
            }
        }
        ui.show()
    }
}

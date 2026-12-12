package com.sorteragent.app.ui

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.sorteragent.app.core.Locations
import com.sorteragent.app.data.*
import com.sorteragent.app.work.Notifications
import com.sorteragent.app.work.Scheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

class MainActivity : AppCompatActivity() {
    private fun hasAllFiles() = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (!Prefs(this).onboarded) startActivity(Intent(this, OnboardingActivity::class.java))
        // refresh the screen when a run / Gemini pass finishes
        val wm = androidx.work.WorkManager.getInstance(this)
        for (name in listOf(Scheduler.RUN, Scheduler.AI)) wm.getWorkInfosForUniqueWorkLiveData(name).observe(this) { infos ->
            if (infos.isNotEmpty() && infos.all { it.state.isFinished }) render()
            else if (infos.any { it.state == androidx.work.WorkInfo.State.RUNNING }) statusView?.text = "Working… (see the notification for progress)"
        }
    }

    private var statusView: TextView? = null

    override fun onResume() { super.onResume(); render() }

    private fun render() {
        val pr = Prefs(this); val ui = Ui(this); val loc = Locations(FileOps.root.absolutePath)
        title = Identity.agentName(this)
        ui.title(Identity.agentName(this))
        if (!hasAllFiles()) ui.card {
            h("Allow “All files access”")
            p("Needed to read Screenshots/Camera, write the sorted folders and save reports in Documents/Sorter Report. Private and banking folders are never opened.")
            button("Open permission screen") {
                try { startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:$packageName"))) }
                catch (e: Exception) { startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
        }
        lateinit var status: TextView
        ui.card {
            h("Last run")
            status = p(pr.lastRunSummary); statusView = status
            p("Mode: ${if (pr.moveFiles) "Move" else "Copy"} · AI: ${when { !pr.aiAllowed -> "off (offline only)"; pr.aiMode == "ask" -> "ask after runs"; else -> "automatic after runs" }} · Schedule: ${pr.schedule.describe()}", 12f)
            button("Sort now") { if (!hasAllFiles()) toast("Allow All files access first.") else { Scheduler.runNow(this@MainActivity); toast("Sorting started — you'll get a notification with the summary.") } }
        }
        ui.card {
            h("Unclear items")
            val countView = p("Counting…")
            val btn = button("Ask Gemini about the unclear items", outlined = true) {
                if (!pr.aiAllowed) { toast("Add your Gemini key and allow AI in Settings first."); return@button }
                Scheduler.aiNow(this@MainActivity); toast("Gemini pass started.")
            }
            lifecycleScope.launch {
                val n = withContext(Dispatchers.IO) { try { Engine(this@MainActivity).unclearCount() } catch (e: Exception) { 0 } }
                countView.text = if (n == 0) "Nothing waiting." else "$n item(s) wait in sorted/Unclear. ${if (pr.aiAllowed) "" else "AI is off, so they stay for you to sort by hand."}"
                btn.isEnabled = n > 0
            }
        }
        if (pr.whatsappEnabled || Store(this).held().isNotEmpty()) ui.card {
            val held = Store(this@MainActivity).held()
            h("WhatsApp duplicates")
            p("${held.size} older copies wait for your approval.")
            button("Review and approve", outlined = true) { startActivity(Intent(this@MainActivity, DuplicatesActivity::class.java)) }
        }
        ui.card {
            h("Reports")
            p("Kept in ${loc.rel(loc.reportDir)}")
            button("Open Sorting Report.xlsx", outlined = true) { open(loc.xlsx, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet") }
            button("Open today's activity log", outlined = true) { open(loc.dailyLog(ReportWriter.today()), "application/vnd.openxmlformats-officedocument.wordprocessingml.document") }
            button("Rebuild reports now", outlined = true) { lifecycleScope.launch {
                val pb = withContext(Dispatchers.IO) { ReportWriter(this@MainActivity).writeAll() }
                toast(if (pb.isEmpty()) "Reports updated." else pb.joinToString("\n")) } }
        }
        ui.button("Settings") { startActivity(Intent(this, SettingsActivity::class.java)) }
        ui.button("Help — where are my files?", outlined = true) { startActivity(Intent(this, HelpActivity::class.java)) }
        ui.show()
    }

    private fun open(path: String, mime: String) {
        val f = File(path)
        if (!f.exists()) { lifecycleScope.launch { withContext(Dispatchers.IO) { ReportWriter(this@MainActivity).writeAll() } ; if (f.exists()) open(path, mime) else toast("Not created yet — run a sort first.") }; return }
        try {
            val uri = FileProvider.getUriForFile(this, "$packageName.files", f)
            startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (e: Exception) { toast("No app to open it. Find it in Files: ${path.removePrefix(FileOps.root.absolutePath)}") }
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()
}

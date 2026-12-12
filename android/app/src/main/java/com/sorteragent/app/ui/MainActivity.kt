package com.sorteragent.app.ui

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.sorteragent.app.R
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
    private fun hasAllFiles() = StorageAccess.hasStorageAccess(this)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notifications.createChannels(this)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        if (!Prefs(this).onboarded) startActivity(Intent(this, OnboardingActivity::class.java))
        buildShell()
        // refresh the screen when a run / Gemini pass finishes
        val wm = androidx.work.WorkManager.getInstance(this)
        for (name in listOf(Scheduler.RUN, Scheduler.AI)) wm.getWorkInfosForUniqueWorkLiveData(name).observe(this) { infos ->
            if (infos.isNotEmpty() && infos.all { it.state.isFinished }) { if (tab == TAB_SORT) render() }
            else if (infos.any { it.state == androidx.work.WorkInfo.State.RUNNING }) statusView?.text = "Working… (see the notification for progress)"
        }
    }

    private var statusView: TextView? = null
    private lateinit var content: FrameLayout
    private var tab = TAB_SORT

    private fun buildShell() {
        val shell = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        content = FrameLayout(this)
        shell.addView(content, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))
        val nav = BottomNavigationView(this)
        nav.menu.add(0, TAB_SORT, 0, "Sort").setIcon(R.drawable.ic_tab_sort)
        nav.menu.add(0, TAB_CLEAN, 1, "Clean & Ad Shield").setIcon(R.drawable.ic_tab_shield)
        nav.menu.add(0, TAB_SYSTEM, 2, "System").setIcon(R.drawable.ic_tab_system)
        nav.labelVisibilityMode = com.google.android.material.navigation.NavigationBarView.LABEL_VISIBILITY_LABELED
        nav.setOnItemSelectedListener { tab = it.itemId; render(); true }
        shell.addView(nav, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        setContentView(shell)
        ViewCompat.setOnApplyWindowInsetsListener(content) { v, ins ->
            val s = ins.getInsets(WindowInsetsCompat.Type.systemBars()); v.setPadding(s.left, s.top, s.right, 0); ins }
    }

    override fun onResume() { super.onResume(); render() }

    /** Android 10: result of the runtime READ/WRITE_EXTERNAL_STORAGE dialog. */
    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == StorageAccess.REQUEST_CODE) {
            if (!StorageAccess.hasStorageAccess(this)) toast("Storage access is needed to sort files. You can allow it in Settings → Apps → ShotSort → Permissions.")
            render()
        }
    }

    fun recreateTab() = render()

    private fun render() {
        content.removeAllViews()
        val ui = Ui(this, edgeInsets = false)
        when (tab) {
            TAB_CLEAN -> CleanTab(this, ui).render()
            TAB_SYSTEM -> SystemTab(this, ui).render()
            else -> renderSort(ui)
        }
        ui.attach(content)
    }

    private fun renderSort(ui: Ui) {
        val pr = Prefs(this); val loc = Locations(FileOps.root.absolutePath)
        title = Identity.agentName(this)
        ui.caption("ShotSort · Sort")
        ui.title(Identity.agentName(this))
        if (!hasAllFiles()) ui.card {
            h("Allow storage access")
            p(StorageAccess.explanation())
            button(StorageAccess.buttonLabel()) { StorageAccess.requestStorageAccess(this@MainActivity) }
        }
        lateinit var status: TextView
        ui.card {
            h("Last run")
            status = p(pr.lastRunSummary); statusView = status
            p("Mode: ${if (pr.moveFiles) "Move" else "Copy"} · AI: ${when { !pr.aiAllowed -> "off (offline only)"; pr.aiMode == "ask" -> "ask after runs"; else -> "automatic after runs" }} · Schedule: ${pr.schedule.describe()}", 12f)
            button("Sort now") { if (!hasAllFiles()) toast("Allow storage access first.") else { Scheduler.runNow(this@MainActivity); toast("Sorting started — you'll get a notification with the summary.") } }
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

    companion object { const val TAB_SORT = 1; const val TAB_CLEAN = 2; const val TAB_SYSTEM = 3 }
}

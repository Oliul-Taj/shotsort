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
import com.google.android.material.dialog.MaterialAlertDialogBuilder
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
        buildShell()
        // refresh the screen when a run / Gemini pass finishes
        val wm = androidx.work.WorkManager.getInstance(this)
        for (name in listOf(Scheduler.RUN, Scheduler.AI)) wm.getWorkInfosForUniqueWorkLiveData(name).observe(this) { infos ->
            if (infos.isNotEmpty() && infos.all { it.state.isFinished }) { lastScan = null; if (tab == TAB_SORT) render() }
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
        nav.menu.add(0, TAB_CLEAN, 1, "Clean").setIcon(R.drawable.ic_tab_shield)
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
        val pr = Prefs(this)
        title = "ShotSort"
        ui.title("ShotSort")
        if (!hasAllFiles()) {
            ui.card {
                h("Allow storage access")
                p(StorageAccess.explanation())
                button(StorageAccess.buttonLabel()) { StorageAccess.requestStorageAccess(this@MainActivity) }
            }
            navButtons(ui)
            return
        }
        val scan = lastScan
        if (!pr.firstFlowDone && scan == null) {
            ui.card {
                h("Welcome to ShotSort")
                p("ShotSort scans your screenshots and photos, then sorts them into topic folders. Nothing is moved until you agree.")
                button("Scan now") { doScan() }
            }
        } else if (scan == null) {
            ui.card {
                h("Checking for new images…")
                statusView = ui.p(shortSummary(pr))
            }
            doScan()
        } else if (!pr.firstFlowDone) {
            ui.card {
                h("Scan summary")
                stats(ui, scan)
            }
            ui.card {
                h("Sort these ${scan.newImages} new image(s)?")
                p("Every new image is sorted in one run. There is no limit per run.", 12f)
                button("Sort all new images") { pr.firstFlowDone = true; pr.markStart(); startSort() }
                button("Not now", outlined = true) { pr.firstFlowDone = true; pr.markStart(); render() }
            }
        } else {
            ui.card {
                h("Already sorted: ${scan.alreadySorted}   ·   New: ${scan.newImages}")
                statusView = p(shortSummary(pr))
                if (scan.newImages > 0) button("Sort ${scan.newImages} new image(s)") { startSort() }
                else p("Nothing new to sort.", 13f)
                button("Scan again", outlined = true) { lastScan = null; render() }
            }
            ui.card {
                h("Storage overview")
                stats(ui, scan)
            }
            val unsorted = scan.byTopic["Unclear"] ?: 0
            if (unsorted > 0) ui.card {
                h("Unsorted: $unsorted")
                if (pr.aiKeyReady) {
                    p("An AI key is connected. It can read the unsorted items and sort them.", 13f)
                    button("Sort unsorted items with AI") { Scheduler.aiNow(this@MainActivity); toast("AI pass started.") }
                } else {
                    p("Connect a free Gemini API key so AI can read and sort these items.", 13f)
                    button("Connect a free Gemini key") { startActivity(Intent(this@MainActivity, AiSetupActivity::class.java)) }
                }
            }
        }
        navButtons(ui)
    }

    /** Two outlined buttons side by side, each half the width. */
    private fun halfRow(ui: Ui, a: String, onA: () -> Unit, b: String, onB: () -> Unit) {
        val rowL = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        fun mk(t: String, f: () -> Unit) = com.google.android.material.button.MaterialButton(this, null, com.google.android.material.R.attr.materialButtonOutlinedStyle).apply {
            text = t; isAllCaps = false; setOnClickListener { f() }
        }
        rowL.addView(mk(a, onA), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = ui.dp(4) })
        rowL.addView(mk(b, onB), LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply { marginStart = ui.dp(4) })
        ui.root.addView(rowL, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }

    private fun stats(ui: Ui, s: Scan.Result) {
        ui.kv("Images in scan folders", s.images.toString())
        ui.kv("Already sorted", s.alreadySorted.toString())
        ui.kv("New (not sorted yet)", s.newImages.toString())
        ui.kv("Documents", s.documents.toString())
        ui.kv("Videos", s.videos.toString())
        ui.kv("Audio", s.audio.toString())
        ui.kv("Archives", s.archives.toString())
        ui.kv("Installer files", s.installers.toString())
        if (s.byTopic.isNotEmpty()) {
            ui.p("Sorted by topic", 12f)
            s.byTopic.entries.sortedByDescending { it.value }.forEach { ui.kv(if (it.key == "Unclear") "Unsorted (Unclear)" else it.key.replace('_', ' '), it.value.toString()) }
        }
    }

    private fun navButtons(ui: Ui) {
        halfRow(ui, "Notifications", { startActivity(Intent(this@MainActivity, HistoryActivity::class.java).putExtra("mode", "notifications")) },
            "Log", { startActivity(Intent(this@MainActivity, HistoryActivity::class.java).putExtra("mode", "log")) })
        halfRow(ui, "Reports", { reportsMenu() }, "Settings", { startActivity(Intent(this@MainActivity, SettingsActivity::class.java)) })
    }

    private fun reportsMenu() {
        val loc = Locations(FileOps.root.absolutePath)
        MaterialAlertDialogBuilder(this).setTitle("Reports").setItems(arrayOf("Open Sorting Report.xlsx", "Open today's activity log", "Rebuild reports", "Help")) { _, w ->
            when (w) {
                0 -> open(loc.xlsx, "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
                1 -> open(loc.dailyLog(ReportWriter.today()), "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
                3 -> startActivity(Intent(this, HelpActivity::class.java))
                else -> lifecycleScope.launch {
                    val pb = withContext(Dispatchers.IO) { ReportWriter(this@MainActivity).writeAll() }
                    toast(if (pb.isEmpty()) "Reports updated." else pb.joinToString("\n")) }
            }
        }.show()
    }

    private fun doScan() {
        lifecycleScope.launch {
            val s = withContext(Dispatchers.IO) { try { Scan.run(this@MainActivity) } catch (e: Exception) { null } }
            lastScan = s
            if (s != null) {
                Prefs(this@MainActivity).markStart()
                Store(this@MainActivity).addLedger("Scan", sorted = s.alreadySorted, unsorted = s.newImages, note = "${s.images} images, ${s.documents} documents")
            }
            if (tab == TAB_SORT) render()
        }
    }

    private fun startSort() {
        Scheduler.runNow(this)
        toast("Sorting started. Every new image is included.")
        statusView?.text = "Sorting…"
    }

    /** One or two lines: the first line of the last summary plus when it ran. */
    private fun shortSummary(pr: Prefs): String {
        if (pr.lastRunMs == 0L) return "Not run yet."
        val first = pr.lastRunSummary.lineSequence().firstOrNull { it.isNotBlank() } ?: "Last run finished."
        val when_ = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date(pr.lastRunMs))
        return "Last run ($when_): $first"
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

    companion object { var lastScan: Scan.Result? = null; const val TAB_SORT = 1; const val TAB_CLEAN = 2; const val TAB_SYSTEM = 3 }
}

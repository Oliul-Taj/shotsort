package com.sorteragent.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.widget.CheckBox
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.sorteragent.app.core.Exclusions
import com.sorteragent.app.core.Locations
import com.sorteragent.app.data.DeviceInfo
import com.sorteragent.app.data.FileOps
import com.sorteragent.app.data.Prefs
import com.sorteragent.app.data.SafeClean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** "Clean & Ad Shield" tab: safe junk scan (never touches apps) + no-root, system-wide ad blocking via Private DNS. */
class CleanTab(private val act: AppCompatActivity, private val ui: Ui) {
    private fun hasAllFiles() = Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager()
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    companion object {
        val DNS = listOf(
            Triple("dns.adguard-dns.com", "AdGuard DNS", "Blocks ads and trackers in apps and browsers (recommended)."),
            Triple("adblock.dns.mullvad.net", "Mullvad Ad-block DNS", "Blocks ads and trackers, no logging."),
            Triple("dns.quad9.net", "Quad9", "Blocks malware and phishing sites only (not ads)."),
        )
        private var lastScan: SafeClean.Scan? = null
    }

    fun render() {
        ui.caption("ShotSort · Clean & Ad Shield")
        ui.title("Clean & Ad Shield")
        renderAdShield()
        renderClean()
        ui.card {
            h("Deep clean of all app caches")
            p("Android only lets the system clear other apps' caches. Use Android's own storage cleaner, or the ShotSort PC cleaner (USB/Wi-Fi adb) for a one-click deep clean of every app cache. Apps, logins and data always stay.")
            button("Open Android storage settings", outlined = true) {
                try { act.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } catch (e: Exception) { act.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
        ui.card {
            caption("Safety promise")
            p("ShotSort never uninstalls, disables or clears any app. It has no code to do that. Cleaning only deletes junk files inside your storage after you confirm, and every delete is listed in Documents/Sorter Report/Cleaner Log.txt.", 13f)
        }
    }

    private fun privateDns(): String? = try {
        if (Build.VERSION.SDK_INT < 28) null else {
            val cm = act.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
            val lp = cm.getLinkProperties(cm.activeNetwork)
            if (lp?.isPrivateDnsActive == true) lp.privateDnsServerName ?: "automatic" else null
        }
    } catch (e: Exception) { null }

    private fun renderAdShield() = ui.card {
        caption("Ad Shield · no root needed")
        h("Block ads in every app")
        val active = privateDns()
        p(when {
            Build.VERSION.SDK_INT < 28 -> "Needs Android 9 or newer."
            active != null && DNS.any { it.first == active } -> "✅ Ad Shield is ON (${active})."
            active != null -> "Private DNS is on (${active}). Pick a blocking provider below to switch."
            else -> "Ad Shield is OFF."
        })
        val pick = radios(DNS.map { it.first to "${it.second}: ${it.third}" }, active?.takeIf { a2 -> DNS.any { it.first == a2 } } ?: DNS[0].first)
        p("How it works: Android's Private DNS sends every app's lookups to a filtering server, so ad and tracker domains simply never load. Turn it off any time in the same screen.", 12f)
        p("1. Tap the button: the address is copied.\n2. In Settings open Private DNS (Network & internet / Connection & sharing → Private DNS).\n3. Choose “Private DNS provider hostname”, paste, and Save.", 13f)
        button("Copy address & open settings") {
            val host = pick()
            (act.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager).setPrimaryClip(ClipData.newPlainText("Private DNS", host))
            toast("Copied ${host}. Open Private DNS, choose “hostname”, paste, Save.")
            try { act.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS)) } catch (e: Exception) { act.startActivity(Intent(Settings.ACTION_SETTINGS)) }
        }
        p("Note: ads served from the same servers as the content (e.g. YouTube video ads) cannot be blocked by DNS. If an app or site breaks, switch Private DNS to Off or Automatic.", 12f)
    }

    private fun renderClean() = ui.card {
        caption("Safe clean")
        h("Free up hidden space")
        if (!hasAllFiles()) {
            p("Allow “All files access” first, so ShotSort can see junk files in your storage.")
            button("Open permission screen") {
                try { act.startActivity(Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION, Uri.parse("package:${act.packageName}"))) }
                catch (e: Exception) { act.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)) }
            }
            return@card
        }
        val status: TextView = p(lastScan?.let { summary(it) } ?: "Scan finds thumbnail caches, logs and leftovers, empty folders, old installer files and duplicate photos. Nothing is deleted until you confirm.")
        val boxes = LinkedHashMap<SafeClean.Kind, CheckBox>()
        lastScan?.let { s ->
            for (k in SafeClean.Kind.values()) if (s.count(k) > 0)
                boxes[k] = check("${k.label}: ${s.count(k)} · ${DeviceInfo.human(s.bytes(k))}\n${k.explain}", k.safeByDefault)
            if (s.dupFiles > 0) p("Duplicates: ${s.dupFiles} extra copies in ${s.dupGroups} groups (${DeviceInfo.human(s.dupBytes)}). Shown for review only; ShotSort never deletes your photos or documents.", 12f)
        }
        button(if (lastScan == null) "Scan now" else "Scan again", outlined = lastScan != null) {
            status.text = "Scanning…"
            act.lifecycleScope.launch {
                val rules = Exclusions.parse(Prefs(act).exclusions)
                val s = withContext(Dispatchers.IO) { SafeClean.scan(FileOps.root, rules) }
                lastScan = s; (act as? MainActivity)?.let { it.recreateTab() }
            }
        }
        lastScan?.takeIf { it.items.isNotEmpty() }?.let { s ->
            button("Clean selected") {
                val chosen = boxes.filter { it.value.isChecked }.keys
                val items = s.items.filter { it.kind in chosen }
                if (items.isEmpty()) { toast("Nothing selected."); return@button }
                MaterialAlertDialogBuilder(act).setTitle("Delete ${items.size} item(s)?")
                    .setMessage("Frees about ${DeviceInfo.human(items.sumOf { it.bytes })}. Only the selected junk files are deleted. No app is touched.")
                    .setPositiveButton("Delete") { _, _ ->
                        act.lifecycleScope.launch {
                            val rules = Exclusions.parse(Prefs(act).exclusions)
                            val log = File(Locations(FileOps.root.absolutePath).reportDir, "Cleaner Log.txt")
                            val r = withContext(Dispatchers.IO) { SafeClean.delete(FileOps.root, items, rules, log) }
                            toast("Cleaned ${r.deleted} item(s), freed ${DeviceInfo.human(r.freed)}." + if (r.skipped > 0) " ${r.skipped} skipped for safety." else "")
                            lastScan = null; (act as? MainActivity)?.recreateTab()
                        }
                    }.setNegativeButton("Cancel", null).show()
            }
        }
    }

    private fun summary(s: SafeClean.Scan) = "Found ${DeviceInfo.human(s.items.sumOf { it.bytes })} of junk in ${s.items.size} item(s). Select what to clean:"
}

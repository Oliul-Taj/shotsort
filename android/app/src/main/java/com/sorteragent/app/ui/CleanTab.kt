package com.sorteragent.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.os.Build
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
import com.sorteragent.app.data.DeepClean
import com.sorteragent.app.data.Protection
import com.sorteragent.app.data.Store
import com.sorteragent.app.data.StorageAccess
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** "Clean & Ad Shield" tab: safe junk scan (never touches apps) + no-root, system-wide ad blocking via Private DNS. */
class CleanTab(private val act: AppCompatActivity, private val ui: Ui) {
    private fun hasAllFiles() = StorageAccess.hasStorageAccess(act)
    private fun toast(s: String) = Toast.makeText(act, s, Toast.LENGTH_LONG).show()

    companion object {
        val DNS = listOf(
            Triple("dns.adguard-dns.com", "AdGuard DNS", "Blocks ads and trackers in apps and browsers (recommended)."),
            Triple("adblock.dns.mullvad.net", "Mullvad Ad-block DNS", "Blocks ads and trackers, no logging."),
            Triple("dns.quad9.net", "Quad9", "Blocks malware and phishing sites only (not ads)."),
        )
        private var lastScan: SafeClean.Scan? = null
        private var lastDeep: DeepClean.Scan? = null
        private var lastFindings: List<Protection.Finding>? = null
    }

    fun render() {
        ui.caption("ShotSort · Clean & Ad Shield")
        ui.title("Clean & Ad Shield")
        renderAdShield()
        renderClean()
        renderDeep()
        renderProtection()
        ui.card {
            h("Deep clean of all app caches")
            p("Android only lets the system clear other apps' caches. Use Android's own storage cleaner, or the ShotSort PC cleaner (USB/Wi-Fi adb) for a one-click deep clean of every app cache. Apps, logins and data always stay.")
            button("Open Android storage settings", outlined = true) {
                try { act.startActivity(Intent(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)) } catch (e: Exception) { act.startActivity(Intent(Settings.ACTION_SETTINGS)) }
            }
        }
        ui.card {
            caption("Safety promise")
            p("ShotSort never uninstalls or clears any app. Cleaning does not disable apps. The Protection scan disables a user app only after you confirm that finding, and Unblock reverses it. Cleaning only deletes junk files inside your storage after you confirm, and every delete is listed in Documents/Sorter Report/Cleaner Log.txt.", 13f)
        }
    }

    private fun privateDns(): String? = try {
        run {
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
            p("Allow storage access first, so ShotSort can see junk files in your storage.")
            button(StorageAccess.buttonLabel()) { StorageAccess.requestStorageAccess(act) }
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

    /** Deep clean: preview first, tick categories, confirm, then delete. Duplicate groups always keep one copy. */
    private fun renderDeep() = ui.card {
        caption("Deep clean")
        h("Duplicates, near-duplicates, caches, large old files")
        if (!hasAllFiles()) {
            p("Allow storage access first.")
            button(StorageAccess.buttonLabel()) { StorageAccess.requestStorageAccess(act) }
            return@card
        }
        val s = lastDeep
        if (s == null) p("Scan shows what can be freed. Nothing is deleted until you tick categories and confirm.")
        else p("Can free up to ${DeviceInfo.human(s.items.sumOf { it.bytes })} in ${s.items.size} item(s). Tick what to delete:")
        val boxes = LinkedHashMap<DeepClean.Kind, CheckBox>()
        s?.let {
            for (k in DeepClean.Kind.values()) {
                val items = it.of(k)
                if (items.isEmpty()) continue
                boxes[k] = check("${k.label}: ${items.size} · ${DeviceInfo.human(it.bytes(k))}\n${k.explain}", k.safeByDefault)
                val preview = items.take(4).joinToString("\n") { i -> "  " + i.path.removePrefix(FileOps.root.absolutePath + "/") + " (" + DeviceInfo.human(i.bytes) + ")" }
                p(preview + if (items.size > 4) "\n  … and ${items.size - 4} more" else "", 11f)
            }
        }
        button(if (s == null) "Scan for space to free" else "Scan again", outlined = s != null) {
            act.lifecycleScope.launch {
                toast("Scanning…")
                val rules = Exclusions.parse(Prefs(act).exclusions)
                lastDeep = withContext(Dispatchers.IO) { DeepClean.scan(FileOps.root, rules) }
                (act as? MainActivity)?.recreateTab()
            }
        }
        if (s != null && s.items.isNotEmpty()) button("Delete selected") {
            val chosen = boxes.filter { it.value.isChecked }.keys
            val items = s.items.filter { it.kind in chosen }
            if (items.isEmpty()) { toast("Nothing selected."); return@button }
            val userFiles = items.count { it.kind != DeepClean.Kind.CACHE }
            MaterialAlertDialogBuilder(act).setTitle("Delete ${items.size} item(s)?")
                .setMessage("Frees about ${DeviceInfo.human(items.sumOf { it.bytes })}.\n" +
                    chosen.joinToString("\n") { k -> "• ${k.label}: ${items.count { it.kind == k }}" } +
                    (if (userFiles > 0) "\n\n\$userFiles of these are your own files (duplicates, screenshots or large files). Deleted files cannot be brought back from ShotSort." else "") +
                    "\n\nEvery deletion is written to Documents/Sorter Report/Cleaner Log.txt.")
                .setPositiveButton("Delete") { _, _ ->
                    act.lifecycleScope.launch {
                        val rules = Exclusions.parse(Prefs(act).exclusions)
                        val log = File(Locations(FileOps.root.absolutePath).reportDir, "Cleaner Log.txt")
                        val r = withContext(Dispatchers.IO) { DeepClean.delete(FileOps.root, items, rules, log) }
                        val msg = "Deep clean: deleted ${r.deleted} item(s), freed ${DeviceInfo.human(r.freed)}." + if (r.skipped > 0) " ${r.skipped} skipped for safety." else ""
                        withContext(Dispatchers.IO) { Store(act).addHistory("ShotSort: deep clean finished", msg) }
                        withContext(Dispatchers.IO) { Store(act).addLedger("Clean (deep)", cleaned = r.deleted, freed = r.freed) }
                        toast(msg)
                        lastDeep = null; (act as? MainActivity)?.recreateTab()
                    }
                }.setNegativeButton("Cancel", null).show()
        }
    }

    /** Protection: tracking / spyware / unknown-installer scan. Read-only until the user confirms a block. */
    private fun renderProtection() = ui.card {
        caption("Protection")
        h("Tracking, spyware and unknown apps")
        val list = lastFindings
        if (list == null) p("Checks installed apps for spyware names, accessibility or device-admin control, overlay and notification access from unknown installers, and browser or AI apps that may send usage data. Nothing is changed until you confirm.")
        else if (list.isEmpty()) p("No suspicious apps found.")
        else p("${list.size} app(s) to review. High risk first.")
        button(if (list == null) "Scan apps" else "Scan apps again", outlined = list != null) {
            act.lifecycleScope.launch {
                toast("Scanning apps…")
                lastFindings = withContext(Dispatchers.IO) { Protection.scan(act) }
                (act as? MainActivity)?.recreateTab()
            }
        }
        list?.forEach { f ->
            val tag = when (f.level) { Protection.Level.HIGH -> "High"; Protection.Level.WARN -> "Review"; Protection.Level.INFO -> "Info" }
            p("$tag · ${f.label}" + if (!f.enabled) " (blocked)" else "", 15f)
            p(f.reasons.joinToString("\n") + "\nInstalled by: ${f.installer}\nInstalled: ${f.installedOn} · Updated: ${f.updatedOn}\n${f.pkg}", 12f)
            val isFile = f.pkg.startsWith("/")
            if (isFile) p("Found at: " + f.pkg.removePrefix(FileOps.root.absolutePath) + " · modified " + f.updatedOn, 12f)
            ui.row {
                if (isFile) button("Delete file", outlined = true) {
                    MaterialAlertDialogBuilder(act).setTitle("Delete " + f.label + "?")
                        .setMessage("Only this file is deleted, after you confirm. Nothing else is changed.")
                        .setPositiveButton("Delete") { _, _ ->
                            val ok = java.io.File(f.pkg).let { if (it.isDirectory) false else it.delete() }
                            Store(act).addHistory("ShotSort: protection", if (ok) "Deleted " + f.pkg else "Could not delete " + f.pkg)
                            toast(if (ok) "Deleted." else "Could not delete.")
                            lastFindings = null; (act as? MainActivity)?.recreateTab()
                        }.setNegativeButton("Cancel", null).show()
                }
                if (!isFile && f.enabled && f.level != Protection.Level.INFO) button("Block", outlined = true) {
                    MaterialAlertDialogBuilder(act).setTitle("Block ${f.label}?")
                        .setMessage("The app is disabled for this user. Its data and logins stay, and you can unblock it later. If Android does not allow this, ShotSort opens App info so you can disable it there.")
                        .setPositiveButton("Block") { _, _ ->
                            val err = Protection.block(act, f)
                            Store(act).addHistory("ShotSort: protection", if (err == null) "Blocked ${f.label} (${f.pkg})." else "Could not block ${f.label}: $err")
                            if (err == null) { toast("Blocked ${f.label}."); lastFindings = null; (act as? MainActivity)?.recreateTab() }
                            else { toast(err); appInfo(f.pkg) }
                        }.setNegativeButton("Cancel", null).show()
                }
                if (!isFile && !f.enabled) button("Unblock", outlined = true) {
                    toast(if (Protection.unblock(act, f.pkg)) "Unblocked ${f.label}." else "Could not unblock. Use App info.")
                    lastFindings = null; (act as? MainActivity)?.recreateTab()
                }
                if (!isFile) button("App info", outlined = true) { appInfo(f.pkg) }
            }
        }
    }

    private fun appInfo(pkg: String) {
        try { act.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.parse("package:$pkg"))) } catch (e: Exception) { toast("Could not open App info.") }
    }
}

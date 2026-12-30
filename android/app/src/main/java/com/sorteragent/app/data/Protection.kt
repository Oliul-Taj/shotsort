package com.sorteragent.app.data

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.AppOpsManager
import android.app.admin.DevicePolicyManager
import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Build
import android.view.accessibility.AccessibilityManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Protection scan for the Clean tab: tracking / telemetry apps, accessibility, screen-capture or device-admin abuse,
 * unknown installers and spyware indicators.
 *
 * Rules are data (see [Rules]) so the lists can be updated when the pc-cleanup protection module changes.
 * The scan only reads. Blocking = disabling the app for this user (reversible with Unblock), only after the user confirms.
 * System apps are never disabled by ShotSort; the user is sent to App info instead.
 */
object Protection {
    object Rules {
        /** Known stalkerware / spyware package prefixes (public indicator lists). */
        val SPYWARE_PREFIXES = listOf(
            "com.mspy.", "com.spyzie.", "com.flexispy.", "com.retina.", "com.thetruthspy.", "com.cocospy.", "com.spyic.",
            "com.hoverwatch.", "com.mobistealth.", "com.spyera.", "com.xnspy.", "com.trackview.", "com.phonesheriff.",
            "com.ikeymonitor.", "com.spy24.", "com.easemon.", "com.umobix.", "com.minspy.", "com.spybubble.", "com.neatspy.",
            "com.kidsguard.", "com.clevguard.", "com.fonewatcher.", "com.mobilespy.",
        )
        /** Name hints for tracking / monitoring apps. */
        val TRACKER_HINTS = listOf("telemetry", "tracker", "spyware", "keylog", "stalkerware")
        /** Installers considered known stores. Anything else that installed a user app is "unknown source". */
        val KNOWN_INSTALLERS = setOf(
            "com.android.vending", "com.google.android.packageinstaller", "com.android.packageinstaller", "com.google.android.apps.restore",
            "com.xiaomi.mipicks", "com.xiaomi.market", "com.amazon.venezia", "com.sec.android.app.samsungapps", "com.huawei.appmarket",
            "com.oppo.market", "com.heytap.market", "com.vivo.appstore", "com.bbk.appstore", "org.fdroid.fdroid", "com.aurora.store",
        )
        val BROWSERS = setOf("com.android.chrome", "com.chrome.beta", "org.mozilla.firefox", "com.microsoft.emmx", "com.brave.browser",
            "com.opera.browser", "com.opera.mini.native", "com.mi.globalbrowser", "com.android.browser", "com.sec.android.app.sbrowser",
            "com.duckduckgo.mobile.android", "com.UCMobile.intl", "com.vivaldi.browser", "com.kiwibrowser.browser")
        val AI_APPS = setOf("com.openai.chatgpt", "com.google.android.apps.bard", "com.google.android.apps.gemini", "com.anthropic.claude",
            "com.microsoft.copilot", "ai.perplexity.app.android", "com.deepseek.chat", "com.xai.grok", "ai.x.grok")
    }

    /** Rules read from assets/protect-rules.json, the same file pc-cleanup uses. Falls back to the built-in lists. */
    class Loaded(val keywords: List<String>, val permissions: List<String>, val remote: List<Pair<String, String>>,
                 val badDomains: List<String>, val badExtIds: List<Pair<String, String>>, val folderRegex: Regex, val version: String)
    @Volatile private var loaded: Loaded? = null
    fun rules(ctx: Context): Loaded = loaded ?: synchronized(this) {
        loaded ?: run {
            val l = try {
                val o = org.json.JSONObject(ctx.assets.open("protect-rules.json").bufferedReader().use { it.readText() })
                val pi = o.optJSONObject("phone_indicators")
                fun arr(a: org.json.JSONArray?) = if (a == null) emptyList() else (0 until a.length()).map { a.getString(it) }
                val remote = o.optJSONArray("remote_access_tools").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it).let { j -> j.getString("name") to j.getString("match").lowercase() } } }
                val doms = o.optJSONArray("bad_domains").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it).getString("domain").lowercase() } }
                val exts = o.optJSONArray("malicious_extensions").let { a -> if (a == null) emptyList() else (0 until a.length()).map { a.getJSONObject(it).let { j -> j.getString("id") to j.optString("name") } } }
                Loaded((Rules.TRACKER_HINTS + arr(pi?.optJSONArray("suspicious_package_keywords")).map { it.lowercase() }).distinct(),
                    arr(pi?.optJSONArray("suspicious_permissions")), remote, doms, exts,
                    Regex(o.optString("suspicious_folder_regex", "^[0-9a-f]{7,16}\$")), o.optString("version", "?"))
            } catch (e: Exception) {
                Loaded(Rules.TRACKER_HINTS, emptyList(), emptyList(), emptyList(), emptyList(), Regex("^[0-9a-f]{7,16}\$"), "built-in")
            }
            loaded = l; l
        }
    }

    enum class Level { INFO, WARN, HIGH }

    data class Finding(
        val pkg: String, val label: String, val level: Level, val reasons: List<String>,
        val installer: String, val installedOn: String, val updatedOn: String, val system: Boolean, val enabled: Boolean,
    )

    private fun installerOf(pm: PackageManager, pkg: String): String = try {
        if (Build.VERSION.SDK_INT >= 30) {
            val i = pm.getInstallSourceInfo(pkg)
            i.installingPackageName ?: i.initiatingPackageName ?: "unknown (sideloaded or preinstalled)"
        } else {
            @Suppress("DEPRECATION") pm.getInstallerPackageName(pkg) ?: "unknown (sideloaded or preinstalled)"
        }
    } catch (e: Exception) { "unknown" }

    private fun date(ms: Long) = SimpleDateFormat("d MMM yyyy", Locale.getDefault()).format(Date(ms))

    fun scan(ctx: Context): List<Finding> {
        val pm = ctx.packageManager
        val out = ArrayList<Finding>()
        val accessibility = try {
            (ctx.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager)
                .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                .mapNotNull { it.resolveInfo?.serviceInfo?.packageName }.toSet()
        } catch (e: Exception) { emptySet() }
        val admins = try {
            (ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager).activeAdmins?.map { it.packageName }?.toSet() ?: emptySet()
        } catch (e: Exception) { emptySet() }
        val appOps = ctx.getSystemService(Context.APP_OPS_SERVICE) as AppOpsManager
        val R = rules(ctx)

        for (pi in pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)) {
            val ai = pi.applicationInfo ?: continue
            val pkg = pi.packageName
            if (pkg == ctx.packageName) continue
            val system = (ai.flags and ApplicationInfo.FLAG_SYSTEM) != 0 && (ai.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) == 0
            val reasons = ArrayList<String>(); var level = Level.INFO
            val low = pkg.lowercase()

            if (Rules.SPYWARE_PREFIXES.any { low.startsWith(it) }) { reasons += "Matches a known spyware / stalkerware package name"; level = Level.HIGH }

            val perms = pi.requestedPermissions?.toSet() ?: emptySet()
            val installer = installerOf(pm, pkg)
            val unknownInstaller = !system && installer !in Rules.KNOWN_INSTALLERS
            if (pkg in accessibility && !system) {
                reasons += "Accessibility service is ON: it can read the screen and act for you"
                level = if (unknownInstaller || level == Level.HIGH) Level.HIGH else Level.WARN
            }
            if (pkg in admins && !system) {
                reasons += "Device admin is active: it can lock the phone and resist uninstall"
                level = if (unknownInstaller || level == Level.HIGH) Level.HIGH else Level.WARN
            }
            if (!system && unknownInstaller && "android.permission.SYSTEM_ALERT_WINDOW" in perms && allowed(appOps, "android:system_alert_window", ai)) {
                reasons += "Can draw over other apps and was installed from an unknown source"; if (level == Level.INFO) level = Level.WARN
            }
            if (!system && unknownInstaller && "android.permission.BIND_NOTIFICATION_LISTENER_SERVICE" in perms) {
                reasons += "Can read notifications and was installed from an unknown source"; if (level == Level.INFO) level = Level.WARN
            }
            if (!system && R.keywords.any { low.contains(it) } && reasons.none { it.startsWith("Matches") }) {
                reasons += "Name suggests tracking, monitoring or spyware"; if (level == Level.INFO) level = Level.WARN
            }
            R.remote.firstOrNull { low.contains(it.second) }?.let { (name, _) ->
                reasons += "Remote-access / screen-sharing tool (${name})" + if (unknownInstaller && !system) ", installed from an unknown source" else ""
                if (!system && unknownInstaller) level = Level.HIGH else if (level == Level.INFO) level = Level.WARN
            }
            if (!system && unknownInstaller) {
                val risky = R.permissions.filter { it in perms && it != "android.permission.RECEIVE_BOOT_COMPLETED" }
                if (risky.size >= 3) {
                    reasons += "Installed from an unknown source and asks for ${risky.size} sensitive permissions: " + risky.joinToString(", ") { it.substringAfterLast('.') }
                    if (level == Level.INFO) level = Level.WARN
                }
            }
            if (reasons.isEmpty() && unknownInstaller && pi.firstInstallTime > 0 && !ai.enabled) {
                reasons += "Installed from an unknown source and currently disabled"
            }
            if (reasons.isEmpty() && (pkg in Rules.BROWSERS || pkg in Rules.AI_APPS)) {
                reasons += if (pkg in Rules.BROWSERS) "Browser: may send usage and crash data to its maker" else "AI app: may keep usage data on its servers"
            }
            if (reasons.isEmpty()) continue
            out += Finding(pkg, pm.getApplicationLabel(ai).toString(), level, reasons, installerLabel(pm, installer),
                date(pi.firstInstallTime), date(pi.lastUpdateTime), system, ai.enabled)
        }
        out += fileFindings(R)
        return out.sortedWith(compareByDescending<Finding> { it.level.ordinal }.thenBy { it.label.lowercase() })
    }

    /**
     * Shared-storage checks from the same rules: known stealer domains or extension ids inside scripts/configs in Download
     * and Documents, and hidden hex-named folders. Read-only; nothing is blocked ahead of time, only real matches are listed.
     */
    private fun fileFindings(R: Loaded): List<Finding> {
        val out = ArrayList<Finding>()
        val root = FileOps.root
        val textExt = setOf("ps1", "bat", "cmd", "js", "vbs", "json", "txt", "sh", "py", "crx")
        for (top in listOf("Download", "Documents")) {
            val d = java.io.File(root, top)
            if (!d.isDirectory) continue
            d.walkTopDown().maxDepth(3).filter { it.isFile && it.length() < 5_000_000 }.forEach { f ->
                val n = f.name.lowercase()
                for ((id, name) in R.badExtIds) if (n.contains(id)) out += Finding(f.absolutePath, f.name, Level.HIGH,
                    listOf("File matches a known malicious browser extension: ${name}"), "file in ${top}", date(f.lastModified()), date(f.lastModified()), false, true)
                if (f.extension.lowercase() in textExt) {
                    val t = try { f.readText() } catch (e: Exception) { "" }
                    val hit = R.badDomains.firstOrNull { t.contains(it) }
                    if (hit != null) out += Finding(f.absolutePath, f.name, Level.HIGH, listOf("Contains the known stealer domain ${hit}"),
                        "file in ${top}", date(f.lastModified()), date(f.lastModified()), false, true)
                }
            }
        }
        root.listFiles()?.filter { it.isDirectory && R.folderRegex.matches(it.name) }?.forEach { f ->
            out += Finding(f.absolutePath, f.name, Level.WARN, listOf("Hidden-looking folder with a random hex name in shared storage"),
                "folder in storage", date(f.lastModified()), date(f.lastModified()), false, true)
        }
        return out
    }

    val isFileFinding: (Finding) -> Boolean = { it.pkg.startsWith("/") }

    private fun allowed(ops: AppOpsManager, op: String, ai: ApplicationInfo): Boolean = try {
        @Suppress("DEPRECATION")
        ops.checkOpNoThrow(op, ai.uid, ai.packageName) == AppOpsManager.MODE_ALLOWED
    } catch (e: Exception) { false }

    private fun installerLabel(pm: PackageManager, installer: String): String = try {
        if (installer.contains(' ')) installer else pm.getApplicationLabel(pm.getApplicationInfo(installer, 0)).toString() + " (" + installer + ")"
    } catch (e: Exception) { installer }

    /** Disables a user app for this user. Returns null on success, otherwise why it failed. */
    fun block(ctx: Context, f: Finding): String? {
        if (f.system) return "System app: ShotSort does not disable system apps. Use App info, then Disable."
        return try {
            ctx.packageManager.setApplicationEnabledSetting(f.pkg, PackageManager.COMPONENT_ENABLED_STATE_DISABLED_USER, 0); null
        } catch (e: Exception) { "Android did not allow ShotSort to disable this app (${e.javaClass.simpleName}). Use App info, then Disable." }
    }

    fun unblock(ctx: Context, pkg: String): Boolean = try {
        ctx.packageManager.setApplicationEnabledSetting(pkg, PackageManager.COMPONENT_ENABLED_STATE_DEFAULT, 0); true
    } catch (e: Exception) { false }
}

package com.sorteragent.app.data

import android.content.Context
import com.sorteragent.app.core.Exclusions
import com.sorteragent.app.core.Gemini
import com.sorteragent.app.core.ScheduleSpec

/** Every user choice lives here; onboarding sets them and Settings can change all of them later. */
class Prefs(ctx: Context) {
    private val sp = ctx.getSharedPreferences("sorter_agent", Context.MODE_PRIVATE)
    private fun s(k: String, d: String) = sp.getString(k, d) ?: d
    private fun put(k: String, v: String) = sp.edit().putString(k, v).apply()
    private fun b(k: String, d: Boolean) = sp.getBoolean(k, d)
    private fun putB(k: String, v: Boolean) = sp.edit().putBoolean(k, v).apply()

    var onboarded: Boolean get() = b("onboarded", false); set(v) = putB("onboarded", v)
    var userName: String get() = s("userName", ""); set(v) = put("userName", v.trim())
    var deviceName: String get() = s("deviceName", ""); set(v) = put("deviceName", v.trim())

    /** false = copy (default, originals stay), true = move. */
    var moveFiles: Boolean get() = b("move", false); set(v) = putB("move", v)
    var screenshotFolders: String get() = s("shotFolders", "DCIM/Screenshots\nPictures/Screenshots"); set(v) = put("shotFolders", v)
    var scanCamera: Boolean get() = b("scanCamera", true); set(v) = putB("scanCamera", v)
    var cameraFolders: String get() = s("camFolders", "DCIM/Camera"); set(v) = put("camFolders", v)
    var exclusions: String get() = s("exclusions", Exclusions.DEFAULT_RULES.joinToString("\n")); set(v) = put("exclusions", v)
    var batchLimit: Int get() = sp.getInt("batch", 400); set(v) = sp.edit().putInt("batch", v.coerceIn(20, 5000)).apply()

    /** AI (pass 2) mode: "off" (default), "ask" (notify after the offline pass), "auto" (run right after the offline pass). */
    var aiMode: String get() = s("aiMode", "off"); set(v) = put("aiMode", v)
    var geminiKey: String get() = s("geminiKey", ""); set(v) = put("geminiKey", v.trim())
    var geminiModel: String get() = s("geminiModel", Gemini.DEFAULT_MODEL); set(v) = put("geminiModel", v.trim().ifEmpty { Gemini.DEFAULT_MODEL })
    /** Advanced/testing only (not shown in the UI): API base URL. */
    val geminiBase: String get() = s("geminiBase", Gemini.DEFAULT_BASE)
    var aiMaxPerRun: Int get() = sp.getInt("aiMax", 60); set(v) = sp.edit().putInt("aiMax", v.coerceIn(1, 500)).apply()
    val aiAllowed get() = aiMode != "off" && aiKeyReady

    var schedule: ScheduleSpec get() = ScheduleSpec.decode(sp.getString("schedule", null)); set(v) = put("schedule", v.encode())

    var whatsappEnabled: Boolean get() = b("wa", false); set(v) = putB("wa", v)
    var whatsappFolders: String
        get() = s("waFolders", "Android/media/com.whatsapp/WhatsApp/Media\nWhatsApp/Media\nAndroid/media/com.whatsapp.w4b/WhatsApp Business/Media")
        set(v) = put("waFolders", v)
    var whatsappNeverTouch: String get() = s("waNever", ""); set(v) = put("waNever", v)

    var lastRunMs: Long get() = sp.getLong("lastRun", 0); set(v) = sp.edit().putLong("lastRun", v).apply()
    var lastRunSummary: String get() = s("lastSummary", "Not run yet."); set(v) = put("lastSummary", v)

    /** "system" (follow the phone), "light" or "dark". */
    var themeMode: String get() = s("theme", "system"); set(v) = put("theme", v)
    /** First-run flow finished (scan shown and the user chose to sort or not). */
    var firstFlowDone: Boolean get() = b("firstFlow", false); set(v) = putB("firstFlow", v)
    /** Date of the first scan/sort, shown as "Operating since". */
    var operatingSince: Long get() = sp.getLong("since", 0); set(v) = sp.edit().putLong("since", v).apply()
    fun markStart() { if (operatingSince == 0L) operatingSince = System.currentTimeMillis() }

    /** AI provider for unsorted items: "gemini" or "custom" (any OpenAI-compatible endpoint). */
    var aiProvider: String get() = s("aiProvider", "gemini"); set(v) = put("aiProvider", v)
    var customBase: String get() = s("customBase", ""); set(v) = put("customBase", v.trim().trimEnd('/'))
    var customKey: String get() = s("customKey", ""); set(v) = put("customKey", v.trim())
    var customModel: String get() = s("customModel", ""); set(v) = put("customModel", v.trim())
    val customReady get() = customBase.startsWith("https://") && customKey.isNotBlank() && customModel.isNotBlank()
    val aiKeyReady get() = if (aiProvider == "custom") customReady else geminiKey.isNotBlank()

    fun lines(s: String) = s.lines().map { it.trim().trim('/') }.filter { it.isNotEmpty() && !it.contains("..") && !it.startsWith("#") }
    fun allSourceFolders(): List<String> = lines(screenshotFolders) + if (scanCamera) lines(cameraFolders) else emptyList()
}

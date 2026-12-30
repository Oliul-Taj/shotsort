package com.sorteragent.app.ui

import android.content.Intent
import android.os.Bundle
import android.widget.CheckBox
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import com.sorteragent.app.core.Exclusions
import com.sorteragent.app.core.Gemini
import com.sorteragent.app.core.Locations
import com.sorteragent.app.core.ScheduleSpec
import com.sorteragent.app.data.FileOps
import com.sorteragent.app.data.Identity
import com.sorteragent.app.data.Prefs
import com.sorteragent.app.work.Scheduler
import java.util.Calendar

/** All options. Onboarding shows the same form once (with an intro); every choice can be changed here later. */
open class SettingsActivity : AppCompatActivity() {
    open val onboarding = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pr = Prefs(this); val ui = Ui(this)
        val loc = Locations(FileOps.root.absolutePath)
        ui.title(if (onboarding) "Welcome — let's set up your Sorter Agent" else "Settings")
        if (onboarding) ui.card {
            p("I sort your screenshots and camera photos by topic, fully offline, and keep a report of everything I do. " +
                "Every option below can be changed later in Settings.")
            h("Where I keep things")
            loc.guide(pr.allSourceFolders()).forEach { (k, v) -> p("• $k:\n   ${v.replace("\n", "\n   ")}") }
            p("Photos of people stay where they are. Private and banking folders are never opened. Nothing is deleted without your approval.")
        }

        lateinit var user: android.widget.EditText; lateinit var device: android.widget.EditText
        ui.card {
            h("Your name and device")
            p("The app calls itself “<your name> - <device name> Sorter Agent”.")
            user = edit("Your name", Identity.user(this@SettingsActivity))
            device = edit("Device name", Identity.device(this@SettingsActivity))
        }

        lateinit var mode: () -> String
        ui.card {
            h("Copy or move?")
            mode = radios(listOf("copy" to "Copy (recommended): originals stay, a sorted copy is added",
                "move" to "Move: files go into the sorted folders (saves space)"), if (pr.moveFiles) "move" else "copy")
            p("Sorted files go into a separate “sorted” folder inside each source folder, e.g. DCIM/Screenshots/sorted/<Topic> and DCIM/Camera/sorted/<Topic>.", 12f)
        }

        lateinit var shots: android.widget.EditText; lateinit var cam: CheckBox; lateinit var camF: android.widget.EditText
        ui.card {
            h("Folders to scan")
            p("Screenshot folders (one per line, inside internal storage):", 13f)
            shots = edit("DCIM/Screenshots", pr.screenshotFolders, multi = true)
            cam = check("Also sort camera photos (only ones with readable notes/notices/slides; people photos stay)", pr.scanCamera)
            camF = edit("DCIM/Camera", pr.cameraFolders, multi = true)
        }

        lateinit var excl: android.widget.EditText
        ui.card {
            h("Never-touch folders")
            p("One per line. “Personal” = any folder named Personal · “*bank*” = any folder whose name contains bank · “Pictures/Banking” = that folder. Hidden folders and banking apps' screenshots are always skipped.", 12f)
            excl = edit("Folders never opened", pr.exclusions, multi = true)
            button("Reset to defaults", outlined = true) { excl.setText(Exclusions.DEFAULT_RULES.joinToString("\n")) }
        }

        lateinit var theme: () -> String
        ui.card {
            h("Appearance")
            theme = radios(listOf("system" to "Follow the phone setting", "light" to "Day (light)", "dark" to "Night (dark)"), pr.themeMode)
        }
        ui.card {
            h("AI key for unsorted items")
            p(if (pr.aiKeyReady) "An AI key is saved on this phone (" + (if (pr.aiProvider == "custom") "custom API" else "Gemini") + ")." else "No AI key saved.", 13f)
            button("Set up or change the AI key", outlined = true) { startActivity(Intent(this@SettingsActivity, AiSetupActivity::class.java)) }
        }

        lateinit var ai: () -> String; lateinit var key: android.widget.EditText; lateinit var model: android.widget.EditText
        ui.card {
            h("AI help for unclear items (optional)")
            p("Pass 1 is always fully offline. Items it is unsure about go to sorted/Unclear. Only AFTER everything else is sorted, " +
                "and only if you allow it here with your own Gemini API key, those unclear screenshots are sent to Gemini Flash-Lite to read their text precisely; " +
                "then they are re-sorted and the existing report rows are updated. WhatsApp files, banking items and camera photos are never sent.", 12f)
            ai = radios(listOf("off" to "Off — offline only (default)", "ask" to "Ask me after each run", "auto" to "Automatically after each run"), pr.aiMode)
            key = edit("Gemini API key (from aistudio.google.com)", pr.geminiKey, password = true)
            model = edit("Model", pr.geminiModel)
        }

        lateinit var schedOn: CheckBox; lateinit var hour: android.widget.NumberPicker; lateinit var minute: android.widget.NumberPicker
        val dayBoxes = LinkedHashMap<Int, CheckBox>()
        ui.card {
            h("Schedule planner (optional)")
            val s = pr.schedule
            schedOn = check("Run automatically", s.enabled)
            row { label("Time"); hour = number(s.hour, 0, 23); label(":"); minute = number(s.minute, 0, 59) }
            p("Days (none ticked = every day):", 12f)
            val names = listOf(Calendar.MONDAY to "Mon", Calendar.TUESDAY to "Tue", Calendar.WEDNESDAY to "Wed", Calendar.THURSDAY to "Thu",
                Calendar.FRIDAY to "Fri", Calendar.SATURDAY to "Sat", Calendar.SUNDAY to "Sun")
            row { names.take(4).forEach { (d, n) -> dayBoxes[d] = check(n, d in s.days) } }
            row { names.drop(4).forEach { (d, n) -> dayBoxes[d] = check(n, d in s.days) } }
            p("On MIUI: Settings → Apps → Sorter Agent → Battery saver: No restrictions, and turn on Autostart, so scheduled runs aren't blocked.", 12f)
        }

        lateinit var wa: CheckBox; lateinit var waF: android.widget.EditText; lateinit var waNever: android.widget.EditText
        ui.card {
            h("WhatsApp duplicates (sensitive)")
            p("Finds only EXACT duplicates (same content, names ignored) of files sent more than once, keeps the newest copy and moves older copies to " +
                "${loc.rel(loc.holdRoot)}. Nothing is deleted until you approve the list. Chats are never read and WhatsApp files never leave the phone. " +
                "Note: an older copy moved away no longer opens from its old chat message (restore brings it back).", 12f)
            wa = check("Check WhatsApp media for duplicates", pr.whatsappEnabled)
            waF = edit("WhatsApp media folders", pr.whatsappFolders, multi = true)
            p("WhatsApp folders to never touch (one per line, e.g. Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Private):", 12f)
            waNever = edit("Never-touch WhatsApp folders", pr.whatsappNeverTouch, multi = true)
        }

        ui.button(if (onboarding) "Save and start" else "Save") {
            if (user.text.isBlank()) { Toast.makeText(this, "Please enter your name (it is used in the app's name and reports).", Toast.LENGTH_LONG).show(); user.requestFocus(); return@button }
            val u = user.text.toString().trim(); val dv = device.text.toString().trim()
            pr.userName = if (u == (Identity.detectedUser(this) ?: "")) "" else u      // keep auto-detect unless changed
            pr.deviceName = if (dv == Identity.detectedDevice(this)) "" else dv
            pr.moveFiles = mode() == "move"
            pr.screenshotFolders = shots.text.toString(); pr.scanCamera = cam.isChecked; pr.cameraFolders = camF.text.toString()
            pr.exclusions = excl.text.toString().ifBlank { Exclusions.DEFAULT_RULES.joinToString("\n") }
            pr.geminiKey = key.text.toString(); pr.geminiModel = model.text.toString().ifBlank { Gemini.DEFAULT_MODEL }
            pr.aiMode = if (ai() != "off" && pr.geminiKey.isBlank()) { Toast.makeText(this, "AI stays off until you enter a key.", Toast.LENGTH_LONG).show(); "off" } else ai()
            pr.schedule = ScheduleSpec(schedOn.isChecked, hour.value, minute.value, dayBoxes.filterValues { it.isChecked }.keys)
            pr.whatsappEnabled = wa.isChecked; pr.whatsappFolders = waF.text.toString(); pr.whatsappNeverTouch = waNever.text.toString()
            pr.onboarded = true
            if (theme() != pr.themeMode) { pr.themeMode = theme(); com.sorteragent.app.ShotSortApp.applyTheme(pr.themeMode) }
            Scheduler.apply(this)
            Toast.makeText(this, "Saved. Schedule: ${pr.schedule.describe()}", Toast.LENGTH_LONG).show()
            if (onboarding) startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
            finish()
        }
        ui.show()
    }
}

class OnboardingActivity : SettingsActivity() { override val onboarding = true }

package com.sorteragent.app.ui

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import com.sorteragent.app.core.Locations
import com.sorteragent.app.data.FileOps
import com.sorteragent.app.data.Identity
import com.sorteragent.app.data.Prefs

/** Help: exactly where sorted files and reports are kept, and how the agent works. */
class HelpActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pr = Prefs(this); val loc = Locations(FileOps.root.absolutePath); val ui = Ui(this)
        ui.title("Help — where are my files?")
        ui.p(Identity.agentName(this))
        ui.card {
            h("Where everything is kept (Files app → Internal storage)")
            loc.guide(pr.allSourceFolders()).forEach { (k, v) -> p("• $k:\n   ${v.replace("\n", "\n   ")}") }
        }
        ui.card {
            h("Reports")
            p("• Sorting Report.xlsx — one row per screenshot, or one row for a run of screenshots from the same video/post: date, phone location, sorted-to folder, source app, channel name, link if visible, topic, content summary, keywords. Sheets: Unclear queue, Summary (with your interest profile) and Where files are.")
            p("• Daily Logs/Sorter Log <date>.docx — what was done that day: files scanned, copied or moved, where each output went, unclear items, WhatsApp duplicates, errors.")
            p("Reports are rewritten after every run, even if a step fails.")
        }
        ui.card {
            h("How a run works")
            p("1. Offline pass: on-device text reading sorts everything it can into <source>/sorted/<Topic>. Unsure items go to sorted/Unclear. Photos of people stay where they are.")
            p("2. Optional AI pass: only after step 1, and only if you allowed it with your own Gemini key, the Unclear screenshots are read by Gemini Flash-Lite, re-sorted, and their report rows updated.")
            p("3. Optional WhatsApp check: exact duplicates go to holding; you approve the list before anything is deleted.")
            p("4. A notification sums up the run.")
        }
        ui.card {
            h("Privacy")
            p("Private, hidden and banking folders are never opened; banking-app screenshots are skipped. With no Gemini key the app never uses the internet. WhatsApp files and chats never leave the phone.")
        }
        ui.card {
            h("MIUI tips")
            p("For scheduled runs: Settings → Apps → Manage apps → Sorter Agent → Battery saver → No restrictions, and turn on Autostart. Allow notifications to get run summaries.")
        }
        ui.show()
    }
}

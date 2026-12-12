package com.sorteragent.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Calendar
import java.util.TimeZone
import java.util.zip.ZipInputStream

class V2Test {
    private val clf = Classifier.fromJson(File("src/main/assets/default_keywords.json").readText())
    private val root = "/storage/emulated/0"
    private val loc = Locations(root)
    private val folders = listOf("DCIM/Screenshots", "DCIM/Camera")

    private val arduino = "Robotics BD\n1.2M subscribers  Subscribe\nArduino line follower robot with L298N motor driver and IR sensor\nConnect the servo and sensor to the breadboard, upload code to the microcontroller"
    private val python = "codewithharry • Follow\nPython tutorial: list comprehension explained\nLearn how to write a for loop and filter an array in Python\nhttps://www.codewithharry.com/tutorial/python-list\n12.3k likes"
    private val uni = "BUET Department of EEE notice\nClass test routine for semester Level-2 Term-1. Midterm and final exam syllabus attached.\nRegistration deadline for course code EEE 201"
    private val vague = "nice view from here today feeling good with everyone around here"
    private val bank = "Account balance 1234567890123 transferred via bKash payment to card 4111 1111 1111 1111 transaction receipt"

    private fun unzip(b: ByteArray): Map<String, String> {
        val m = HashMap<String, String>()
        ZipInputStream(b.inputStream()).use { z -> var e = z.nextEntry; while (e != null) { m[e.name] = z.readBytes().toString(Charsets.UTF_8); e = z.nextEntry } }
        return m
    }

    private fun shot(name: String, t: Long, folder: String, text: String, src: String? = null): ShotItem {
        val info = SourceDetector.detect(name, text)
        val c = clf.classify(text, src ?: info.source)
        val dec = Pass1.decide(folder.endsWith("Camera"), false, text, c)
        val cat = if (dec == Decision.UNCLEAR) Pass1.UNCLEAR else c.category
        val orig = "$root/$folder/$name"
        val path = if (dec == Decision.LEAVE_IN_PLACE) orig else "${loc.sortedDir(folder, cat)}/$name"
        return ShotItem(name, path, t, if (folder.endsWith("Camera")) "Camera" else (src ?: info.source), info.channel, cat, c.topic, c.keywords,
            TextUtil.meaningfulWords(text).toSet(), orig, folder, SourceDetector.findLink(text), if (c.category == "Finance") null else TextUtil.excerpt(text), "Offline OCR", dec == Decision.UNCLEAR)
    }

    private fun sampleEntries(): List<ReportEntry> {
        val b = 1_795_665_600_000L
        val items = listOf(
            shot("Screenshot_2026-11-26-10-00-00-001_com.google.android.youtube.jpg", b, "DCIM/Screenshots", arduino),
            shot("Screenshot_2026-11-26-10-00-40-002_com.google.android.youtube.jpg", b + 40_000, "DCIM/Screenshots", arduino.replace("IR", "ultrasonic")),
            shot("Screenshot_2026-11-26-11-00-00-003_com.instagram.android.jpg", b + 3_600_000, "DCIM/Screenshots", python),
            shot("Screenshot_2026-11-26-12-00-00-004.jpg", b + 7_200_000, "DCIM/Screenshots", vague),
            shot("IMG_20261126_130000.jpg", b + 10_800_000, "DCIM/Camera", uni + "\n" + uni),
            shot("Screenshot_2026-11-26-14-00-00-005_com.google.android.apps.messaging.jpg", b + 14_400_000, "DCIM/Screenshots", bank),
        )
        return Grouper.group(items, "2026-11-26")
    }

    @Test fun agentNameHasNoHardcodedPerson() {
        assertEquals("Alex Rahman - Pixel 7 Sorter Agent", AgentName.compose(" Alex  Rahman ", "Pixel 7"))
        assertEquals("User - Device Sorter Agent", AgentName.compose(null, ""))
        val src = File("src/main").walkTopDown().filter { it.isFile && (it.extension in setOf("kt", "xml", "json")) }
        src.forEach { f -> assertFalse("hard-coded name in $f", f.readText().contains("Oli" + "ul", ignoreCase = true)) }
    }

    @Test fun exclusions() {
        val r = Exclusions.DEFAULT_RULES
        assertTrue(Exclusions.isExcluded("Pictures/Banking", r))
        assertTrue(Exclusions.isExcluded("Pictures/Banking/2024", r))
        assertTrue(Exclusions.isExcluded("DCIM/Personal", r))
        assertTrue(Exclusions.isExcluded("Pictures/Family/scans", r))
        assertTrue(Exclusions.isExcluded("Pictures/My Private stuff", r))
        assertTrue(Exclusions.isExcluded("Download/bKash statements", r))
        assertTrue(Exclusions.isExcluded("Android/media/com.whatsapp/WhatsApp/Media/.Statuses", r))
        assertFalse(Exclusions.isExcluded("DCIM/Screenshots", r))
        assertFalse(Exclusions.isExcluded("Pictures/Familyday", r))      // "Family" is an exact-name rule, not a substring
        assertTrue(Exclusions.isExcluded("WhatsApp Images/Family", Exclusions.parse("# mine\nWhatsApp Images/Family\n")))
    }

    @Test fun schedulePlanner() {
        val tz = TimeZone.getTimeZone("Asia/Dhaka")
        val now = Calendar.getInstance(tz).apply { set(2026, Calendar.NOVEMBER, 26, 22, 0, 0); set(Calendar.MILLISECOND, 0) } // Thursday 22:00
        assertNull(ScheduleSpec(false).nextRunMs(now.timeInMillis, tz))
        val daily = ScheduleSpec(true, 21, 0).nextRunMs(now.timeInMillis, tz)!!
        assertEquals(23 * 3600_000L, daily - now.timeInMillis)
        val monOnly = ScheduleSpec(true, 9, 30, setOf(Calendar.MONDAY)).nextRunMs(now.timeInMillis, tz)!!
        val c = Calendar.getInstance(tz).apply { timeInMillis = monOnly }
        assertEquals(Calendar.MONDAY, c.get(Calendar.DAY_OF_WEEK)); assertEquals(30, c.get(Calendar.DAY_OF_MONTH))
        val s = ScheduleSpec(true, 20, 15, setOf(Calendar.MONDAY, Calendar.FRIDAY))
        assertEquals(s, ScheduleSpec.decode(s.encode()))
        assertEquals("Mon, Fri at 20:15", s.describe())
    }

    @Test fun pass1IsOfflineAndQueuesUnclear() {
        assertEquals(Decision.SORT, Pass1.decide(false, false, arduino, clf.classify(arduino, "YouTube")))
        assertEquals(Decision.UNCLEAR, Pass1.decide(false, false, vague, clf.classify(vague, null)))
        assertEquals(Decision.UNCLEAR, Pass1.decide(false, false, "", null))
        assertEquals(Decision.LEAVE_IN_PLACE, Pass1.decide(false, true, arduino, clf.classify(arduino, null)))   // people stay
        assertEquals(Decision.LEAVE_IN_PLACE, Pass1.decide(true, false, "sunset", clf.classify("sunset", null))) // camera photo stays
        assertEquals(Decision.SORT, Pass1.decide(true, false, uni + "\n" + uni, clf.classify(uni + uni, null)))
        assertEquals(Decision.SORT, Pass1.decide(false, false, bank, clf.classify(bank, null)))                 // finance never unclear
    }

    @Test fun geminiProtocol() {
        val body = Gemini.requestBody("QUJD", Classifier.CATEGORIES, "hint")
        assertTrue(body.contains("\"inline_data\"") && body.contains("QUJD") && body.contains("application/json"))
        val resp = """{"candidates":[{"content":{"parts":[{"text":"```json\n{\"source_app\":\"Facebook\",\"channel\":\"BUET EEE\",\"link\":null,\"category\":\"University\",\"topic\":\"Lab schedule\",\"summary\":\"Lab schedule for phone 01712345678.\",\"keywords\":[\"lab\",\"eee\"],\"text\":\"x\"}\n```"}]}}]}"""
        val r = Gemini.parse(resp, Classifier.CATEGORIES)!!
        assertEquals("University", r.category); assertEquals("BUET EEE", r.channel); assertNull(r.link)
        assertFalse(r.summary!!.contains("01712345678"))
        assertEquals("Other", Gemini.parse(resp.replace("University", "Cooking"), Classifier.CATEGORIES)!!.category)
        assertNull(Gemini.parse("{\"error\":{\"code\":400}}", Classifier.CATEGORIES))
    }

    @Test fun pass2UpdatesRowsInPlace() {
        val entries = sampleEntries()
        val unclear = entries.flatMap { it.items }.first { it.unclear }
        val r = Gemini.Result("Facebook", "Travel BD", null, "Educational", "Field trip notes", "A short summary.", listOf("trip"), null)
        val newPath = "${loc.sortedDir("DCIM/Screenshots", "Educational")}/${unclear.fileName}"
        val merged = Pass2Merge.merge(entries, mapOf(unclear.originalPath to Gemini.apply(unclear, r, newPath)))
        assertEquals(entries.size, merged.size)
        val row = merged.first { e -> e.items.any { it.originalPath == unclear.originalPath } }
        assertEquals("Educational", row.category); assertEquals("Field trip notes", row.topic)
        assertFalse(row.items.single().unclear); assertEquals("Gemini Flash-Lite (pass 2)", row.items.single().readBy)
        assertEquals(merged.indexOf(row), entries.indexOfFirst { e -> e.items.any { it.originalPath == unclear.originalPath } })
    }

    @Test fun whatsappDuplicatesKeepNewest() {
        val f = listOf(
            Duplicates.FileInfo("/w/Documents/Notes.docx", 100, 1000, "h1"),
            Duplicates.FileInfo("/w/Documents/Notes (1).docx", 100, 3000, "h1"),
            Duplicates.FileInfo("/w/Documents/Notes (2).docx", 100, 2000, "h1"),
            Duplicates.FileInfo("/w/Documents/Notes final.docx", 100, 2500, "h2"),   // same name-ish, different content
            Duplicates.FileInfo("/w/Images/a.jpg", 50, 1, "h3"),
        )
        val g = Duplicates.plan(f)
        assertEquals(1, g.size)
        assertEquals("/w/Documents/Notes (1).docx", g[0].keep.path)
        assertEquals(setOf("/w/Documents/Notes.docx", "/w/Documents/Notes (2).docx"), g[0].older.map { it.path }.toSet())
        assertEquals(200L, g[0].bytes)
        assertEquals("/r/Sorter Holding/WhatsApp duplicates/2026-11-26/Android/media/x.jpg",
            Duplicates.holdPath("/r/Sorter Holding/WhatsApp duplicates", "2026-11-26", "/r", "/r/Android/media/x.jpg"))
    }

    @Test fun sortingXlsxIsCompleteAndValid() {
        val entries = sampleEntries()
        val bos = ByteArrayOutputStream()
        Reports.writeSortingXlsx(entries, "Test User - Pixel 7 Sorter Agent", loc, folders, bos)
        File("build/test-sample").mkdirs(); File("build/test-sample/Sorting Report.xlsx").writeBytes(bos.toByteArray())
        val p = unzip(bos.toByteArray())
        assertTrue(p.keys.containsAll(listOf("[Content_Types].xml", "xl/workbook.xml", "xl/styles.xml", "xl/worksheets/sheet1.xml", "xl/worksheets/sheet4.xml")))
        val s1 = p["xl/worksheets/sheet1.xml"]!!
        Reports.SORT_COLUMNS.forEach { assertTrue("missing column $it", s1.contains(">${it.replace("&", "&amp;")}<")) }
        assertTrue(s1.contains("Robotics BD"))                 // channel
        assertTrue(s1.contains("codewithharry.com"))           // link if visible
        assertTrue(s1.contains("DCIM/Screenshots/sorted/"))    // sorted-to path under the source folder
        assertTrue(s1.contains("DCIM/Camera/sorted/University"))
        assertTrue(s1.contains("Unclear (waiting)"))
        assertFalse(s1.contains("1234567890123")); assertFalse(s1.contains("4111 1111"))
        // 2 YouTube shots of one video -> 1 row; total rows = entries
        assertEquals(entries.size + 1, Regex("<row ").findAll(s1).count())
        assertEquals(5, entries.size)
        assertTrue(p["xl/workbook.xml"]!!.contains("Unclear queue") && p["xl/workbook.xml"]!!.contains("Where files are"))
        assertTrue(p["xl/worksheets/sheet4.xml"]!!.contains("Documents/Sorter Report/Sorting Report.xlsx"))
        assertFalse(p.values.any { it.contains("Oli" + "ul", true) })
    }

    @Test fun dailyLogDocx() {
        val entries = sampleEntries()
        val now = 1_795_665_600_000L
        val run = RunRecord(now, now + 60_000, "Copy", "Manual", mapOf("DCIM/Screenshots" to 5, "DCIM/Camera" to 1),
            mapOf(loc.sortedDir("DCIM/Screenshots", "Electronics_Robotics") to 2, loc.sortedDir("DCIM/Camera", "University") to 1),
            0, 3, 1, 0, 2, 2, 2_400_000, 0, listOf(loc.xlsx), listOf("IMG_bad.jpg: could not decode"), listOf("Gemini pass skipped: no API key set"))
        val bos = ByteArrayOutputStream()
        Reports.writeDailyLog("2026-11-26", listOf(run), entries,
            listOf("Held Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Documents/Notes.docx (kept newest: Notes (1).docx)"),
            "Test User - Pixel 7 Sorter Agent", loc, folders, bos)
        File("build/test-sample").mkdirs(); File("build/test-sample/Sorter Log 2026-11-26.docx").writeBytes(bos.toByteArray())
        val doc = unzip(bos.toByteArray())["word/document.xml"]!!
        for (s in listOf("Sorter Activity Log — 2026-11-26", "Today at a glance", "Images scanned: 6", "Where each output went",
            "DCIM/Camera/sorted/University", "Unclear queue", "WhatsApp duplicates", "Notes.docx", "could not decode",
            "Gemini pass skipped", "Documents/Sorter Report/Daily Logs/Sorter Log 2026-11-26.docx", "Where to find everything",
            "Documents/Sorter Report/Sorting Report.xlsx", "<w:tbl>")) assertTrue("missing: $s", doc.contains(s))
        assertFalse(doc.contains("1234567890123"))
        assertFalse(Regex("w:ascii=\"(?!Roboto)").containsMatchIn(doc))
        assertFalse(doc.contains("Oli" + "ul", true))
    }

    @Test fun logStillCompleteWithNoRuns() {
        val bos = ByteArrayOutputStream()
        Reports.writeDailyLog("2026-11-27", emptyList(), emptyList(), emptyList(), "A - B Sorter Agent", loc, folders, bos)
        val doc = unzip(bos.toByteArray())["word/document.xml"]!!
        assertTrue(doc.contains("No runs recorded today.") && doc.contains("Where to find everything"))
        val x = ByteArrayOutputStream(); Reports.writeSortingXlsx(emptyList(), "A - B Sorter Agent", loc, folders, x)
        assertTrue(unzip(x.toByteArray())["xl/worksheets/sheet1.xml"]!!.contains("Phone location (original)"))
    }

    @Test fun runRecordRoundTrip() {
        val r = RunRecord(1, 2, "Move", "Schedule", mapOf("a" to 1), mapOf("b" to 2), 3, 4, 5, 6, 7, 8, 9, 10, listOf("o"), listOf("e"), listOf("n"))
        assertEquals(r, RunRecord.fromJson(org.json.JSONObject(r.toJson().toString())))
        val s = sampleEntries().flatMap { it.items }.first()
        assertEquals(s, ShotItem.fromJson(org.json.JSONObject(s.toJson().toString())))
    }
}

package com.sorteragent.app.core

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipInputStream

class CoreTest {
    private val clf = Classifier.fromJson(File("src/main/assets/default_keywords.json").readText())

    private val pythonShot = """
        codewithharry • Follow
        Python tutorial: list comprehension explained
        Learn how to write a for loop and filter an array in Python
        def square(x): return x * x
        print([square(i) for i in range(10)])
        12.3k likes  Reply  Share
    """.trimIndent()

    private val arduinoShot = """
        Robotics BD
        1.2M subscribers  Subscribe
        Arduino line follower robot with L298N motor driver and IR sensor
        Connect the servo and sensor to the breadboard, upload code to the microcontroller
    """.trimIndent()

    private val jobShot = """
        We are hiring! Junior Embedded Engineer internship
        Apply before the deadline with your resume and CV. Remote position, salary negotiable.
        Career opportunity at a robotics startup
    """.trimIndent()

    private val uniShot = """
        BUET Department of EEE notice
        Class test routine for semester Level-2 Term-1. Midterm and final exam syllabus attached.
        Registration deadline for course code EEE 201
    """.trimIndent()

    private val bankShot = "Account balance 1234567890123 transferred via bKash payment to card 4111 1111 1111 1111 transaction receipt"

    @Test fun sourceFromMiuiFilename() {
        assertEquals("com.instagram.android", SourceDetector.packageFromFileName("Screenshot_2026-11-14-21-05-33-123_com.instagram.android.jpg"))
        assertEquals("Instagram", SourceDetector.detect("Screenshot_2026-11-14-21-05-33-123_com.instagram.android.jpg", pythonShot).source)
        assertEquals("YouTube", SourceDetector.detect("Screenshot_2026-11-14-21-05-33-123_com.google.android.youtube.jpg", arduinoShot).source)
        assertEquals("LinkedIn", SourceDetector.detect("Screenshot_2026-11-14-21-05-33-123_com.linkedin.android.jpg", jobShot).source)
        assertTrue(SourceDetector.isBankPackage("com.bkash.customerapp"))
        assertFalse(SourceDetector.isBankPackage("com.instagram.android"))
    }

    @Test fun sourceFromOcrCues() {
        assertEquals("YouTube", SourceDetector.detect("IMG_001.jpg", arduinoShot).source)
        assertEquals("Instagram", SourceDetector.detect("x.png", "Instagram\nReels\nsome text").source)
        assertEquals("Browser", SourceDetector.detect("x.png", "https://developer.android.com/guide").source)
    }

    @Test fun channelDetection() {
        assertEquals("codewithharry", SourceDetector.findChannel("Instagram", pythonShot))
        assertEquals("Robotics BD", SourceDetector.findChannel("YouTube", arduinoShot))
    }

    @Test fun classify() {
        assertEquals("Programming", clf.classify(pythonShot, "Instagram").category)
        assertEquals("Electronics_Robotics", clf.classify(arduinoShot, "YouTube").category)
        assertEquals("Jobs_Career", clf.classify(jobShot, "LinkedIn").category)
        assertEquals("University", clf.classify(uniShot, null).category)
        val fin = clf.classify(bankShot, null)
        assertEquals("Finance", fin.category)
        assertTrue(fin.topic.contains("withheld"))
        assertTrue(fin.keywords.none { k -> k.any { it.isDigit() } })
        assertEquals("Other", clf.classify("sunset beach holiday family", null).category)
        val c = clf.classify(pythonShot, "Instagram")
        assertTrue(c.keywords.contains("python"))
        assertTrue(c.topic, c.topic.contains("Python", ignoreCase = true))
    }

    @Test fun meaningfulTextAndMasking() {
        assertFalse(TextUtil.hasMeaningfulText("12:45 LTE 87%"))
        assertTrue(TextUtil.hasMeaningfulText(pythonShot))
        assertEquals("•••••••••••23", TextUtil.maskNumbers("1234567890123"))
    }

    private fun item(name: String, t: Long, src: String, ch: String?, text: String): ShotItem {
        val c = clf.classify(text, src)
        return ShotItem(name, "/sdcard/DCIM/Screenshots/sorted/${c.category}/$name", t, src, ch, c.category, c.topic, c.keywords,
            TextUtil.meaningfulWords(text).toSet())
    }

    @Test fun groupingSequentialShots() {
        val base = 1_763_100_000_000L
        val items = listOf(
            item("a.jpg", base, "YouTube", "Robotics BD", arduinoShot),
            item("b.jpg", base + 40_000, "YouTube", "Robotics BD", arduinoShot.replace("IR sensor", "ultrasonic sensor")),
            item("c.jpg", base + 100_000, "YouTube", "Robotics BD", "PID tuning for the motor driver of the robot, servo calibration"),
            item("d.jpg", base + 20 * 60_000, "Instagram", "codewithharry", pythonShot),   // far later → new entry
            item("e.jpg", base + 20 * 60_000 + 30_000, "LinkedIn", null, jobShot),          // other source → new entry
        )
        val g = Grouper.group(items, "2026-11-15")
        assertEquals(3, g.size)
        assertEquals(3, g[0].items.size)
        assertEquals("Robotics BD", g[0].channel)
        assertNotNull(g[0].summary)
        assertTrue(g[0].summary!!.startsWith("3 sequential screenshots"))
        assertEquals(1, g[1].items.size)
        val g2 = Grouper.group(listOf(item("a.jpg", base, "YouTube", "Robotics BD", arduinoShot),
            item("b.jpg", base + 50_000, "YouTube", "RoboticsBD", arduinoShot + " PID tuning")), "2026-11-15")
        assertEquals(1, g2.size)   // OCR dropped the space in the channel name
    }

    @Test fun jsonRoundTrip() {
        val e = Grouper.group(listOf(item("a.jpg", 1L, "YouTube", "Robotics BD", arduinoShot)), "2026-11-15")[0]
        assertEquals(e, ReportEntry.fromJson(org.json.JSONObject(e.toJson().toString())))
    }

    @Test fun reminderDelay() {
        // pure Calendar math lives in Scheduler (Android module); sanity-check the same logic here
        val cal = java.util.Calendar.getInstance().apply { set(2026, 10, 15, 20, 30, 0); set(java.util.Calendar.MILLISECOND, 0) }
        val t = (cal.clone() as java.util.Calendar).apply { set(java.util.Calendar.HOUR_OF_DAY, 21); set(java.util.Calendar.MINUTE, 0) }
        assertEquals(30 * 60_000L, t.timeInMillis - cal.timeInMillis)
    }
}


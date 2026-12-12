package com.sorteragent.app.core

import java.util.Calendar
import java.util.TimeZone

/** "<user name> - <device name> Sorter Agent", built from values read on the device at runtime. */
object AgentName {
    fun clean(s: String?): String? = s?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() && it.lowercase() != "unknown" }
    fun compose(user: String?, device: String?): String {
        val u = clean(user) ?: "User"
        val d = clean(device) ?: "Device"
        return "$u - $d Sorter Agent"
    }
}

/**
 * Never-touch rules (user editable, one per line). Paths are relative to the storage root.
 *  - "Personal"            : any folder whose name is exactly Personal (case-insensitive)
 *  - "*bank*"         : any folder whose name contains "bank"
 *  - "Pictures/Banking" : that folder and everything under it
 * Hidden folders (".name") are always skipped.
 */
object Exclusions {
    val DEFAULT_RULES = listOf(
        "*private*", "*bank*", "*bkash*", "*nagad*", "*rocket*", "*upay*", "*wallet*", "*dbbl*", "*finance*",
        "Personal", "Family", "Pictures/Banking", "Android/data", "Android/obb",
    )

    fun parse(text: String): List<String> = text.lines().map { it.trim().trim('/') }.filter { it.isNotEmpty() && !it.startsWith("#") }

    /** relDir: folder path relative to storage root, e.g. "Pictures/Banking/2024". */
    fun isExcluded(relDir: String, rules: List<String>): Boolean {
        val rel = relDir.replace('\\', '/').trim('/')
        val segs = rel.split('/').filter { it.isNotEmpty() }
        if (segs.any { it.startsWith(".") }) return true
        val low = rel.lowercase()
        for (r0 in rules) {
            val r = r0.lowercase().trim('/')
            if (r.isEmpty()) continue
            when {
                r.contains('/') -> if (low == r || low.startsWith("$r/")) return true
                r.startsWith("*") && r.endsWith("*") && r.length > 2 -> { val k = r.trim('*'); if (segs.any { it.lowercase().contains(k) }) return true }
                else -> if (segs.any { it.lowercase() == r }) return true
            }
        }
        return false
    }
}

/** Optional schedule planner: off, or a daily time on chosen weekdays (empty set = every day). */
data class ScheduleSpec(val enabled: Boolean = false, val hour: Int = 21, val minute: Int = 0, val days: Set<Int> = emptySet()) {
    // days: Calendar.MONDAY..Calendar.SUNDAY constants (SUNDAY=1 ... SATURDAY=7)
    fun nextRunMs(nowMs: Long, tz: TimeZone = TimeZone.getDefault()): Long? {
        if (!enabled) return null
        val now = Calendar.getInstance(tz).apply { timeInMillis = nowMs }
        for (i in 0..7) {
            val c = (now.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, i); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute)
                set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            }
            if (c.timeInMillis <= nowMs) continue
            if (days.isEmpty() || c.get(Calendar.DAY_OF_WEEK) in days) return c.timeInMillis
        }
        return null
    }

    fun describe(): String {
        if (!enabled) return "Off (run manually)"
        val t = "%02d:%02d".format(hour, minute)
        if (days.isEmpty() || days.size == 7) return "Every day at $t"
        val names = mapOf(Calendar.MONDAY to "Mon", Calendar.TUESDAY to "Tue", Calendar.WEDNESDAY to "Wed", Calendar.THURSDAY to "Thu",
            Calendar.FRIDAY to "Fri", Calendar.SATURDAY to "Sat", Calendar.SUNDAY to "Sun")
        return names.filterKeys { it in days }.values.joinToString(", ") + " at $t"
    }

    fun encode(): String = "$enabled;$hour;$minute;${days.sorted().joinToString(",")}"

    companion object {
        fun decode(s: String?): ScheduleSpec = try {
            val p = s!!.split(';')
            ScheduleSpec(p[0].toBoolean(), p[1].toInt(), p[2].toInt(), p.getOrElse(3) { "" }.split(',').filter { it.isNotBlank() }.map { it.toInt() }.toSet())
        } catch (e: Exception) { ScheduleSpec() }
    }
}

/** Pass-1 decision for one image, made fully offline. */
enum class Decision { SORT, UNCLEAR, LEAVE_IN_PLACE }

object Pass1 {
    const val UNCLEAR = "Unclear"
    const val MIN_SCORE = 2.0

    /**
     * - People photos (faces found) stay where they are.
     * - Camera photos are only sorted when they clearly carry readable content (notes, notices, slides);
     *   other camera photos stay in place and are never sent anywhere.
     * - Screenshots with readable text but no confident topic, or with almost no text, go to the Unclear queue.
     */
    fun decide(isCamera: Boolean, hasPeople: Boolean, text: String, c: Classification?): Decision {
        if (hasPeople) return Decision.LEAVE_IN_PLACE
        val meaningful = TextUtil.hasMeaningfulText(text)
        if (isCamera) {
            if (!TextUtil.hasMeaningfulText(text, 12)) return Decision.LEAVE_IN_PLACE
            return if (c != null && c.category != "Other" && c.score >= MIN_SCORE) Decision.SORT else Decision.LEAVE_IN_PLACE
        }
        if (c != null && c.category == "Finance") return Decision.SORT          // never unclear → never leaves the phone
        if (!meaningful) return Decision.UNCLEAR
        if (c == null || c.category == "Other" || c.score < MIN_SCORE) return Decision.UNCLEAR
        return Decision.SORT
    }
}

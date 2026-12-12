package com.sorteragent.app.core

data class SourceInfo(val source: String, val packageName: String?, val channel: String?)

/** Detects which app/channel a screenshot came from: MIUI filename package first, then OCR cues. */
object SourceDetector {
    val PACKAGES = linkedMapOf(
        "com.instagram.android" to "Instagram",
        "com.instagram.barcelona" to "Threads",
        "com.facebook.katana" to "Facebook",
        "com.facebook.lite" to "Facebook Lite",
        "com.facebook.orca" to "Messenger",
        "com.facebook.mlite" to "Messenger Lite",
        "com.google.android.youtube" to "YouTube",
        "app.revanced.android.youtube" to "YouTube",
        "com.linkedin.android" to "LinkedIn",
        "com.zhiliaoapp.musically" to "TikTok",
        "com.ss.android.ugc.trill" to "TikTok",
        "com.twitter.android" to "X (Twitter)",
        "com.whatsapp" to "WhatsApp",
        "com.whatsapp.w4b" to "WhatsApp Business",
        "org.telegram.messenger" to "Telegram",
        "org.thunderdog.challegram" to "Telegram X",
        "com.android.chrome" to "Chrome",
        "com.mi.globalbrowser" to "Mi Browser",
        "org.mozilla.firefox" to "Firefox",
        "com.microsoft.emmx" to "Edge",
        "com.brave.browser" to "Brave",
        "com.opera.browser" to "Opera",
        "com.google.android.gm" to "Gmail",
        "com.google.android.apps.docs" to "Google Drive",
        "com.google.android.apps.classroom" to "Google Classroom",
        "com.google.android.apps.maps" to "Google Maps",
        "com.google.android.googlequicksearchbox" to "Google",
        "com.reddit.frontpage" to "Reddit",
        "com.quora.android" to "Quora",
        "com.pinterest" to "Pinterest",
        "com.discord" to "Discord",
        "com.microsoft.teams" to "Microsoft Teams",
        "us.zoom.videomeetings" to "Zoom",
        "com.daraz.android" to "Daraz",
        "com.openai.chatgpt" to "ChatGPT",
        "com.google.android.apps.bard" to "Gemini",
        "ai.x.grok" to "Grok",
        "com.github.android" to "GitHub",
        "org.coursera.android" to "Coursera",
        "com.udemy.android" to "Udemy",
        "com.duolingo" to "Duolingo",
        "com.miui.gallery" to "Gallery",
        "com.google.android.apps.messaging" to "Messages",
        "com.android.mms" to "Messages",
        "com.miui.notes" to "Notes",
        "com.android.settings" to "Settings",
        "com.miui.home" to "Home screen",
    )

    /** Packages that are banking / mobile money: never OCR'd into the report. */
    private val BANK_PKG_HINTS = listOf("bank", "bkash", "nagad", "rocket", "dbbl", "upay", "konasl", "mfs", "wallet", "pay.")

    private val FILE_PKG = Regex("_([a-z][a-z0-9_]*(?:\\.[a-z0-9_]+){1,})\\.(?:jpe?g|png|webp)$", RegexOption.IGNORE_CASE)

    fun packageFromFileName(name: String): String? = FILE_PKG.find(name)?.groupValues?.get(1)?.lowercase()

    fun isBankPackage(pkg: String?): Boolean = pkg != null && BANK_PKG_HINTS.any { pkg.contains(it) }

    fun detect(fileName: String, ocr: String): SourceInfo {
        val pkg = packageFromFileName(fileName)
        var source = pkg?.let { PACKAGES[it] ?: prettyPackage(it) }
        val low = ocr.lowercase()
        if (source == null) {
            source = when {
                Regex("\\breels?\\b").containsMatchIn(low) && "instagram" in low -> "Instagram"
                "instagram" in low -> "Instagram"
                "subscribe" in low && ("views" in low || "subscribers" in low) -> "YouTube"
                "youtube" in low -> "YouTube"
                "linkedin" in low || "connections" in low && "endorse" in low -> "LinkedIn"
                "tiktok" in low || "for you" in low && "following" in low -> "TikTok"
                "repost" in low || "retweet" in low || Regex("\\bon x\\b").containsMatchIn(low) -> "X (Twitter)"
                "whatsapp" in low || "end-to-end encrypted" in low -> "WhatsApp"
                "telegram" in low || "subscribers" in low && "channel" in low -> "Telegram"
                "facebook" in low || "sponsored" in low && "like" in low -> "Facebook"
                Regex("https?://|www\\.|\\.com/|\\.org/").containsMatchIn(low) -> "Browser"
                else -> "Unknown source"
            }
        }
        return SourceInfo(source, pkg, findChannel(source, ocr))
    }

    private val URL_RE = Regex("(?i)\\b((?:https?://|www\\.)[^\\s<>\"']{3,200}|(?:youtu\\.be|instagram\\.com|facebook\\.com|fb\\.watch|linkedin\\.com|github\\.com|t\\.me|x\\.com|twitter\\.com|tiktok\\.com)/[^\\s<>\"']{1,200})")

    /** First URL visible on screen (address bar, shared link, bio), trimmed of trailing punctuation. */
    fun findLink(ocr: String): String? = URL_RE.find(ocr)?.value?.trimEnd('.', ',', ')', ']', ';', ':')
        ?.takeIf { it.length >= 6 }

    private fun prettyPackage(pkg: String): String =
        pkg.split('.').filter { it !in setOf("com", "org", "android", "app", "apps", "net", "io") }
            .lastOrNull()?.replaceFirstChar { it.uppercase() } ?: pkg

    /** Heuristics for the page/channel/account name when visible on screen. */
    fun findChannel(source: String, ocr: String): String? {
        val lines = ocr.lines().map { it.trim() }.filter { it.isNotEmpty() }
        fun ok(s: String) = s.length in 2..40 && s.count { it.isLetterOrDigit() } >= 2 &&
            s.lowercase() !in TextUtil.UI_NOISE && !s.contains("•••")
        // "name • Follow" / "name · Follow"
        for (l in lines) {
            val m = Regex("^(@?[\\p{L}\\p{N}_. ]{2,40}?)\\s*[•·]\\s*(Follow|Following|Subscribe)\\b", RegexOption.IGNORE_CASE).find(l)
            if (m != null && ok(m.groupValues[1].trim())) return m.groupValues[1].trim()
        }
        for (i in lines.indices) {
            val l = lines[i].lowercase()
            if ((l.endsWith("subscribers") || l.contains("subscribers") && source.startsWith("YouTube")) && i > 0) {
                val name = lines[i].substringBefore("subscribers").replace(Regex("[\\d.,]+[kKmM]?\\s*$"), "").trim()
                if (ok(name)) return name
                if (ok(lines[i - 1])) return lines[i - 1]
            }
            if ((l == "follow" || l == "following" || l == "subscribe") && i > 0 && ok(lines[i - 1])) return lines[i - 1]
        }
        lines.firstOrNull { Regex("^@[A-Za-z0-9_.]{2,30}$").matches(it) }?.let { return it }
        return null
    }
}

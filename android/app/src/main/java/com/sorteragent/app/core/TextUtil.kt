package com.sorteragent.app.core

/** Small, dependency-free text helpers (unit-testable on the JVM). */
object TextUtil {
    val STOP = setOf(
        "the","and","for","with","that","this","from","your","you","are","was","were","have","has","had",
        "but","not","all","any","can","will","just","into","about","they","them","their","there","what",
        "when","where","which","who","how","why","our","out","its","it's","his","her","she","him","been",
        "more","most","some","such","than","then","too","very","also","only","over","here","each","other",
        "these","those","would","could","should","may","might","must","shall","being","does","did","doing",
        "one","two","get","got","make","made","like","now","new","see","use","using","used","via","per",
        "এবং","করে","একটি","থেকে","জন্য","হয়","এই","আর","কি","না","যে","তার","তা","হবে","ছিল"
    )
    /** Social-app chrome that appears on almost every screenshot and carries no topic meaning. */
    val UI_NOISE = setOf(
        "follow","following","followers","like","likes","liked","comment","comments","share","shares","reply",
        "replies","views","view","subscribe","subscribed","subscribers","send","message","messages","home",
        "search","reels","reel","stories","story","post","posts","sponsored","suggested","see more","more",
        "translate","edit","save","saved","report","notifications","menu","profile","explore","shorts",
        "library","watch","live","ago","hours","minutes","days","weeks","yesterday","today","seen","online",
        "typing","sent","delivered","read","tap","swipe","open","close","cancel","done","next","back","skip",
        "http","https","www","com","html","video","photo","photos","audio","original","sound","remix",
        "lte","volte","wifi","pm","am","google","play","instagram","facebook","youtube","linkedin","telegram",
        "whatsapp","tiktok","twitter","messenger","chrome","repost","retweet","quote","bookmark"
    )

    private val wordRe = Regex("[\\p{L}][\\p{L}\\p{N}+#.\\-]{2,}")

    fun normalize(s: String): String = s.lowercase().replace(Regex("\\s+"), " ").trim()

    fun words(text: String): List<String> =
        wordRe.findAll(text.lowercase()).map { it.value.trim('.', '-') }.filter { it.length >= 3 }.toList()

    /** Meaningful = not a stopword, not UI chrome, not pure number. */
    fun meaningfulWords(text: String): List<String> =
        words(text).filter { it !in STOP && it !in UI_NOISE && !it.all { c -> c.isDigit() || c == '.' } }

    /** True if OCR text is substantial enough to be a "content" screenshot rather than a photo. */
    fun hasMeaningfulText(text: String, minWords: Int = 6): Boolean =
        meaningfulWords(text).distinct().size >= minWords

    /** Masks any long digit run (account / card / phone numbers) so no sensitive numbers reach the report. */
    fun maskNumbers(s: String): String =
        s.replace(Regex("(?<!\\d)(\\d[\\d \\-]{6,}\\d)(?!\\d)")) { m ->
            val d = m.value.filter { it.isDigit() }
            if (d.length >= 7) "•".repeat(d.length - 2) + d.takeLast(2) else m.value
        }

    fun jaccard(a: Set<String>, b: Set<String>): Double {
        if (a.isEmpty() && b.isEmpty()) return 1.0
        val inter = a.intersect(b).size.toDouble()
        val uni = a.union(b).size.toDouble()
        return if (uni == 0.0) 0.0 else inter / uni
    }

    /** Top-N keywords by frequency, preferring words that are classifier keywords. */
    fun topKeywords(text: String, n: Int = 6, boost: Set<String> = emptySet()): List<String> {
        val counts = HashMap<String, Double>()
        for (w in meaningfulWords(text)) {
            if (w.length < 4 && w !in boost) continue
            counts[w] = (counts[w] ?: 0.0) + (if (w in boost) 3.0 else 1.0)
        }
        return counts.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key })
            .take(n).map { it.key }
    }

    /** Picks a title-like line: 3..14 words, mostly letters, not UI chrome. */
    fun topic(text: String, keywords: List<String>): String {
        val lines = text.lines().map { it.trim() }.filter { it.length in 12..140 }
        val scored = lines.map { line ->
            val ws = words(line)
            val meaningful = meaningfulWords(line)
            val letters = line.count { it.isLetter() }.toDouble() / line.length.coerceAtLeast(1)
            var score = meaningful.size.toDouble() + 2.0 * meaningful.count { it in keywords }
            if (ws.size !in 3..14) score -= 3
            if (letters < 0.6) score -= 3
            line to score
        }.filter { it.second > 0 }
        val best = scored.maxByOrNull { it.second }?.first
        return maskNumbers(best ?: keywords.take(3).joinToString(", ").ifEmpty { "(no clear topic)" })
    }

    /** Offline "content summary": the first few readable lines of OCR text, numbers masked, ~[max] chars. */
    fun excerpt(text: String, max: Int = 220): String? {
        val lines = text.lines().map { it.trim() }.filter { l ->
            val ws = words(l); ws.size >= 3 && l.count { it.isLetter() }.toDouble() / l.length.coerceAtLeast(1) >= 0.55 &&
                meaningfulWords(l).size >= 2
        }
        if (lines.isEmpty()) return null
        val sb = StringBuilder()
        for (l in lines) { if (sb.length + l.length > max) { if (sb.isEmpty()) sb.append(l.take(max)).append("…"); break }; if (sb.isNotEmpty()) sb.append(" / "); sb.append(l) }
        return maskNumbers(sb.toString())
    }
}

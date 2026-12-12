package com.sorteragent.app.core

import org.json.JSONObject

data class Classification(val category: String, val score: Double, val keywords: List<String>, val topic: String)

/**
 * Lightweight keyword classifier. Categories and keywords come from an editable JSON
 * ({"Category": ["kw1", "multi word kw", ...]}). No ML model, no network, tiny memory.
 */
class Classifier(private val keywords: Map<String, List<String>>) {

    companion object {
        val CATEGORIES = listOf(
            "Educational", "Tech_Educational", "University", "Programming", "Electronics_Robotics",
            "Jobs_Career", "News", "Shopping", "Finance", "Social_Chat", "Other"
        )

        fun fromJson(json: String): Classifier {
            val o = JSONObject(json)
            val map = LinkedHashMap<String, List<String>>()
            for (k in o.keys()) {
                val arr = o.optJSONArray(k) ?: continue
                map[k] = (0 until arr.length()).map { arr.getString(it).lowercase().trim() }.filter { it.isNotEmpty() }
            }
            return Classifier(map)
        }

        /** Source-app priors: a small boost so e.g. LinkedIn leans Jobs_Career, WhatsApp leans Social_Chat. */
        val SOURCE_PRIOR = mapOf(
            "LinkedIn" to ("Jobs_Career" to 1.5),
            "WhatsApp" to ("Social_Chat" to 2.0), "WhatsApp Business" to ("Social_Chat" to 2.0),
            "Messenger" to ("Social_Chat" to 2.0), "Messenger Lite" to ("Social_Chat" to 2.0),
            "Telegram" to ("Social_Chat" to 0.5), "Discord" to ("Social_Chat" to 1.0),
            "Daraz" to ("Shopping" to 3.0), "Google Classroom" to ("University" to 3.0),
            "Coursera" to ("Educational" to 3.0), "Udemy" to ("Educational" to 3.0),
            "GitHub" to ("Programming" to 3.0),
        )
    }

    val allKeywords: Set<String> = keywords.values.flatten().flatMap { it.split(' ') }.toSet()

    private val patterns: Map<String, List<Pair<String, Regex>>> = keywords.mapValues { (_, kws) ->
        kws.map { kw -> kw to Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(kw) + "(?![\\p{L}\\p{N}])") }
    }

    fun scores(text: String, source: String? = null): Map<String, Double> {
        val low = TextUtil.normalize(text)
        val res = LinkedHashMap<String, Double>()
        for ((cat, pats) in patterns) {
            var s = 0.0
            for ((kw, re) in pats) {
                val n = re.findAll(low).count()
                if (n > 0) s += (if (kw.contains(' ')) 2.0 else 1.0) * (1 + kotlin.math.ln(n.toDouble()))
            }
            res[cat] = s
        }
        source?.let { SOURCE_PRIOR[it] }?.let { (cat, b) -> if (cat in res) res[cat] = res.getValue(cat) + b }
        return res
    }

    fun classify(text: String, source: String? = null): Classification {
        val sc = scores(text, source)
        val best = sc.maxByOrNull { it.value }
        val cat = if (best == null || best.value < 1.0) "Other" else best.key
        val kws = TextUtil.topKeywords(text, 6, allKeywords).map { TextUtil.maskNumbers(it) }
            .filter { it.any { c -> c.isLetter() } }
        val topic = if (cat == "Finance") "Finance-related screenshot (details withheld)" else TextUtil.topic(text, kws)
        return Classification(cat, best?.value ?: 0.0, kws, topic)
    }
}

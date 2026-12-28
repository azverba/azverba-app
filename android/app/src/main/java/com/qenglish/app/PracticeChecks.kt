package com.qenglish.app

import java.util.Locale
import org.json.JSONArray
import org.json.JSONObject

/** Specified text features, never grammar/meaning/proficiency scoring. */
object PracticeChecks {
    private fun norm(text: String) = text.lowercase(Locale.ROOT).replace('’', '\'').replace(Regex("\\s+"), " ").trim()
    fun contains(text: String, token: String): Boolean =
        Regex("(?<![a-z0-9])" + Regex.escape(norm(token)) + "(?![a-z0-9])").containsMatchIn(norm(text))

    fun check(unit: JSONObject, text: String, answers: JSONObject = JSONObject(), note: String = ""): JSONObject {
        val count = Regex("[A-Za-z0-9]+(?:[':-][A-Za-z0-9]+)*").findAll(text).count()
        val checks = JSONArray()
        for (i in 0 until unit.a("criteria").length()) {
            val r = unit.a("criteria").getJSONObject(i)
            val values = r.a("values").strings()
            val found = values.filter { contains(text, it) }
            val detected = when (r.s("kind")) {
                "word_range" -> count in r.optInt("minimum")..r.optInt("maximum")
                "all_tokens" -> found.size == values.size
                else -> found.isNotEmpty()
            }
            checks.put(obj("id" to r.s("id"), "label" to r.s("label"), "detected" to detected,
                "detail" to if (r.s("kind") == "word_range") "$count words" else "Detected: ${found.joinToString(", ").ifEmpty { "none" }}"))
        }
        val retrieval = JSONArray()
        for (i in 0 until unit.a("questions").length()) {
            val q = unit.a("questions").getJSONArray(i)
            val answer = answers.optString(i.toString())
            retrieval.put(obj("index" to i, "answered" to answer.isNotBlank(),
                "detected" to q.getJSONArray(1).strings().any { norm(it) == norm(answer) },
                "explanation" to q.getString(2), "explanation_ar" to q.getString(3)))
        }
        return obj("word_count" to count, "checks" to checks, "retrieval" to retrieval, "note" to note)
    }
}

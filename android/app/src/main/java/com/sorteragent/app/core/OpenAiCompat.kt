package com.sorteragent.app.core

import org.json.JSONArray
import org.json.JSONObject

/** Request/response mapping for any OpenAI-compatible chat endpoint used for unsorted items. */
object OpenAiCompat {
    fun requestBody(model: String, base64Jpeg: String, categories: List<String>, ocrHint: String): String = JSONObject()
        .put("model", model)
        .put("temperature", 0.1)
        .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", JSONArray()
            .put(JSONObject().put("type", "text").put("text", Gemini.prompt(categories, ocrHint)))
            .put(JSONObject().put("type", "image_url").put("image_url", JSONObject().put("url", "data:image/jpeg;base64,$base64Jpeg"))))))
        .toString()

    /** Wraps the reply text in the Gemini response shape so Gemini.parse can read it. */
    fun toGeminiShape(body: String): String = try {
        val text = JSONObject(body).getJSONArray("choices").getJSONObject(0).getJSONObject("message").getString("content")
        JSONObject().put("candidates", JSONArray().put(JSONObject().put("content", JSONObject().put("parts", JSONArray().put(JSONObject().put("text", text)))))).toString()
    } catch (e: Exception) { "{}" }
}

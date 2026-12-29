package com.aura.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal OpenAI Responses API client. Keep API credentials out of source control.
 * For a public release, move requests behind your own authenticated backend.
 */
object AuraApi {
    fun ask(prompt: String): String {
        val key = BuildConfig.OPENAI_API_KEY
        require(key.isNotBlank()) { "Add AURA_OPENAI_API_KEY to your private Gradle properties." }
        val conn = (URL("https://api.openai.com/v1/responses").openConnection() as HttpURLConnection)
        conn.requestMethod = "POST"
        conn.connectTimeout = 20000
        conn.readTimeout = 60000
        conn.doOutput = true
        conn.setRequestProperty("Authorization", "Bearer $key")
        conn.setRequestProperty("Content-Type", "application/json")
        val body = JSONObject().put("model", "gpt-4.1-mini")
            .put("input", prompt).toString()
        conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
        val stream = if (conn.responseCode in 200..299) conn.inputStream else conn.errorStream
        val raw = stream.bufferedReader().use { it.readText() }
        if (conn.responseCode !in 200..299) error("AI request failed: $raw")
        val json = JSONObject(raw)
        val output = json.optJSONArray("output") ?: JSONArray()
        val parts = mutableListOf<String>()
        for (i in 0 until output.length()) {
            val content = output.optJSONObject(i)?.optJSONArray("content") ?: continue
            for (j in 0 until content.length()) {
                content.optJSONObject(j)?.optString("text")?.takeIf { it.isNotBlank() }?.let(parts::add)
            }
        }
        return parts.joinToString("\n").ifBlank { "I couldn't find a response." }
    }
}

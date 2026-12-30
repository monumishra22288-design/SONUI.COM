
package com.aura.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AuraApi {

    fun ask(prompt: String): String {

        val key = BuildConfig.OPENAI_API_KEY

        require(key.isNotBlank()) {
            "Gemini API key is missing!"
        }

        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent"
        )

        val connection = url.openConnection() as HttpURLConnection

        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 60000
        connection.doOutput = true

        connection.setRequestProperty("x-goog-api-key", key)
        connection.setRequestProperty("Content-Type", "application/json")

        val body = JSONObject()
            .put(
                "contents",
                JSONArray().put(
                    JSONObject()
                        .put(
                            "parts",
                            JSONArray().put(
                                JSONObject().put("text", prompt)
                            )
                        )
                )
            )
            .toString()

        connection.outputStream.use {
            it.write(body.toByteArray(Charsets.UTF_8))
        }

        val code = connection.responseCode

        val stream = if (code in 200..299) {
            connection.inputStream
        } else {
            connection.errorStream
        }

        val response = stream.bufferedReader().use { it.readText() }

        connection.disconnect()

        if (code !in 200..299) {
            error("Gemini error $code: $response")
        }

        val json = JSONObject(response)
        val parts = json.optJSONArray("candidates")
            ?.optJSONObject(0)
            ?.optJSONObject("content")
            ?.optJSONArray("parts")
            ?: JSONArray()

        val answer = (0 until parts.length()).mapNotNull {
            parts.optJSONObject(it)?.optString("text")
                ?.takeIf { text -> text.isNotBlank() }
        }.joinToString("\n")

        return answer.ifBlank { "Gemini returned an empty answer." }
    }
}

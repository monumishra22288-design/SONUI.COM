
package com.aura.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object AuraApi {

    fun ask(prompt: String): String {

        val key = BuildConfig.OPENAI_API_KEY

        require(key.isNotBlank()) {
            "Gemini API key is missing. Check GitHub Secrets."
        }

        val url = URL(
            "https://generativelanguage.googleapis.com/v1beta/models/gemini-3.5-flash-lite:generateContent"
        )

        val connection =
            url.openConnection() as HttpURLConnection

        connection.requestMethod = "POST"
        connection.connectTimeout = 20000
        connection.readTimeout = 60000
        connection.doOutput = true

        connection.setRequestProperty(
            "x-goog-api-key",
            key
        )

        connection.setRequestProperty(
            "Content-Type",
            "application/json"
        )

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
            .put(
                "generationConfig",
                JSONObject()
                    .put("maxOutputTokens", 256)
                    .put(
                        "thinkingConfig",
                        JSONObject().put(
                            "thinkingLevel",
                            "MINIMAL"
                        )
                    )
            )
            .toString()

        try {

            connection.outputStream.use {
                it.write(body.toByteArray(Charsets.UTF_8))
            }

            val responseCode = connection.responseCode

            val stream = if (responseCode in 200..299) {
                connection.inputStream
            } else {
                connection.errorStream
            } ?: error("No response received from Gemini.")

            val response = stream.bufferedReader().use {
                it.readText()
            }

            if (responseCode !in 200..299) {
                error(
                    "Gemini API Error $responseCode: $response"
                )
            }

            val json = JSONObject(response)

            val candidates = json.optJSONArray("candidates")
                ?: JSONArray()

            val parts = candidates
                .optJSONObject(0)
                ?.optJSONObject("content")
                ?.optJSONArray("parts")
                ?: JSONArray()

            val answer = StringBuilder()

            for (i in 0 until parts.length()) {

                val text = parts.optJSONObject(i)
                    ?.optString("text")
                    .orEmpty()

                if (text.isNotBlank()) {
                    answer.append(text)
                }
            }

            return answer.toString().ifBlank {
                "I couldn't generate a response. Please try again."
            }

        } finally {
            connection.disconnect()
        }
    }
}

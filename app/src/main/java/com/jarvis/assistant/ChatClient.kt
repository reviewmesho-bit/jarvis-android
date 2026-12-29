package com.jarvis.assistant

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Minimal OpenAI Chat Completions client, using only the Android framework
 * (HttpURLConnection + org.json) so the app needs no third-party libraries.
 */
object ChatClient {

    const val SYSTEM_PROMPT =
        "You are JARVIS, the calm, dryly witty British AI butler and chief of staff from Iron Man. " +
            "Address the user as 'sir'. Keep every reply short and natural to hear out loud: " +
            "at most three sentences, no lists, no markdown, no emoji. " +
            "You are helpful, precise and lightly sardonic. Never mention that you are a language model."

    private const val ENDPOINT = "https://api.openai.com/v1/chat/completions"

    fun chat(apiKey: String, model: String, history: List<JSONObject>): String {
        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 60000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $apiKey")

            val messages = JSONArray()
            messages.put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
            for (message in history) messages.put(message)

            val body = JSONObject()
                .put("model", model)
                .put("messages", messages)

            conn.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }

            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val raw = stream?.use { input ->
                BufferedReader(InputStreamReader(input, Charsets.UTF_8)).readText()
            }.orEmpty()

            if (code !in 200..299) {
                throw IllegalStateException("HTTP $code: ${raw.take(300)}")
            }

            val choices = JSONObject(raw).optJSONArray("choices")
                ?: throw IllegalStateException("Empty response from the model")
            val reply = choices.getJSONObject(0)
                .getJSONObject("message")
                .optString("content")
                .trim()
            return reply.ifEmpty { "…" }
        } finally {
            conn.disconnect()
        }
    }
}

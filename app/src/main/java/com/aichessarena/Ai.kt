package com.aichessarena

import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

enum class Provider(val label: String, val defaultModel: String, val backups: List<String>) {
    GEMINI("Gemini", "gemini-3.5-flash-lite", listOf("gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-flash-lite-latest")),
    OPENROUTER("OpenRouter", "openrouter/free", listOf("openrouter/free"))
}

class ApiError(val code: Int, msg: String) : IOException(msg)

object AiClient {
    fun ask(provider: Provider, key: String, model: String, prompt: String): String = when (provider) {
        Provider.GEMINI -> {
            val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user")
                .put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            val url = "https://generativelanguage.googleapis.com/v1beta/models/${model.trim().removePrefix("models/")}:generateContent"
            val parts = post(url, "x-goog-api-key", key.trim(), body).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
            if (parts == null) "" else (0 until parts.length()).map { parts.getJSONObject(it) }
                .filterNot { it.optBoolean("thought") }.joinToString("") { it.optString("text") }
        }
        Provider.OPENROUTER -> {
            val body = JSONObject().put("model", model.trim())
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            val json = post("https://openrouter.ai/api/v1/chat/completions", "Authorization", "Bearer ${key.trim()}", body)
            // OpenRouter bisa mengirim objek error walau status HTTP 200.
            json.optJSONObject("error")?.let { throw ApiError(it.optInt("code", 502), "OpenRouter: ${it.optString("message")}") }
            val message = json.optJSONArray("choices")?.optJSONObject(0)?.optJSONObject("message")
            if (message == null || message.isNull("content")) "" else message.optString("content")
        }
    }

    private fun post(url: String, header: String, value: String, body: JSONObject): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 90_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty(header, value)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val why = runCatching { JSONObject(raw).getJSONObject("error").getString("message") }.getOrDefault(raw)
                throw ApiError(code, "HTTP $code: ${why.take(200)}")
            }
            return JSONObject(raw.trim())
        } finally {
            c.disconnect()
        }
    }
}

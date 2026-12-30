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
        Provider.OPENROUTER -> openRouter(key, model, prompt)
    }

    private fun openRouter(key: String, model: String, prompt: String): String {
        fun send(maxTokens: Int): JSONObject {
            // max_tokens wajib dibatasi: tanpa ini model berbayar bisa ditolak (402) karena saldo tidak cukup.
            val body = JSONObject().put("model", model.trim()).put("max_tokens", maxTokens)
                .put("reasoning", JSONObject().put("effort", "low"))
                .put("messages", JSONArray().put(JSONObject().put("role", "user").put("content", prompt)))
            return post("https://openrouter.ai/api/v1/chat/completions", "Authorization", "Bearer ${key.trim()}", body)
        }
        val json = try {
            send(4000)
        } catch (e: ApiError) {
            val afford = Regex("can only afford (\\d+)").find(e.message.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            if (e.code == 402 && afford != null && afford >= 300) send(afford) else throw e
        }
        // OpenRouter bisa mengirim objek error walau status HTTP 200.
        val choice = json.optJSONArray("choices")?.optJSONObject(0)
        (json.optJSONObject("error") ?: choice?.optJSONObject("error"))?.let {
            val code = it.optInt("code", 502)
            throw ApiError(code, describe(code, it, "", true))
        }
        val message = choice?.optJSONObject("message")
        val content = if (message == null || message.isNull("content")) "" else message.optString("content")
        if (content.isBlank()) throw ApiError(502, "Model tidak mengirim jawaban (${choice?.optString("finish_reason")})")
        return content
    }

    private fun describe(code: Int, error: JSONObject?, raw: String, openRouter: Boolean): String {
        val why = error?.optString("message") ?: raw
        val detail = error?.optJSONObject("metadata")?.optString("raw").orEmpty()
        val hint = when (code) {
            401 -> "API key salah atau sudah dihapus."
            402 -> "Saldo OpenRouter tidak cukup."
            404 -> if (openRouter) "Model tidak tersedia. Untuk model gratis, cek openrouter.ai/settings/privacy." else "Model tidak ditemukan."
            429 -> "Batas pemakaian tercapai."
            400 -> "Cek ID model dan API key."
            else -> ""
        }
        return "HTTP $code. $hint ${why.take(300)} ${detail.take(200)}".trim()
    }

    private fun post(url: String, header: String, value: String, body: JSONObject): JSONObject {
        val c = URL(url).openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 15_000
            c.readTimeout = 120_000
            c.doOutput = true
            c.setRequestProperty("Content-Type", "application/json")
            c.setRequestProperty(header, value)
            c.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = c.responseCode
            val raw = (if (code in 200..299) c.inputStream else c.errorStream)?.bufferedReader()?.use { it.readText() }.orEmpty()
            if (code !in 200..299) {
                val error = runCatching { JSONObject(raw).getJSONObject("error") }.getOrNull()
                throw ApiError(code, describe(code, error, raw, url.contains("openrouter")))
            }
            return JSONObject(raw.trim())
        } finally {
            c.disconnect()
        }
    }
}

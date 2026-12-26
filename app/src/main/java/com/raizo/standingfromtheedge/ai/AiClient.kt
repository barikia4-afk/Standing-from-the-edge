package com.raizo.standingfromtheedge.ai

import android.os.Handler
import android.os.Looper
import com.raizo.standingfromtheedge.settings.SettingsStore
import org.json.JSONObject
import java.io.OutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Minimal OpenAI-compatible chat completions client.
 * Plain HTTP is permitted by network_security_config only for 127.0.0.1
 * and localhost; all other endpoints must use HTTPS.
 */
object AiClient {
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())

    fun isConfigured(store: SettingsStore): Boolean {
        val s = store.settings
        return s.aiBaseUrl.isNotBlank() && s.aiModel.isNotBlank()
    }

    /** Accepts a base URL, a /v1 base, or a full chat completions URL. */
    fun endpoint(baseUrl: String): String {
        val trimmed = baseUrl.trim().trimEnd('/')
        return when {
            trimmed.isEmpty() -> ""
            trimmed.endsWith("/chat/completions") -> trimmed
            trimmed.endsWith("/v1") -> "$trimmed/chat/completions"
            else -> "$trimmed/v1/chat/completions"
        }
    }

    fun send(
        store: SettingsStore,
        systemPrompt: String,
        userContent: String,
        callback: (Result<String>) -> Unit
    ) {
        val urlString = endpoint(store.settings.aiBaseUrl)
        val model = store.settings.aiModel.trim()
        val apiKey = store.getApiKey()
        executor.execute {
            val result = runCatching {
                require(urlString.isNotEmpty()) { "Set the AI base URL first" }
                require(model.isNotEmpty()) { "Set the AI model first" }
                val connection = URL(urlString).openConnection() as HttpURLConnection
                connection.requestMethod = "POST"
                connection.connectTimeout = 15000
                connection.readTimeout = 60000
                connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                if (apiKey.isNotEmpty()) {
                    connection.setRequestProperty("Authorization", "Bearer $apiKey")
                }
                connection.doOutput = true

                val body = JSONObject().apply {
                    put("model", model)
                    put("messages", org.json.JSONArray().apply {
                        put(JSONObject().apply {
                            put("role", "system")
                            put("content", systemPrompt)
                        })
                        put(JSONObject().apply {
                            put("role", "user")
                            put("content", userContent)
                        })
                    })
                }.toString()

                val out: OutputStream = connection.outputStream
                out.use { it.write(body.toByteArray(Charsets.UTF_8)) }

                val status = connection.responseCode
                val stream = if (status in 200..299) connection.inputStream else connection.errorStream
                val response = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
                connection.disconnect()
                if (status !in 200..299) {
                    error("Endpoint returned HTTP $status: ${response.take(300)}")
                }
                val json = JSONObject(response)
                val choices = json.optJSONArray("choices")
                if (choices == null || choices.length() == 0) {
                    error("Endpoint response contained no choices")
                }
                val message = choices.getJSONObject(0).optJSONObject("message")
                message?.optString("content", "")?.takeIf { it.isNotBlank() }
                    ?: error("Endpoint response contained no message content")
            }
            mainHandler.post { callback(result) }
        }
    }
}

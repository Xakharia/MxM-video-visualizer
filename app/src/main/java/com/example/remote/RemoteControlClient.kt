package com.example.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object RemoteControlClient {
    private fun normalizeBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        require(trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
            "TV address must start with http://"
        }
        return trimmed
    }

    suspend fun fetchState(baseUrl: String, clientName: String = "Android Phone"): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = normalizeBaseUrl(baseUrl)
            val encodedClient = URLEncoder.encode(clientName, "UTF-8")
            val url = URL("$cleanBase/api/remote/state?client=$encodedClient")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 2500
                readTimeout = 2500
            }
            try {
                if (conn.responseCode !in 200..299) {
                    error("Unable to connect (HTTP ${conn.responseCode}).")
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun sendAction(
        baseUrl: String,
        payload: JSONObject,
        clientName: String = "Android Phone",
    ): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = normalizeBaseUrl(baseUrl)
            payload.put("client", clientName)
            val url = URL("$cleanBase/api/remote/action")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 2500
                readTimeout = 2500
                setRequestProperty("Content-Type", "application/json")
            }
            try {
                conn.outputStream.use { it.write(payload.toString().toByteArray(Charsets.UTF_8)) }
                if (conn.responseCode !in 200..299) {
                    error("Remote command failed (HTTP ${conn.responseCode})")
                }
            } finally {
                conn.disconnect()
            }
        }
    }
}

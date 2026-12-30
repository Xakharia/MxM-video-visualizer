package com.example.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

object RemoteControlClient {
    suspend fun fetchState(baseUrl: String, pinCode: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            val url = URL("$cleanBase/api/remote/state?code=$pinCode")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 4000
                readTimeout = 4000
            }
            try {
                if (conn.responseCode !in 200..299) {
                    error("Connection rejected (HTTP ${conn.responseCode}). Check TV URL and PIN.")
                }
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                JSONObject(text)
            } finally {
                conn.disconnect()
            }
        }
    }

    suspend fun sendAction(baseUrl: String, pinCode: String, payload: JSONObject): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanBase = baseUrl.trim().trimEnd('/')
            payload.put("code", pinCode.trim())
            val url = URL("$cleanBase/api/remote/action")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 4000
                readTimeout = 4000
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

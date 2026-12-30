package com.example.remote

import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Inet4Address
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket

private const val TAG = "LocalWifiRemoteServer"

data class RemoteServerStatus(
    val running: Boolean = false,
    val baseUrl: String? = null,
    val port: Int = 8765,
    val connectedClients: Int = 0,
    val error: String? = null,
)

/**
 * Lightweight embedded HTTP server for local Wi-Fi phone-to-TV remote control.
 * Serves a dark mobile remote web UI at "/" plus JSON state/action API endpoints.
 */
class LocalWifiRemoteServer(
    private val pairCode: () -> String,
    private val stateProvider: () -> JSONObject,
    private val onRemoteAction: (JSONObject) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    @Volatile private var lastPollTimestamp = 0L

    fun getLocalIpAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
            ?.hostAddress
    }.getOrNull()

    fun start(port: Int = 8765): RemoteServerStatus {
        stop()
        return try {
            val socket = ServerSocket(port)
            serverSocket = socket
            val ip = getLocalIpAddress() ?: "127.0.0.1"
            val url = "http://$ip:$port"

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch { handleClient(client) }
                }
            }
            RemoteServerStatus(running = true, baseUrl = url, port = port)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start local remote server", e)
            RemoteServerStatus(running = false, error = e.message ?: "Unable to bind port $port")
        }
    }

    fun isClientRecentlyActive(): Boolean =
        lastPollTimestamp > 0L && (System.currentTimeMillis() - lastPollTimestamp) < 10_000L

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 5000
            val input = BufferedInputStream(s.getInputStream())
            val out = s.getOutputStream()

            val headerBytes = ByteArrayOutputStream()
            var prev3 = 0; var prev2 = 0; var prev1 = 0
            while (headerBytes.size() < 16_384) {
                val b = input.read()
                if (b == -1) break
                headerBytes.write(b)
                if (prev3 == '\r'.code && prev2 == '\n'.code && prev1 == '\r'.code && b == '\n'.code) break
                prev3 = prev2; prev2 = prev1; prev1 = b
            }
            val headerStr = headerBytes.toString("UTF-8")
            val lines = headerStr.split("\r\n")
            val requestLine = lines.firstOrNull().orEmpty().split(" ")
            if (requestLine.size < 2) return

            val method = requestLine[0]
            val fullPath = requestLine[1]
            val path = fullPath.substringBefore('?')
            val query = fullPath.substringAfter('?', "")
            val headers = lines.drop(1).mapNotNull {
                val idx = it.indexOf(':')
                if (idx > 0) it.substring(0, idx).trim().lowercase() to it.substring(idx + 1).trim() else null
            }.toMap()

            val contentLength = headers["content-length"]?.toIntOrNull()?.coerceIn(0, 64_000) ?: 0
            val bodyBytes = ByteArray(contentLength)
            var readTotal = 0
            while (readTotal < contentLength) {
                val n = input.read(bodyBytes, readTotal, contentLength - readTotal)
                if (n <= 0) break
                readTotal += n
            }
            val body = String(bodyBytes, 0, readTotal, Charsets.UTF_8)

            if (method == "OPTIONS") {
                writeResponse(out, 204, "text/plain", "")
                return
            }

            when {
                path == "/" || path == "/remote" -> {
                    writeResponse(out, 200, "text/html; charset=utf-8", buildMobileWebRemoteHtml())
                }
                path == "/api/remote/state" && method == "GET" -> {
                    val code = queryParam(query, "code")
                    if (code != pairCode()) {
                        writeResponse(out, 403, "application/json", """{"error":"Invalid PIN"}""")
                        return
                    }
                    lastPollTimestamp = System.currentTimeMillis()
                    writeResponse(out, 200, "application/json", stateProvider().toString())
                }
                path == "/api/remote/action" && method == "POST" -> {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    if (json == null || json.optString("code") != pairCode()) {
                        writeResponse(out, 403, "application/json", """{"error":"Invalid PIN"}""")
                        return
                    }
                    lastPollTimestamp = System.currentTimeMillis()
                    onRemoteAction(json)
                    writeResponse(out, 200, "application/json", """{"ok":true}""")
                }
                else -> {
                    writeResponse(out, 404, "application/json", """{"error":"Not found"}""")
                }
            }
        }
    }

    private fun queryParam(query: String, key: String): String {
        return query.split("&").firstOrNull { it.startsWith("$key=") }?.substringAfter('=') ?: ""
    }

    private fun writeResponse(out: java.io.OutputStream, status: Int, contentType: String, body: String) {
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status OK\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Access-Control-Allow-Origin: *\r\n")
            append("Access-Control-Allow-Headers: Content-Type\r\n")
            append("Connection: close\r\n\r\n")
        }
        out.write(header.toByteArray(Charsets.UTF_8))
        out.write(bytes)
        out.flush()
    }

    private fun buildMobileWebRemoteHtml(): String = """
        <!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <title>ClubViz Remote</title>
        <style>
          body{margin:0;padding:20px;font-family:system-ui,sans-serif;background:#050814;color:#f8fafc}
          h1{font-size:20px;color:#00f0ff;margin:0 0 12px}
          .row{display:flex;gap:8px;flex-wrap:wrap;margin:10px 0}
          button{flex:1;min-width:92px;padding:12px;border-radius:12px;border:1px solid #ffffff28;background:#141828;color:#fff;font-weight:600}
          button.primary{background:#00f0ff;color:#000}
          input[type=range]{width:100%}
        </style></head><body>
        <h1>ClubViz Remote</h1>
        <p id="status">Enter TV PIN in URL (?code=...) or below:</p>
        <input id="pin" placeholder="6-digit PIN" style="width:100%;padding:10px;border-radius:10px;background:#141828;color:#fff;border:1px solid #ffffff30;margin-bottom:10px">
        <div class="row">
          <button onclick="send({type:'prev_track'})">Prev</button>
          <button class="primary" onclick="send({type:'toggle_play'})">Play/Pause</button>
          <button onclick="send({type:'next_track'})">Next</button>
        </div>
        <div class="row">
          <button onclick="send({type:'set_theme',theme:'video_dancers'})">Dancers</button>
          <button onclick="send({type:'set_theme',theme:'ai_theme'})">AI Viz</button>
          <button onclick="send({type:'set_theme',theme:'cyber'})">Cyber</button>
          <button onclick="send({type:'set_theme',theme:'liquid'})">Liquid</button>
          <button onclick="send({type:'set_theme',theme:'minimal'})">Minimal</button>
          <button onclick="send({type:'set_theme',theme:'strobe'})">Strobe</button>
          <button onclick="send({type:'set_theme',theme:'silhouette'})">Crowd</button>
        </div>
        <label>Volume <input type="range" min="0" max="100" value="80" oninput="send({type:'set_volume',volume:this.value/100})"></label>
        <div class="row"><button onclick="send({type:'toggle_strobe'})">Toggle Strobe</button></div>
        <script>
          const p = new URLSearchParams(location.search).get('code') || '';
          const pinEl = document.getElementById('pin'); pinEl.value = p;
          function send(action){
            action.code = pinEl.value.trim();
            fetch('/api/remote/action',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(action)})
              .then(r=>document.getElementById('status').textContent=r.ok?'Connected ✓':'Check PIN')
              .catch(()=>document.getElementById('status').textContent='Offline');
          }
        </script></body></html>
    """.trimIndent()

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun release() {
        stop()
        scope.cancel()
    }
}

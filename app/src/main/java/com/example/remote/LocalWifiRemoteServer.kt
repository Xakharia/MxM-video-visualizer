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
import java.net.URLDecoder

private const val TAG = "LocalWifiRemoteServer"
private val ALLOWED_REMOTE_ACTIONS = setOf(
    "toggle_play",
    "next_track",
    "prev_track",
    "set_theme",
    "set_volume",
    "toggle_strobe",
)

data class RemoteServerStatus(
    val running: Boolean = false,
    val baseUrl: String? = null,
    val port: Int = 8765,
    val connectedClients: Int = 0,
    val error: String? = null,
)

/**
 * Lightweight embedded HTTP server for zero-code same-Wi-Fi phone-to-TV remote control.
 * Restricts connections strictly to local LAN / loopback addresses and serves both a
 * dark mobile web remote UI at "/" and JSON state/action API endpoints.
 */
class LocalWifiRemoteServer(
    private val deviceNameProvider: () -> String,
    private val stateProvider: () -> JSONObject,
    private val onClientSeen: (String) -> Unit = {},
    private val onRemoteAction: (JSONObject) -> Unit,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var serverSocket: ServerSocket? = null
    private var acceptJob: Job? = null
    @Volatile private var lastPollTimestamp = 0L
    @Volatile private var lastClientName: String? = null

    fun getLocalIpAddress(): String? = runCatching {
        NetworkInterface.getNetworkInterfaces()?.toList()
            ?.filter { it.isUp && !it.isLoopback }
            ?.flatMap { it.inetAddresses.toList() }
            ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address && it.isSiteLocalAddress }
            ?.hostAddress
            ?: NetworkInterface.getNetworkInterfaces()?.toList()
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { !it.isLoopbackAddress && it is Inet4Address }
                ?.hostAddress
    }.getOrNull()

    fun start(preferredPort: Int = 8765): RemoteServerStatus {
        stop()
        return try {
            val socket = runCatching { ServerSocket(preferredPort) }
                .getOrElse { ServerSocket(0) }
            serverSocket = socket
            val boundPort = socket.localPort
            val ip = getLocalIpAddress() ?: "127.0.0.1"
            val url = "http://$ip:$boundPort"

            acceptJob = scope.launch {
                while (isActive && !socket.isClosed) {
                    val client = runCatching { socket.accept() }.getOrNull() ?: break
                    launch { handleClient(client) }
                }
            }
            RemoteServerStatus(running = true, baseUrl = url, port = boundPort)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start local remote server", e)
            RemoteServerStatus(running = false, error = e.message ?: "Unable to start Wi-Fi server")
        }
    }

    fun isClientRecentlyActive(): Boolean =
        lastPollTimestamp > 0L && (System.currentTimeMillis() - lastPollTimestamp) < 12_000L

    fun getLastClientName(): String? =
        if (isClientRecentlyActive()) lastClientName else null

    private fun handleClient(socket: Socket) {
        socket.use { s ->
            s.soTimeout = 5000
            val out = s.getOutputStream()

            // Only accept connections originating on the local Wi-Fi network / loopback
            if (!isLocalLanAddress(s.inetAddress)) {
                writeResponse(out, 403, "application/json", """{"error":"Local Wi-Fi only"}""")
                return
            }

            val input = BufferedInputStream(s.getInputStream())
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

            when {
                path == "/" || path == "/remote" -> {
                    writeResponse(out, 200, "text/html; charset=utf-8", buildMobileWebRemoteHtml())
                }
                path == "/api/remote/state" && method == "GET" -> {
                    val rawClient = queryParam(query, "client")
                    val clientName = sanitizeDeviceName(rawClient.ifBlank { "Wi-Fi Phone" })
                    recordClient(clientName)
                    val payload = stateProvider().apply {
                        put("deviceName", deviceNameProvider())
                    }
                    writeResponse(out, 200, "application/json", payload.toString())
                }
                path == "/api/remote/action" && method == "POST" -> {
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    val actionType = json?.optString("type").orEmpty()
                    if (json == null || actionType !in ALLOWED_REMOTE_ACTIONS) {
                        writeResponse(out, 400, "application/json", """{"error":"Invalid action"}""")
                        return
                    }
                    val clientName = sanitizeDeviceName(json.optString("client", "Wi-Fi Phone"))
                    recordClient(clientName)
                    if (actionType == "set_volume") {
                        json.put("volume", json.optDouble("volume", 0.8).coerceIn(0.0, 1.0))
                    }
                    onRemoteAction(json)
                    writeResponse(out, 200, "application/json", """{"ok":true}""")
                }
                else -> {
                    writeResponse(out, 404, "application/json", """{"error":"Not found"}""")
                }
            }
        }
    }

    private fun recordClient(name: String) {
        lastPollTimestamp = System.currentTimeMillis()
        lastClientName = name
        onClientSeen(name)
    }

    private fun queryParam(query: String, key: String): String {
        val raw = query.split("&").firstOrNull { it.startsWith("$key=") }?.substringAfter('=') ?: return ""
        return runCatching { URLDecoder.decode(raw, "UTF-8") }.getOrDefault(raw)
    }

    private fun writeResponse(out: java.io.OutputStream, status: Int, contentType: String, body: String) {
        val reason = when (status) {
            200 -> "OK"
            400 -> "Bad Request"
            403 -> "Forbidden"
            404 -> "Not Found"
            else -> "Status"
        }
        val bytes = body.toByteArray(Charsets.UTF_8)
        val header = buildString {
            append("HTTP/1.1 $status $reason\r\n")
            append("Content-Type: $contentType\r\n")
            append("Content-Length: ${bytes.size}\r\n")
            append("Cache-Control: no-store\r\n")
            append("X-Content-Type-Options: nosniff\r\n")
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
          h1{font-size:20px;color:#00f0ff;margin:0 0 8px}
          #status{font-size:14px;color:#a3e635;margin:0 0 14px}
          .row{display:flex;gap:8px;flex-wrap:wrap;margin:10px 0}
          button{flex:1;min-width:92px;padding:12px;border-radius:12px;border:1px solid #ffffff28;background:#141828;color:#fff;font-weight:600}
          button.primary{background:#00f0ff;color:#000}
          input[type=range]{width:100%}
        </style></head><body>
        <h1>ClubViz Remote</h1>
        <p id="status">Connecting on Wi-Fi...</p>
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
        <label>Volume <input id="vol" type="range" min="0" max="100" value="80" oninput="send({type:'set_volume',volume:this.value/100})"></label>
        <div class="row"><button onclick="send({type:'toggle_strobe'})">Toggle Strobe</button></div>
        <script>
          const statusEl = document.getElementById('status');
          function ping(){
            fetch('/api/remote/state?client=Web%20Remote')
              .then(r=>r.json())
              .then(d=>{
                statusEl.textContent='Connected • ' + (d.trackTitle || d.deviceName || 'TV Ready');
                if(typeof d.volume==='number') document.getElementById('vol').value=Math.round(d.volume*100);
              })
              .catch(()=>statusEl.textContent='Offline — check Wi-Fi');
          }
          function send(action){
            action.client = 'Web Remote';
            fetch('/api/remote/action',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(action)})
              .then(r=>statusEl.textContent=r.ok?'Connected ✓':'Unable to send')
              .catch(()=>statusEl.textContent='Offline');
          }
          ping();
          setInterval(ping, 5000);
        </script></body></html>
    """.trimIndent()

    fun stop() {
        acceptJob?.cancel()
        acceptJob = null
        lastPollTimestamp = 0L
        lastClientName = null
        runCatching { serverSocket?.close() }
        serverSocket = null
    }

    fun release() {
        stop()
        scope.cancel()
    }
}

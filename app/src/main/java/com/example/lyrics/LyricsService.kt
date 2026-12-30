package com.example.lyrics

import com.example.data.ClubTrackItem
import com.example.data.LyricLine
import com.example.data.LyricSourceStatus
import com.example.data.LyricSourceType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

object LyricsService {
    private val lrcLineRegex = Regex("""\[(\d{1,2}):(\d{2})(?:\.(\d{1,3}))?](.*)""")

    fun parseLrc(lrcText: String): List<LyricLine> {
        val result = mutableListOf<LyricLine>()
        lrcText.lineSequence().forEach { line ->
            val matches = lrcLineRegex.findAll(line).toList()
            if (matches.isNotEmpty()) {
                val text = line.substring(matches.last().range.last + 1).trim()
                if (text.isNotEmpty()) {
                    for (m in matches) {
                        val min = m.groupValues[1].toIntOrNull() ?: 0
                        val sec = m.groupValues[2].toIntOrNull() ?: 0
                        val fracStr = m.groupValues[3]
                        val frac = when (fracStr.length) {
                            1 -> (fracStr.toFloatOrNull() ?: 0f) / 10f
                            2 -> (fracStr.toFloatOrNull() ?: 0f) / 100f
                            3 -> (fracStr.toFloatOrNull() ?: 0f) / 1000f
                            else -> 0f
                        }
                        result.add(LyricLine(min * 60f + sec + frac, text))
                    }
                }
            }
        }
        return result.sortedBy { it.timeSec }
    }

    suspend fun fetchOnlineLyrics(title: String, artist: String): List<LyricLine> = withContext(Dispatchers.IO) {
        if (title.isBlank()) return@withContext emptyList()
        try {
            val qTitle = URLEncoder.encode(title, "UTF-8")
            val qArtist = URLEncoder.encode(artist, "UTF-8")
            val url = URL("https://lrclib.net/api/get?track_name=$qTitle&artist_name=$qArtist")
            val conn = (url.openConnection() as HttpURLConnection).apply {
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "ClubMusicVisualizer/1.0")
            }
            try {
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val synced = json.optString("syncedLyrics", "")
                    if (synced.isNotBlank()) return@withContext parseLrc(synced)
                    val plain = json.optString("plainLyrics", "")
                    if (plain.isNotBlank()) {
                        return@withContext plain.lines()
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .mapIndexed { idx, txt -> LyricLine(idx * 4.5f, txt) }
                    }
                }
            } finally {
                conn.disconnect()
            }
            emptyList()
        } catch (_: Exception) {
            emptyList()
        }
    }

    suspend fun resolveLyrics(
        track: ClubTrackItem,
        preferredSource: LyricSourceType,
        customLrcText: String?,
        customLrcFileName: String?,
    ): Pair<List<LyricLine>, List<LyricSourceStatus>> {
        val embedded = track.lyrics
        val lrcLines = if (!customLrcText.isNullOrBlank()) parseLrc(customLrcText) else emptyList()
        val online = if (preferredSource == LyricSourceType.ONLINE || (embedded.isEmpty() && lrcLines.isEmpty())) {
            fetchOnlineLyrics(track.title, track.artist)
        } else {
            emptyList()
        }

        val statuses = listOf(
            LyricSourceStatus(
                type = LyricSourceType.EMBEDDED,
                label = "Built-in Lyrics",
                available = embedded.isNotEmpty(),
                count = embedded.size,
                description = if (embedded.isNotEmpty()) "${embedded.size} synced lines" else "None for this track",
            ),
            LyricSourceStatus(
                type = LyricSourceType.ONLINE,
                label = "Online (LRCLIB)",
                available = online.isNotEmpty(),
                count = online.size,
                description = if (online.isNotEmpty()) "${online.size} lines fetched" else "Tap to query LRCLIB",
            ),
            LyricSourceStatus(
                type = LyricSourceType.LRC_FILE,
                label = "Local .LRC File",
                available = lrcLines.isNotEmpty(),
                count = lrcLines.size,
                description = if (lrcLines.isNotEmpty()) (customLrcFileName ?: "${lrcLines.size} lines") else "Import .lrc or .txt",
                fileName = customLrcFileName,
            ),
        )

        val chosen = when (preferredSource) {
            LyricSourceType.LRC_FILE -> lrcLines.ifEmpty { embedded.ifEmpty { online } }
            LyricSourceType.ONLINE -> online.ifEmpty { embedded.ifEmpty { lrcLines } }
            LyricSourceType.EMBEDDED -> embedded.ifEmpty { lrcLines.ifEmpty { online } }
        }
        return chosen to statuses
    }

    fun getCurrentLineIndex(lines: List<LyricLine>, positionSec: Float): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            if (lines[i].timeSec <= positionSec + 0.1f) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}

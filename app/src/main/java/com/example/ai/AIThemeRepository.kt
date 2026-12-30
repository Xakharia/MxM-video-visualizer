package com.example.ai

import android.util.Log
import com.example.data.AIThemeConfig
import com.example.data.AIThemeGeometry
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "AIThemeRepository"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

sealed interface AiGenerationState {
    data object Idle : AiGenerationState
    data object Loading : AiGenerationState
    data class Streaming(val status: String) : AiGenerationState
    data class Success(val theme: AIThemeConfig) : AiGenerationState
    data class Error(val message: String) : AiGenerationState
}

/**
 * Generates structured club visualizer configurations via Firebase AI Logic (Gemini).
 * Uses gemini-4-hydrogen (ThinkingLevel.LOW) with automatic failover to
 * gemini-3.5-flash-lite (ThinkingLevel.MINIMAL) on transient errors only.
 */
class AIThemeRepository {
    private val themeSchema = Schema.obj(
        properties = mapOf(
            "name" to Schema.string(description = "Short catchy name (2-4 words) for the visualizer theme"),
            "description" to Schema.string(description = "One sentence description of the visual scene"),
            "backgroundColor" to Schema.string(description = "Dark background hex color like #04020a"),
            "palette" to Schema.array(
                items = Schema.string(description = "Vibrant hex color #RRGGBB"),
                description = "Exactly 5 vibrant neon hex colors"
            ),
            "geometry" to Schema.enumeration(
                values = AIThemeGeometry.entries.map { it.id },
                description = "Primary generative geometry"
            ),
            "particleShape" to Schema.enumeration(
                values = listOf("circle", "diamond", "star", "laser_line", "glyph"),
                description = "Particle shape"
            ),
            "elementCount" to Schema.integer(description = "Element count between 24 and 140"),
            "speed" to Schema.double(description = "Animation speed between 0.5 and 2.8"),
            "trailPersistence" to Schema.double(description = "Motion trail amount between 0.1 and 0.75"),
            "glowIntensity" to Schema.double(description = "Glow intensity between 0.4 and 1.0"),
            "symmetry" to Schema.integer(description = "Radial symmetry between 3 and 12"),
            "bassReaction" to Schema.enumeration(
                values = listOf("expand", "rotate_fast", "shockwave", "color_shift", "jitter", "bounce"),
                description = "How geometry reacts to bass"
            ),
            "beatReaction" to Schema.enumeration(
                values = listOf("flash", "pulse_particles", "invert", "spawn_burst", "orbit_snap"),
                description = "How geometry reacts to beats"
            ),
            "kickReaction" to Schema.enumeration(
                values = listOf("camera_shake", "heavy_ripple", "strobe_glow", "zoom_punch"),
                description = "How geometry reacts to kick drums"
            ),
            "trebleReaction" to Schema.enumeration(
                values = listOf("sparkle", "line_jitter", "frequency_ribbons", "shimmer"),
                description = "How geometry reacts to treble"
            ),
            "wireframe" to Schema.boolean(description = "Use wireframe strokes"),
            "lineThickness" to Schema.double(description = "Line thickness between 1.0 and 4.5"),
            "audioScale" to Schema.double(description = "Audio reactivity scale between 1.0 and 2.4"),
        )
    )

    private fun buildConfig(level: ThinkingLevel) = generationConfig {
        responseMimeType = "application/json"
        responseSchema = themeSchema
        maxOutputTokens = 4096
        thinkingConfig = thinkingConfig {
            thinkingLevel = level
        }
    }

    private val primaryModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-4-hydrogen",
            generationConfig = buildConfig(ThinkingLevel.LOW),
            systemInstruction = content {
                text("You are an expert nightclub visual designer. Given a mood or visual prompt, design a dramatic, dark-background, high-contrast audio-reactive visualizer configuration matching the requested schema.")
            }
        )
    }

    private val fallbackModel by lazy {
        Firebase.ai.generativeModel(
            modelName = "gemini-3.5-flash-lite",
            generationConfig = buildConfig(ThinkingLevel.MINIMAL),
            systemInstruction = content {
                text("You are an expert nightclub visual designer. Given a mood or visual prompt, design a dramatic, dark-background, high-contrast audio-reactive visualizer configuration matching the requested schema.")
            }
        )
    }

    private fun isTransientFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    suspend fun generateTheme(
        prompt: String,
        onStatus: (String) -> Unit = {},
    ): AIThemeConfig {
        val trimmed = prompt.trim()
        require(trimmed.isNotEmpty()) { "Please enter a visual theme description." }

        val fullJson = try {
            withTimeout(PRIMARY_TIMEOUT_MS) { streamJson(primaryModel, trimmed, onStatus) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary AI model timed out; trying fallback", e)
            onStatus("Refining visualizer with backup generator...")
            withTimeout(FALLBACK_TIMEOUT_MS) { streamJson(fallbackModel, trimmed, onStatus) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientFailure(e)) throw e
            Log.w(TAG, "Primary AI model hit transient error; trying fallback", e)
            onStatus("Retrying visualizer generation...")
            withTimeout(FALLBACK_TIMEOUT_MS) { streamJson(fallbackModel, trimmed, onStatus) }
        }

        if (fullJson.isBlank()) {
            error("AI returned an empty visualizer configuration.")
        }

        val obj = JSONObject(fullJson)
        val paletteArr = obj.optJSONArray("palette")
        val palette = mutableListOf<String>()
        if (paletteArr != null) {
            for (i in 0 until paletteArr.length()) {
                val hex = paletteArr.optString(i).trim()
                if (hex.startsWith("#")) palette.add(hex)
            }
        }
        if (palette.isEmpty()) {
            palette.addAll(listOf("#00f0ff", "#ff007f", "#7928ca", "#00ff88", "#ffe600"))
        }

        return AIThemeConfig(
            id = "ai_theme_${System.currentTimeMillis()}",
            name = obj.optString("name", "Custom AI Vision").ifBlank { "Custom AI Vision" },
            prompt = trimmed,
            description = obj.optString("description", "AI-crafted audio-reactive scene."),
            backgroundColor = obj.optString("backgroundColor", "#04020a").ifBlank { "#04020a" },
            palette = palette,
            geometry = AIThemeGeometry.fromId(obj.optString("geometry")),
            particleShape = obj.optString("particleShape", "star"),
            elementCount = obj.optInt("elementCount", 64).coerceIn(16, 180),
            speed = obj.optDouble("speed", 1.3).toFloat().coerceIn(0.3f, 3.0f),
            trailPersistence = obj.optDouble("trailPersistence", 0.35).toFloat().coerceIn(0.05f, 0.85f),
            glowIntensity = obj.optDouble("glowIntensity", 0.85).toFloat().coerceIn(0.3f, 1.0f),
            symmetry = obj.optInt("symmetry", 6).coerceIn(2, 12),
            bassReaction = obj.optString("bassReaction", "expand"),
            beatReaction = obj.optString("beatReaction", "pulse_particles"),
            kickReaction = obj.optString("kickReaction", "camera_shake"),
            trebleReaction = obj.optString("trebleReaction", "sparkle"),
            blendMode = "lighter",
            wireframe = obj.optBoolean("wireframe", true),
            lineThickness = obj.optDouble("lineThickness", 2.0).toFloat().coerceIn(1f, 5f),
            audioScale = obj.optDouble("audioScale", 1.5).toFloat().coerceIn(0.8f, 2.5f),
            createdAt = System.currentTimeMillis(),
            isLiked = false,
        )
    }

    private suspend fun streamJson(
        model: GenerativeModel,
        prompt: String,
        onStatus: (String) -> Unit,
    ): String {
        val sb = StringBuilder()
        var firstTextSeen = false
        model.generateContentStream(
            "Create a club music visualizer configuration for: $prompt"
        ).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) {
                if (!firstTextSeen) {
                    firstTextSeen = true
                    onStatus("Synthesizing neon geometry...")
                }
                sb.append(delta)
            }
        }
        return sb.toString()
    }
}

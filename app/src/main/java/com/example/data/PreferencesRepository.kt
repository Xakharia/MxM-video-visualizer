package com.example.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.random.Random

private const val PREFS_NAME = "club_visualizer_prefs_v1"
private const val KEY_APP_STATE = "app_state"
private const val KEY_SAVED_AI_THEMES = "saved_ai_themes"
private const val KEY_USER_PRESETS = "user_presets"
private const val KEY_USER_CLIPS = "user_clips"
private const val KEY_STROBE_ACK = "strobe_ack"
private const val KEY_TV_PAIR_CODE = "tv_pair_code"
private const val KEY_TV_PROFILE = "tv_profile"

class PreferencesRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun loadInitialState(): VisualizerState {
        val strobeAck = prefs.getBoolean(KEY_STROBE_ACK, false)
        val pairCode = prefs.getString(KEY_TV_PAIR_CODE, null) ?: generatePairCode().also {
            prefs.edit().putString(KEY_TV_PAIR_CODE, it).apply()
        }
        val tvProfileId = prefs.getString(KEY_TV_PROFILE, TvPerformanceProfile.STANDARD.id)
        val tvProfile = TvPerformanceProfile.entries.firstOrNull { it.id == tvProfileId }
            ?: TvPerformanceProfile.STANDARD

        val savedAi = loadAiThemes()
        val userPresets = loadUserPresets()
        val userClips = loadUserClips()
        val allClips = userClips + BUILT_IN_DANCER_CLIPS

        val raw = prefs.getString(KEY_APP_STATE, null)
        val json = if (raw != null) runCatching { JSONObject(raw) }.getOrNull() else null

        if (json == null) {
            return VisualizerState(
                strobeWarningAck = strobeAck,
                tvPairCode = pairCode,
                tvProfile = tvProfile,
                savedAiThemes = savedAi,
                aiTheme = savedAi.first(),
                presets = BUILT_IN_PRESETS + userPresets,
                dancerClips = allClips,
            )
        }

        val tmJson = json.optJSONObject("tmConfig")
        val beatJson = json.optJSONObject("beatRhythm")
        val assigned = mutableListOf<String>()
        tmJson?.optJSONArray("assignedClipIds")?.let { arr ->
            for (i in 0 until arr.length()) assigned.add(arr.optString(i))
        }
        while (assigned.size < 3) {
            assigned.add(BUILT_IN_DANCER_CLIPS[assigned.size % BUILT_IN_DANCER_CLIPS.size].id)
        }
        val activeIds = mutableListOf<String>()
        tmJson?.optJSONArray("activeClipIds")?.let { arr ->
            for (i in 0 until arr.length()) activeIds.add(arr.optString(i))
        }

        val activeFonts = mutableListOf<LyricFont>()
        json.optJSONArray("activeFonts")?.let { arr ->
            for (i in 0 until arr.length()) activeFonts.add(LyricFont.fromName(arr.optString(i)))
        }
        if (activeFonts.isEmpty()) {
            activeFonts.addAll(listOf(LyricFont.SYNE, LyricFont.ORBITRON, LyricFont.OUTFIT))
        }

        val trackIdx = json.optInt("currentTrackIndex", 0).coerceIn(0, BUILT_IN_TRACKS.lastIndex)
        val activeAiId = json.optString("activeAiThemeId", savedAi.first().id)
        val activeAi = savedAi.firstOrNull { it.id == activeAiId } ?: savedAi.first()

        return VisualizerState(
            theme = VisualThemeType.fromId(json.optString("theme")),
            audioSource = AudioSourceType.NONE, // Always start safe in Autonomous mode on launch
            backgroundColor = json.optString("backgroundColor", "#000000"),
            intensity = json.optDouble("intensity", 1.0).toFloat(),
            bassSensitivity = json.optDouble("bassSensitivity", 1.0).toFloat(),
            beatSensitivity = json.optDouble("beatSensitivity", 1.0).toFloat(),
            blurAmount = json.optDouble("blurAmount", 0.0).toFloat(),
            motionBlur = json.optDouble("motionBlur", 0.35).toFloat(),
            fpsLimit = json.optInt("fpsLimit", 30).let { if (it == 0 || it == 30 || it >= 60) it else 30 },
            offsetX = json.optDouble("offsetX", 0.0).toFloat(),
            offsetY = json.optDouble("offsetY", 0.0).toFloat(),
            strobeEnabled = false, // Require intentional activation per session for safety
            strobeIntensity = json.optDouble("strobeIntensity", 0.85).toFloat(),
            strobeSensitivity = json.optDouble("strobeSensitivity", 0.75).toFloat().coerceIn(0.05f, 0.9f),
            strobeColor = json.optString("strobeColor", "#ffffff"),
            strobeMode = StrobeTriggerMode.fromId(json.optString("strobeMode")),
            strobeSpeedHz = json.optDouble("strobeSpeedHz", 8.0).toFloat().coerceIn(1f, 20f),
            reducedFlashMode = json.optBoolean("reducedFlashMode", false),
            strobeWarningAck = strobeAck,
            tmConfig = TMDancersConfig(
                tileCount = tmJson?.optInt("tileCount", 3)?.coerceIn(1, 3) ?: 3,
                fitMode = tmJson?.optString("fitMode", "fit") ?: "fit",
                playMode = tmJson?.optString("playMode", "loop") ?: "loop",
                changeInterval = tmJson?.optString("changeInterval", "30") ?: "30",
                stagger = tmJson?.optBoolean("stagger", true) ?: true,
                zoomMode = tmJson?.optString("zoomMode", "beats") ?: "beats",
                zoomBeats = tmJson?.optInt("zoomBeats", 32) ?: 32,
                zoomSeconds = tmJson?.optInt("zoomSeconds", 15) ?: 15,
                zoomSync = tmJson?.optString("zoomSync", "synced") ?: "synced",
                activeClipIds = activeIds,
                assignedClipIds = assigned.take(3),
                showVisualizerBars = tmJson?.optBoolean("showVisualizerBars", true) ?: true,
                visualizerBarsStyle = VisualizerBarsStyle.fromId(tmJson?.optString("visualizerBarsStyle")),
                visualizerBarsMotionBlur = tmJson?.optBoolean("visualizerBarsMotionBlur", true) ?: true,
                visualizerBarsMotionBlurAmount = tmJson?.optDouble("visualizerBarsMotionBlurAmount", 0.65)?.toFloat() ?: 0.65f,
                visualizerBarsLayer = tmJson?.optString("visualizerBarsLayer", "behind") ?: "behind",
                moveWithVisualizerPosition = tmJson?.optBoolean("moveWithVisualizerPosition", false) ?: false,
            ),
            beatRhythm = BeatRhythmConfig(
                enabled = beatJson?.optBoolean("enabled", true) ?: true,
                cadence = BeatCadence.fromId(beatJson?.optString("cadence")),
                colorMode = BeatColorMode.fromId(beatJson?.optString("colorMode")),
                customColor = beatJson?.optString("customColor", "#00f0ff") ?: "#00f0ff",
                intensity = beatJson?.optDouble("intensity", 0.65)?.toFloat() ?: 0.65f,
                style = BeatBreathStyle.fromId(beatJson?.optString("style")),
                showBpmHud = beatJson?.optBoolean("showBpmHud", true) ?: true,
            ),
            aiTheme = activeAi,
            savedAiThemes = savedAi,
            presets = BUILT_IN_PRESETS + userPresets,
            dancerClips = allClips,
            currentTrackIndex = trackIdx,
            currentTrack = BUILT_IN_TRACKS[trackIdx],
            volume = json.optDouble("volume", 0.8).toFloat().coerceIn(0f, 1f),
            lyricsEnabled = json.optBoolean("lyricsEnabled", true),
            lyricSourceChoice = LyricSourceType.fromId(json.optString("lyricSourceChoice")),
            activeFonts = activeFonts.take(3),
            selectedLyricEffect = LyricEffect.fromId(json.optString("selectedLyricEffect", "random")),
            customLrcFileName = json.optString("customLrcFileName").takeIf { it.isNotBlank() },
            customLrcText = json.optString("customLrcText").takeIf { it.isNotBlank() },
            tvProfile = tvProfile,
            tvPairCode = pairCode,
        )
    }

    fun saveState(state: VisualizerState) {
        val tmJson = JSONObject().apply {
            put("tileCount", state.tmConfig.tileCount)
            put("fitMode", state.tmConfig.fitMode)
            put("playMode", state.tmConfig.playMode)
            put("changeInterval", state.tmConfig.changeInterval)
            put("stagger", state.tmConfig.stagger)
            put("zoomMode", state.tmConfig.zoomMode)
            put("zoomBeats", state.tmConfig.zoomBeats)
            put("zoomSeconds", state.tmConfig.zoomSeconds)
            put("zoomSync", state.tmConfig.zoomSync)
            put("activeClipIds", JSONArray(state.tmConfig.activeClipIds))
            put("assignedClipIds", JSONArray(state.tmConfig.assignedClipIds))
            put("showVisualizerBars", state.tmConfig.showVisualizerBars)
            put("visualizerBarsStyle", state.tmConfig.visualizerBarsStyle.id)
            put("visualizerBarsMotionBlur", state.tmConfig.visualizerBarsMotionBlur)
            put("visualizerBarsMotionBlurAmount", state.tmConfig.visualizerBarsMotionBlurAmount.toDouble())
            put("visualizerBarsLayer", state.tmConfig.visualizerBarsLayer)
            put("moveWithVisualizerPosition", state.tmConfig.moveWithVisualizerPosition)
        }
        val beatJson = JSONObject().apply {
            put("enabled", state.beatRhythm.enabled)
            put("cadence", state.beatRhythm.cadence.id)
            put("colorMode", state.beatRhythm.colorMode.id)
            put("customColor", state.beatRhythm.customColor)
            put("intensity", state.beatRhythm.intensity.toDouble())
            put("style", state.beatRhythm.style.id)
            put("showBpmHud", state.beatRhythm.showBpmHud)
        }
        val json = JSONObject().apply {
            put("theme", state.theme.id)
            put("backgroundColor", state.backgroundColor)
            put("intensity", state.intensity.toDouble())
            put("bassSensitivity", state.bassSensitivity.toDouble())
            put("beatSensitivity", state.beatSensitivity.toDouble())
            put("blurAmount", state.blurAmount.toDouble())
            put("motionBlur", state.motionBlur.toDouble())
            put("fpsLimit", state.fpsLimit)
            put("offsetX", state.offsetX.toDouble())
            put("offsetY", state.offsetY.toDouble())
            put("strobeIntensity", state.strobeIntensity.toDouble())
            put("strobeSensitivity", state.strobeSensitivity.toDouble())
            put("strobeColor", state.strobeColor)
            put("strobeMode", state.strobeMode.id)
            put("strobeSpeedHz", state.strobeSpeedHz.toDouble())
            put("reducedFlashMode", state.reducedFlashMode)
            put("activeAiThemeId", state.aiTheme.id)
            put("currentTrackIndex", state.currentTrackIndex)
            put("volume", state.volume.toDouble())
            put("lyricsEnabled", state.lyricsEnabled)
            put("lyricSourceChoice", state.lyricSourceChoice.id)
            put("activeFonts", JSONArray(state.activeFonts.map { it.displayName }))
            put("selectedLyricEffect", state.selectedLyricEffect.id)
            put("customLrcFileName", state.customLrcFileName ?: "")
            put("customLrcText", state.customLrcText ?: "")
            put("tmConfig", tmJson)
            put("beatRhythm", beatJson)
        }
        prefs.edit()
            .putString(KEY_APP_STATE, json.toString())
            .putBoolean(KEY_STROBE_ACK, state.strobeWarningAck)
            .putString(KEY_TV_PAIR_CODE, state.tvPairCode)
            .putString(KEY_TV_PROFILE, state.tvProfile.id)
            .apply()
    }

    fun saveAiThemes(themes: List<AIThemeConfig>) {
        val arr = JSONArray()
        themes.forEach { t ->
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("prompt", t.prompt)
                put("description", t.description)
                put("backgroundColor", t.backgroundColor)
                put("palette", JSONArray(t.palette))
                put("geometry", t.geometry.id)
                put("particleShape", t.particleShape)
                put("elementCount", t.elementCount)
                put("speed", t.speed.toDouble())
                put("trailPersistence", t.trailPersistence.toDouble())
                put("glowIntensity", t.glowIntensity.toDouble())
                put("symmetry", t.symmetry)
                put("bassReaction", t.bassReaction)
                put("beatReaction", t.beatReaction)
                put("kickReaction", t.kickReaction)
                put("trebleReaction", t.trebleReaction)
                put("blendMode", t.blendMode)
                put("wireframe", t.wireframe)
                put("lineThickness", t.lineThickness.toDouble())
                put("audioScale", t.audioScale.toDouble())
                put("createdAt", t.createdAt)
                put("isLiked", t.isLiked)
            })
        }
        prefs.edit().putString(KEY_SAVED_AI_THEMES, arr.toString()).apply()
    }

    private fun loadAiThemes(): List<AIThemeConfig> {
        val raw = prefs.getString(KEY_SAVED_AI_THEMES, null) ?: return listOf(DEFAULT_AI_THEME)
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<AIThemeConfig>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val paletteArr = o.optJSONArray("palette")
                val palette = mutableListOf<String>()
                if (paletteArr != null) {
                    for (j in 0 until paletteArr.length()) palette.add(paletteArr.optString(j))
                }
                list.add(
                    AIThemeConfig(
                        id = o.optString("id", "ai_${i}"),
                        name = o.optString("name", "AI Theme"),
                        prompt = o.optString("prompt", ""),
                        description = o.optString("description", ""),
                        backgroundColor = o.optString("backgroundColor", "#04020a"),
                        palette = if (palette.isNotEmpty()) palette else DEFAULT_AI_THEME.palette,
                        geometry = AIThemeGeometry.fromId(o.optString("geometry")),
                        particleShape = o.optString("particleShape", "star"),
                        elementCount = o.optInt("elementCount", 64).coerceIn(16, 180),
                        speed = o.optDouble("speed", 1.4).toFloat(),
                        trailPersistence = o.optDouble("trailPersistence", 0.35).toFloat(),
                        glowIntensity = o.optDouble("glowIntensity", 0.85).toFloat(),
                        symmetry = o.optInt("symmetry", 6).coerceIn(1, 12),
                        bassReaction = o.optString("bassReaction", "expand"),
                        beatReaction = o.optString("beatReaction", "pulse_particles"),
                        kickReaction = o.optString("kickReaction", "camera_shake"),
                        trebleReaction = o.optString("trebleReaction", "sparkle"),
                        blendMode = o.optString("blendMode", "lighter"),
                        wireframe = o.optBoolean("wireframe", true),
                        lineThickness = o.optDouble("lineThickness", 2.0).toFloat(),
                        audioScale = o.optDouble("audioScale", 1.6).toFloat(),
                        createdAt = o.optLong("createdAt", System.currentTimeMillis()),
                        isLiked = o.optBoolean("isLiked", false),
                    )
                )
            }
            if (list.isEmpty()) listOf(DEFAULT_AI_THEME) else list
        }.getOrDefault(listOf(DEFAULT_AI_THEME))
    }

    fun saveUserPresets(presets: List<Preset>) {
        val arr = JSONArray()
        presets.filter { !it.isBuiltIn }.forEach { p ->
            arr.put(JSONObject().apply {
                put("id", p.id)
                put("name", p.name)
                put("theme", p.theme.id)
                put("backgroundColor", p.backgroundColor)
                put("intensity", p.intensity.toDouble())
                put("bassSensitivity", p.bassSensitivity.toDouble())
                put("beatSensitivity", p.beatSensitivity.toDouble())
                put("strobeEnabled", p.strobeEnabled)
                put("strobeIntensity", p.strobeIntensity.toDouble())
                put("strobeSensitivity", p.strobeSensitivity.toDouble())
                put("strobeColor", p.strobeColor)
                put("strobeMode", p.strobeMode.id)
                put("strobeSpeedHz", p.strobeSpeedHz.toDouble())
                put("reducedFlashMode", p.reducedFlashMode)
                put("blurAmount", p.blurAmount.toDouble())
                put("motionBlur", p.motionBlur.toDouble())
                put("fpsLimit", p.fpsLimit)
                put("offsetX", p.offsetX.toDouble())
                put("offsetY", p.offsetY.toDouble())
                put("isDefault", p.isDefault)
            })
        }
        prefs.edit().putString(KEY_USER_PRESETS, arr.toString()).apply()
    }

    private fun loadUserPresets(): List<Preset> {
        val raw = prefs.getString(KEY_USER_PRESETS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<Preset>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                list.add(
                    Preset(
                        id = o.optString("id"),
                        name = o.optString("name", "Custom Preset"),
                        theme = VisualThemeType.fromId(o.optString("theme")),
                        backgroundColor = o.optString("backgroundColor", "#000000"),
                        intensity = o.optDouble("intensity", 1.0).toFloat(),
                        bassSensitivity = o.optDouble("bassSensitivity", 1.0).toFloat(),
                        beatSensitivity = o.optDouble("beatSensitivity", 1.0).toFloat(),
                        strobeEnabled = o.optBoolean("strobeEnabled", false),
                        strobeIntensity = o.optDouble("strobeIntensity", 0.85).toFloat(),
                        strobeSensitivity = o.optDouble("strobeSensitivity", 0.75).toFloat(),
                        strobeColor = o.optString("strobeColor", "#ffffff"),
                        strobeMode = StrobeTriggerMode.fromId(o.optString("strobeMode")),
                        strobeSpeedHz = o.optDouble("strobeSpeedHz", 8.0).toFloat(),
                        reducedFlashMode = o.optBoolean("reducedFlashMode", false),
                        blurAmount = o.optDouble("blurAmount", 0.0).toFloat(),
                        motionBlur = o.optDouble("motionBlur", 0.35).toFloat(),
                        fpsLimit = o.optInt("fpsLimit", 30).let { if (it == 0 || it == 30 || it >= 60) it else 30 },
                        offsetX = o.optDouble("offsetX", 0.0).toFloat(),
                        offsetY = o.optDouble("offsetY", 0.0).toFloat(),
                        isBuiltIn = false,
                        isDefault = o.optBoolean("isDefault", false),
                    )
                )
            }
            list
        }.getOrDefault(emptyList())
    }

    fun copyAndSaveUserClip(uri: Uri, displayName: String, isGif: Boolean): DancerClip? {
        return runCatching {
            val dir = File(context.filesDir, "user_dancers").apply { mkdirs() }
            val ext = if (isGif) "gif" else "mp4"
            val id = "user-clip-${System.currentTimeMillis()}-${Random.nextInt(1000, 9999)}"
            val dest = File(dir, "$id.$ext")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            } ?: return null

            val cleanName = displayName.substringBeforeLast('.').ifBlank { "Custom Dancer" }
            val clip = DancerClip(
                id = id,
                name = cleanName,
                uriString = Uri.fromFile(dest).toString(),
                isGif = isGif,
                enabled = true,
                isUser = true,
            )
            val existing = loadUserClips()
            saveUserClips(listOf(clip) + existing)
            clip
        }.getOrNull()
    }

    fun saveUploadedClipBytes(name: String, bytes: ByteArray, isGif: Boolean): DancerClip {
        val dir = File(context.filesDir, "user_dancers").apply { mkdirs() }
        val ext = if (isGif) "gif" else "mp4"
        val id = "user-clip-${System.currentTimeMillis()}-${Random.nextInt(1000, 9999)}"
        val dest = File(dir, "$id.$ext")
        dest.writeBytes(bytes)
        val cleanName = name.substringBeforeLast('.').ifBlank { "Remote Dancer" }
        val clip = DancerClip(
            id = id,
            name = cleanName,
            uriString = Uri.fromFile(dest).toString(),
            isGif = isGif,
            enabled = true,
            isUser = true,
        )
        val existing = loadUserClips()
        saveUserClips(listOf(clip) + existing)
        return clip
    }

    fun deleteUserClip(clipId: String) {
        val existing = loadUserClips()
        val target = existing.firstOrNull { it.id == clipId }
        if (target != null) {
            runCatching {
                val path = Uri.parse(target.uriString).path
                if (path != null) File(path).delete()
            }
        }
        saveUserClips(existing.filterNot { it.id == clipId })
    }

    private fun saveUserClips(clips: List<DancerClip>) {
        val arr = JSONArray()
        clips.forEach { c ->
            arr.put(JSONObject().apply {
                put("id", c.id)
                put("name", c.name)
                put("uriString", c.uriString)
                put("isGif", c.isGif)
                put("enabled", c.enabled)
            })
        }
        prefs.edit().putString(KEY_USER_CLIPS, arr.toString()).apply()
    }

    private fun loadUserClips(): List<DancerClip> {
        val raw = prefs.getString(KEY_USER_CLIPS, null) ?: return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            val list = mutableListOf<DancerClip>()
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val uriStr = o.optString("uriString")
                val file = Uri.parse(uriStr).path?.let { File(it) }
                if (file == null || file.exists()) {
                    list.add(
                        DancerClip(
                            id = o.optString("id"),
                            name = o.optString("name", "User Clip"),
                            uriString = uriStr,
                            isGif = o.optBoolean("isGif", false),
                            enabled = o.optBoolean("enabled", true),
                            isUser = true,
                        )
                    )
                }
            }
            list
        }.getOrDefault(emptyList())
    }

    fun generatePairCode(): String = Random.nextInt(100000, 999999).toString()
}

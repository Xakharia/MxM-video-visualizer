package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.ai.AIThemeRepository
import com.example.ai.AiGenerationState
import com.example.audio.AudioEngine
import com.example.data.AIThemeConfig
import com.example.data.AudioSourceType
import com.example.data.BUILT_IN_TRACKS
import com.example.data.BeatRhythmConfig
import com.example.data.ClubTrackItem
import com.example.data.LyricEffect
import com.example.data.LyricFont
import com.example.data.LyricSourceType
import com.example.data.MusicFeatures
import com.example.data.PreferencesRepository
import com.example.data.Preset
import com.example.data.StrobeTriggerMode
import com.example.data.TMDancersConfig
import com.example.data.TvPerformanceProfile
import com.example.data.VisualThemeType
import com.example.data.VisualizerState
import com.example.lyrics.LyricsService
import com.example.remote.LocalWifiRemoteServer
import com.example.remote.RemoteControlClient
import com.example.remote.RemoteServerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private const val TAG = "VisualizerViewModel"

class VisualizerViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = PreferencesRepository(application)
    private val aiRepository = AIThemeRepository()
    val audioEngine = AudioEngine(application)

    private val _state = MutableStateFlow(prefs.loadInitialState())
    val state: StateFlow<VisualizerState> = _state.asStateFlow()

    val features: StateFlow<MusicFeatures> = audioEngine.features
    val positionSec: StateFlow<Float> = audioEngine.positionSec
    val durationSec: StateFlow<Float> = audioEngine.durationSec
    val isPlaying: StateFlow<Boolean> = audioEngine.isPlaying

    private val _aiState = MutableStateFlow<AiGenerationState>(AiGenerationState.Idle)
    val aiState: StateFlow<AiGenerationState> = _aiState.asStateFlow()

    private val _showStrobeModal = MutableStateFlow(false)
    val showStrobeModal: StateFlow<Boolean> = _showStrobeModal.asStateFlow()

    private val _themeToast = MutableStateFlow<String?>(null)
    val themeToast: StateFlow<String?> = _themeToast.asStateFlow()

    private val _remoteServerStatus = MutableStateFlow(RemoteServerStatus())
    val remoteServerStatus: StateFlow<RemoteServerStatus> = _remoteServerStatus.asStateFlow()

    private val _remoteConnected = MutableStateFlow(false)
    val remoteConnected: StateFlow<Boolean> = _remoteConnected.asStateFlow()

    private val _phoneRemoteError = MutableStateFlow<String?>(null)
    val phoneRemoteError: StateFlow<String?> = _phoneRemoteError.asStateFlow()

    private val _phoneRemoteUrl = MutableStateFlow("")
    val phoneRemoteUrl: StateFlow<String> = _phoneRemoteUrl.asStateFlow()

    private val _phoneRemotePin = MutableStateFlow("")
    val phoneRemotePin: StateFlow<String> = _phoneRemotePin.asStateFlow()

    private val _phoneRemoteStatusText = MutableStateFlow("Not connected")
    val phoneRemoteStatusText: StateFlow<String> = _phoneRemoteStatusText.asStateFlow()

    private val localServer = LocalWifiRemoteServer(
        pairCode = { _state.value.tvPairCode },
        stateProvider = { buildRemoteStateJson() },
        onRemoteAction = { handleIncomingRemoteAction(it) }
    )

    init {
        val s = _state.value
        audioEngine.updateSettings(s.fpsLimit, s.intensity, s.bassSensitivity, s.beatSensitivity)
        audioEngine.setVolume(s.volume)
        refreshLyrics()
    }

    private fun updateAndPersist(block: (VisualizerState) -> VisualizerState) {
        _state.update { current ->
            val next = block(current)
            prefs.saveState(next)
            audioEngine.updateSettings(next.fpsLimit, next.intensity, next.bassSensitivity, next.beatSensitivity)
            next
        }
    }

    fun setTheme(theme: VisualThemeType, showBanner: Boolean = false) {
        updateAndPersist { it.copy(theme = theme) }
        if (showBanner) _themeToast.value = theme.displayName
    }

    fun clearThemeToast() {
        _themeToast.value = null
    }

    fun swipeTheme(forward: Boolean) {
        val order = VisualThemeType.SWIPE_ORDER
        val curIdx = order.indexOf(_state.value.theme).takeIf { it >= 0 } ?: 0
        val nextIdx = if (forward) (curIdx + 1) % order.size else (curIdx - 1 + order.size) % order.size
        setTheme(order[nextIdx], showBanner = true)
    }

    fun setAudioSource(source: AudioSourceType): Boolean {
        val track = if (source == AudioSourceType.FILE) _state.value.currentTrack else null
        val ok = audioEngine.switchSource(source, track)
        if (ok) {
            updateAndPersist { it.copy(audioSource = source) }
            if (source == AudioSourceType.FILE) refreshLyrics()
        }
        return ok
    }

    fun startSystemAudioCapture(resultCode: Int, data: Intent): Boolean {
        val ok = audioEngine.startInternalAudioCapture(resultCode, data)
        if (ok) {
            updateAndPersist { it.copy(audioSource = AudioSourceType.SYSTEM_AUDIO) }
        }
        return ok
    }

    fun togglePlayPause() {
        audioEngine.togglePlayPause()
    }

    fun selectTrackIndex(index: Int) {
        val safeIdx = ((index % BUILT_IN_TRACKS.size) + BUILT_IN_TRACKS.size) % BUILT_IN_TRACKS.size
        val track = BUILT_IN_TRACKS[safeIdx]
        updateAndPersist { it.copy(currentTrackIndex = safeIdx, currentTrack = track, audioSource = AudioSourceType.FILE) }
        audioEngine.loadTrack(track, autoPlay = true)
        refreshLyrics()
    }

    fun nextTrack() {
        if (_state.value.audioSource == AudioSourceType.FILE) {
            selectTrackIndex(_state.value.currentTrackIndex + 1)
        } else {
            swipeTheme(forward = true)
        }
    }

    fun previousTrack() {
        if (_state.value.audioSource == AudioSourceType.FILE) {
            selectTrackIndex(_state.value.currentTrackIndex - 1)
        } else {
            swipeTheme(forward = false)
        }
    }

    fun seekTo(sec: Float) {
        audioEngine.seekTo(sec)
    }

    fun setVolume(vol: Float) {
        val clamped = vol.coerceIn(0f, 1f)
        audioEngine.setVolume(clamped)
        updateAndPersist { it.copy(volume = clamped) }
    }

    fun loadExternalAudioFile(uri: Uri) {
        val name = queryDisplayName(uri) ?: "Audio Track"
        val custom = ClubTrackItem(
            id = "ext-${System.currentTimeMillis()}",
            title = name.substringBeforeLast('.'),
            artist = "Local File",
            durationSec = 180f,
            genre = "Local Audio",
            style = null,
            bpm = 128,
            externalUri = uri.toString()
        )
        updateAndPersist { it.copy(currentTrack = custom, audioSource = AudioSourceType.FILE) }
        audioEngine.loadTrack(custom, autoPlay = true)
        refreshLyrics()
    }

    fun importLrcFile(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val fileName = queryDisplayName(uri) ?: "lyrics.lrc"
            val text = runCatching {
                getApplication<Application>().contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            }.getOrNull()
            if (!text.isNullOrBlank()) {
                updateAndPersist {
                    it.copy(
                        customLrcFileName = fileName,
                        customLrcText = text,
                        lyricSourceChoice = LyricSourceType.LRC_FILE,
                        lyricsEnabled = true,
                    )
                }
                refreshLyrics()
            }
        }
    }

    fun importUserDancerMedia(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val resolver = getApplication<Application>().contentResolver
            val added = uris.mapNotNull { uri ->
                val mime = resolver.getType(uri).orEmpty().lowercase()
                val name = queryDisplayName(uri) ?: "Dancer"
                val isGif = mime.contains("gif") || name.lowercase().endsWith(".gif")
                prefs.copyAndSaveUserClip(uri, name, isGif)
            }
            if (added.isNotEmpty()) {
                _state.update { s ->
                    val updatedClips = added + s.dancerClips
                    val assigned = s.tmConfig.assignedClipIds.toMutableList()
                    if (assigned.isNotEmpty()) assigned[0] = added.first().id
                    s.copy(
                        dancerClips = updatedClips,
                        tmConfig = s.tmConfig.copy(assignedClipIds = assigned)
                    )
                }
                prefs.saveState(_state.value)
            }
        }
    }

    fun deleteUserClip(clipId: String) {
        viewModelScope.launch(Dispatchers.IO) {
            prefs.deleteUserClip(clipId)
            _state.update { s ->
                val remaining = s.dancerClips.filterNot { it.id == clipId }
                val fallbackId = remaining.firstOrNull()?.id ?: "builtin-dancer-ballroom"
                val assigned = s.tmConfig.assignedClipIds.map { if (it == clipId) fallbackId else it }
                s.copy(
                    dancerClips = remaining,
                    tmConfig = s.tmConfig.copy(assignedClipIds = assigned)
                )
            }
            prefs.saveState(_state.value)
        }
    }

    fun assignClipToTile(tileIndex: Int, clipId: String) {
        updateAndPersist { s ->
            val list = s.tmConfig.assignedClipIds.toMutableList()
            while (list.size < 3) list.add(s.dancerClips.firstOrNull()?.id ?: "builtin-dancer-ballroom")
            if (tileIndex in list.indices) list[tileIndex] = clipId
            s.copy(tmConfig = s.tmConfig.copy(assignedClipIds = list))
        }
    }

    fun updateTmConfig(transform: (TMDancersConfig) -> TMDancersConfig) {
        updateAndPersist { it.copy(tmConfig = transform(it.tmConfig)) }
    }

    fun updateBeatRhythm(transform: (BeatRhythmConfig) -> BeatRhythmConfig) {
        updateAndPersist { it.copy(beatRhythm = transform(it.beatRhythm)) }
    }

    fun setStrobeEnabled(enabled: Boolean) {
        if (enabled && !_state.value.strobeWarningAck) {
            _showStrobeModal.value = true
        } else {
            updateAndPersist { it.copy(strobeEnabled = enabled) }
        }
    }

    fun confirmStrobeWarning(reducedFlash: Boolean) {
        _showStrobeModal.value = false
        updateAndPersist {
            it.copy(
                strobeWarningAck = true,
                strobeEnabled = true,
                reducedFlashMode = reducedFlash
            )
        }
    }

    fun dismissStrobeWarning() {
        _showStrobeModal.value = false
    }

    fun updateVisualizerParams(block: (VisualizerState) -> VisualizerState) {
        updateAndPersist(block)
    }

    fun applyPreset(preset: Preset) {
        if (preset.strobeEnabled && !_state.value.strobeWarningAck) {
            _showStrobeModal.value = true
        }
        updateAndPersist {
            it.copy(
                theme = preset.theme,
                backgroundColor = preset.backgroundColor,
                intensity = preset.intensity,
                bassSensitivity = preset.bassSensitivity,
                beatSensitivity = preset.beatSensitivity,
                strobeEnabled = preset.strobeEnabled && it.strobeWarningAck,
                strobeIntensity = preset.strobeIntensity,
                strobeSensitivity = preset.strobeSensitivity,
                strobeColor = preset.strobeColor,
                strobeMode = preset.strobeMode,
                strobeStyle = preset.strobeStyle,
                strobeSpeedHz = preset.strobeSpeedHz,
                reducedFlashMode = preset.reducedFlashMode,
                blurAmount = preset.blurAmount,
                motionBlur = preset.motionBlur,
                fpsLimit = preset.fpsLimit,
                offsetX = preset.offsetX,
                offsetY = preset.offsetY,
            )
        }
        _themeToast.value = preset.name
    }

    fun saveCurrentAsPreset(name: String) {
        val s = _state.value
        val preset = Preset(
            id = "preset-user-${System.currentTimeMillis()}",
            name = name.trim().ifBlank { "My Club Setup" },
            theme = s.theme,
            backgroundColor = s.backgroundColor,
            intensity = s.intensity,
            bassSensitivity = s.bassSensitivity,
            beatSensitivity = s.beatSensitivity,
            strobeEnabled = s.strobeEnabled,
            strobeIntensity = s.strobeIntensity,
            strobeSensitivity = s.strobeSensitivity,
            strobeColor = s.strobeColor,
            strobeMode = s.strobeMode,
            strobeStyle = s.strobeStyle,
            strobeSpeedHz = s.strobeSpeedHz,
            reducedFlashMode = s.reducedFlashMode,
            blurAmount = s.blurAmount,
            motionBlur = s.motionBlur,
            fpsLimit = s.fpsLimit,
            offsetX = s.offsetX,
            offsetY = s.offsetY,
            isBuiltIn = false,
        )
        val updated = s.presets + preset
        prefs.saveUserPresets(updated)
        _state.update { it.copy(presets = updated) }
    }

    fun deletePreset(presetId: String) {
        val updated = _state.value.presets.filterNot { it.id == presetId && !it.isBuiltIn }
        prefs.saveUserPresets(updated)
        _state.update { it.copy(presets = updated) }
    }

    fun setLyricsEnabled(enabled: Boolean) {
        updateAndPersist { it.copy(lyricsEnabled = enabled) }
    }

    fun setLyricSource(source: LyricSourceType) {
        updateAndPersist { it.copy(lyricSourceChoice = source) }
        refreshLyrics()
    }

    fun setLyricEffect(effect: LyricEffect) {
        updateAndPersist { it.copy(selectedLyricEffect = effect) }
    }

    fun toggleLyricFont(font: LyricFont) {
        updateAndPersist { s ->
            val current = s.activeFonts.toMutableList()
            if (font in current) {
                if (current.size > 1) current.remove(font)
            } else {
                if (current.size >= 3) current.removeAt(0)
                current.add(font)
            }
            s.copy(activeFonts = current)
        }
    }

    fun refreshLyrics() {
        val s = _state.value
        viewModelScope.launch {
            val (lines, _) = LyricsService.resolveLyrics(
                track = s.currentTrack,
                preferredSource = s.lyricSourceChoice,
                customLrcText = s.customLrcText,
                customLrcFileName = s.customLrcFileName,
            )
            _state.update { it.copy(lyricsLines = lines) }
        }
    }

    // AI Visualizer Studio powered by Firebase AI Logic
    fun generateAiTheme(prompt: String) {
        viewModelScope.launch {
            _aiState.value = AiGenerationState.Loading
            try {
                val created = aiRepository.generateTheme(prompt) { status ->
                    _aiState.value = AiGenerationState.Streaming(status)
                }
                val updatedList = listOf(created) + _state.value.savedAiThemes
                prefs.saveAiThemes(updatedList)
                updateAndPersist {
                    it.copy(
                        aiTheme = created,
                        savedAiThemes = updatedList,
                        theme = VisualThemeType.AI_THEME,
                    )
                }
                _aiState.value = AiGenerationState.Success(created)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "AI theme generation timed out", e)
                _aiState.value = AiGenerationState.Error("Generation timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "AI theme generation failed", e)
                _aiState.value = AiGenerationState.Error(e.localizedMessage ?: "Failed to generate AI theme.")
            }
        }
    }

    fun selectAiTheme(theme: AIThemeConfig) {
        updateAndPersist { it.copy(aiTheme = theme, theme = VisualThemeType.AI_THEME) }
    }

    fun toggleLikeAiTheme(themeId: String) {
        val updated = _state.value.savedAiThemes.map {
            if (it.id == themeId) it.copy(isLiked = !it.isLiked) else it
        }
        prefs.saveAiThemes(updated)
        _state.update { it.copy(savedAiThemes = updated) }
    }

    fun deleteAiTheme(themeId: String) {
        val remaining = _state.value.savedAiThemes.filterNot { it.id == themeId }
        if (remaining.isEmpty()) return
        prefs.saveAiThemes(remaining)
        _state.update { s ->
            val active = if (s.aiTheme.id == themeId) remaining.first() else s.aiTheme
            s.copy(savedAiThemes = remaining, aiTheme = active)
        }
    }

    fun setMaxDisplayFps(maxFps: Int) {
        audioEngine.setMaxDisplayFps(maxFps)
        val s = _state.value
        audioEngine.updateSettings(s.fpsLimit, s.intensity, s.bassSensitivity, s.beatSensitivity)
    }

    // TV Profile & Local Wi-Fi Remote
    fun applyTvProfile(profile: TvPerformanceProfile) {
        updateAndPersist {
            it.copy(
                tvProfile = profile,
                fpsLimit = profile.fpsLimit,
                blurAmount = when (profile) {
                    TvPerformanceProfile.SLOW -> 0f
                    TvPerformanceProfile.STANDARD -> it.blurAmount.coerceAtMost(4f)
                    TvPerformanceProfile.HIGH -> it.blurAmount
                },
                motionBlur = when (profile) {
                    TvPerformanceProfile.SLOW -> 0f
                    TvPerformanceProfile.STANDARD -> 0.35f
                    TvPerformanceProfile.HIGH -> 0.45f
                },
            )
        }
    }

    fun regeneratePairCode() {
        val nextCode = prefs.generatePairCode()
        updateAndPersist { it.copy(tvPairCode = nextCode) }
    }

    fun toggleLocalRemoteServer() {
        if (_remoteServerStatus.value.running) {
            localServer.stop()
            _remoteServerStatus.value = RemoteServerStatus(running = false)
            _remoteConnected.value = false
        } else {
            val status = localServer.start(8765)
            _remoteServerStatus.value = status
        }
    }

    private fun buildRemoteStateJson(): JSONObject {
        val s = _state.value
        return JSONObject().apply {
            put("theme", s.theme.id)
            put("isPlaying", isPlaying.value)
            put("volume", s.volume.toDouble())
            put("strobeEnabled", s.strobeEnabled)
            put("trackTitle", s.currentTrack.title)
            put("bpm", features.value.bpm)
        }
    }

    private fun handleIncomingRemoteAction(json: JSONObject) {
        _remoteConnected.value = true
        when (json.optString("type")) {
            "toggle_play" -> togglePlayPause()
            "next_track" -> nextTrack()
            "prev_track" -> previousTrack()
            "set_theme" -> setTheme(VisualThemeType.fromId(json.optString("theme")), showBanner = true)
            "set_volume" -> setVolume(json.optDouble("volume", 0.8).toFloat())
            "toggle_strobe" -> setStrobeEnabled(!_state.value.strobeEnabled)
        }
    }

    // In-app Phone Remote mode connecting to a TV
    fun updatePhoneRemoteFields(url: String, pin: String) {
        _phoneRemoteUrl.value = url
        _phoneRemotePin.value = pin
    }

    fun testPhoneRemoteConnection() {
        val url = _phoneRemoteUrl.value
        val pin = _phoneRemotePin.value
        viewModelScope.launch {
            _phoneRemoteError.value = null
            _phoneRemoteStatusText.value = "Connecting..."
            RemoteControlClient.fetchState(url, pin)
                .onSuccess { obj ->
                    _phoneRemoteStatusText.value = "Connected • ${obj.optString("trackTitle", "TV Ready")}"
                }
                .onFailure { err ->
                    _phoneRemoteStatusText.value = "Connection failed"
                    _phoneRemoteError.value = err.message
                }
        }
    }

    fun sendPhoneRemoteCommand(type: String, extras: Map<String, Any> = emptyMap()) {
        val url = _phoneRemoteUrl.value
        val pin = _phoneRemotePin.value
        val payload = JSONObject().apply {
            put("type", type)
            extras.forEach { (k, v) -> put(k, v) }
        }
        viewModelScope.launch {
            RemoteControlClient.sendAction(url, pin, payload)
                .onSuccess { _phoneRemoteError.value = null; _phoneRemoteStatusText.value = "Command sent ✓" }
                .onFailure { err -> _phoneRemoteError.value = err.message }
        }
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            getApplication<Application>().contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            }
        }.getOrNull()
    }

    override fun onCleared() {
        super.onCleared()
        localServer.release()
        audioEngine.release()
    }
}

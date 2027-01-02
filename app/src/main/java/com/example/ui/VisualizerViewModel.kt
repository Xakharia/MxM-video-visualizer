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
import com.example.data.VideoDecoderMode
import com.example.data.VisualThemeType
import com.example.data.VisualizerState
import com.example.lyrics.LyricsService
import com.example.media.ExternalMediaInfo
import com.example.media.MediaSessionBridge
import com.example.remote.DiscoveredTvDevice
import com.example.remote.LocalLanDiscovery
import com.example.remote.LocalWifiRemoteServer
import com.example.remote.RemoteControlClient
import com.example.remote.RemoteServerStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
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
    val externalMedia: StateFlow<ExternalMediaInfo?> = MediaSessionBridge.externalMedia
    val mediaAccessEnabled: StateFlow<Boolean> = MediaSessionBridge.hasAccess

    private val _aiState = MutableStateFlow<AiGenerationState>(AiGenerationState.Idle)
    val aiState: StateFlow<AiGenerationState> = _aiState.asStateFlow()

    private val _showStrobeModal = MutableStateFlow(false)
    val showStrobeModal: StateFlow<Boolean> = _showStrobeModal.asStateFlow()

    private val _themeToast = MutableStateFlow<String?>(null)
    val themeToast: StateFlow<String?> = _themeToast.asStateFlow()

    private val lanDiscovery = LocalLanDiscovery(application)
    val discoveredTvs: StateFlow<List<DiscoveredTvDevice>> = lanDiscovery.discoveredTvs

    private val _remoteServerStatus = MutableStateFlow(RemoteServerStatus())
    val remoteServerStatus: StateFlow<RemoteServerStatus> = _remoteServerStatus.asStateFlow()

    private val _remoteConnected = MutableStateFlow(false)
    val remoteConnected: StateFlow<Boolean> = _remoteConnected.asStateFlow()

    private val _connectedClientName = MutableStateFlow<String?>(null)
    val connectedClientName: StateFlow<String?> = _connectedClientName.asStateFlow()

    private val _autoConnectedTv = MutableStateFlow<DiscoveredTvDevice?>(null)
    val autoConnectedTv: StateFlow<DiscoveredTvDevice?> = _autoConnectedTv.asStateFlow()

    private val _phoneRemoteError = MutableStateFlow<String?>(null)
    val phoneRemoteError: StateFlow<String?> = _phoneRemoteError.asStateFlow()

    private val _phoneRemoteUrl = MutableStateFlow("")
    val phoneRemoteUrl: StateFlow<String> = _phoneRemoteUrl.asStateFlow()

    private val _phoneRemoteStatusText = MutableStateFlow("Searching same Wi-Fi for TV...")
    val phoneRemoteStatusText: StateFlow<String> = _phoneRemoteStatusText.asStateFlow()

    private var lanAutoStarted = false
    private var isTvRole = false
    private var autoConnectJob: Job? = null
    private var clientWatchJob: Job? = null
    private var heartbeatJob: Job? = null

    private val localServer = LocalWifiRemoteServer(
        deviceNameProvider = { lanDiscovery.selfName },
        stateProvider = { buildRemoteStateJson() },
        onClientSeen = { clientName ->
            _connectedClientName.value = clientName
            _remoteConnected.value = true
        },
        onRemoteAction = { handleIncomingRemoteAction(it) }
    )

    init {
        val s = _state.value
        audioEngine.updateSettings(s.fpsLimit, s.intensity, s.bassSensitivity, s.beatSensitivity)
        audioEngine.setVolume(s.volume)
        MediaSessionBridge.refreshFromSystem(application)
        refreshLyrics()
    }

    fun refreshExternalMediaAccess() {
        MediaSessionBridge.refreshFromSystem(getApplication())
    }

    private fun updateAndPersist(block: (VisualizerState) -> VisualizerState) {
        _state.update { current ->
            val next = block(current)
            prefs.saveState(next)
            audioEngine.updateSettings(next.fpsLimit, next.intensity, next.bassSensitivity, next.beatSensitivity)
            next
        }
    }

    fun setTheme(@Suppress("UNUSED_PARAMETER") theme: VisualThemeType, showBanner: Boolean = false) {
        updateAndPersist { it.copy(theme = VisualThemeType.VIDEO_DANCERS) }
        if (showBanner) _themeToast.value = VisualThemeType.VIDEO_DANCERS.displayName
    }

    fun clearThemeToast() {
        _themeToast.value = null
    }

    fun swipeTheme(@Suppress("UNUSED_PARAMETER") forward: Boolean) {
        // Video Dancers is the single active visualizer stage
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
        if (_state.value.audioSource != AudioSourceType.FILE && MediaSessionBridge.hasActiveExternalMedia()) {
            if (MediaSessionBridge.playPause()) return
        }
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
        } else if (MediaSessionBridge.hasActiveExternalMedia() && MediaSessionBridge.skipNext()) {
            return
        } else {
            swipeTheme(forward = true)
        }
    }

    fun previousTrack() {
        if (_state.value.audioSource == AudioSourceType.FILE) {
            selectTrackIndex(_state.value.currentTrackIndex - 1)
        } else if (MediaSessionBridge.hasActiveExternalMedia() && MediaSessionBridge.skipPrevious()) {
            return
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
                        theme = VisualThemeType.VIDEO_DANCERS,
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
        updateAndPersist { it.copy(aiTheme = theme, theme = VisualThemeType.VIDEO_DANCERS) }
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
                    TvPerformanceProfile.STANDARD -> it.blurAmount.coerceAtMost(6f)
                    TvPerformanceProfile.HIGH -> it.blurAmount
                },
                motionBlur = when (profile) {
                    TvPerformanceProfile.SLOW -> 0f
                    TvPerformanceProfile.STANDARD -> it.motionBlur.coerceIn(0.35f, 0.75f)
                    TvPerformanceProfile.HIGH -> it.motionBlur.coerceAtLeast(0.55f)
                },
            )
        }
    }

    fun startAutoLanRemote(isTvDevice: Boolean) {
        if (lanAutoStarted) return
        lanAutoStarted = true
        isTvRole = isTvDevice
        if (isTvDevice) {
            if (!prefs.isTvDefaultsApplied()) {
                updateAndPersist { current ->
                    current.copy(
                        tmConfig = current.tmConfig.copy(tileCount = 2),
                        videoDecoderMode = VideoDecoderMode.HARDWARE_SURFACE,
                    )
                }
                prefs.markTvDefaultsApplied()
            }
            startLocalRemoteServer()
        } else {
            startPhoneAutoDiscovery()
        }
    }

    private fun startLocalRemoteServer() {
        val status = localServer.start(8765)
        _remoteServerStatus.value = status
        if (status.running) {
            lanDiscovery.startAdvertising(status.port, role = if (isTvRole) "tv" else "device")
            clientWatchJob?.cancel()
            clientWatchJob = viewModelScope.launch {
                while (isActive && _remoteServerStatus.value.running) {
                    delay(3_000L)
                    val active = localServer.isClientRecentlyActive()
                    _remoteConnected.value = active
                    _connectedClientName.value = localServer.getLastClientName()
                }
            }
        }
    }

    private fun startPhoneAutoDiscovery() {
        _phoneRemoteStatusText.value = "Searching same Wi-Fi for TV..."
        lanDiscovery.startDiscovery()
        autoConnectJob?.cancel()
        autoConnectJob = viewModelScope.launch {
            lanDiscovery.discoveredTvs.collect { list ->
                val current = _autoConnectedTv.value
                val currentStillPresent = current != null && list.any { it.id == current.id && it.baseUrl == current.baseUrl }
                if (currentStillPresent && _remoteConnected.value) return@collect

                val candidate = list.firstOrNull()
                if (candidate != null) {
                    connectToTvAutomatically(candidate, userInitiated = false)
                } else if (current != null && !currentStillPresent) {
                    _autoConnectedTv.value = null
                    _remoteConnected.value = false
                    _phoneRemoteStatusText.value = "Searching same Wi-Fi for TV..."
                    heartbeatJob?.cancel()
                }
            }
        }
    }

    fun rescanLocalWifi() {
        if (!isTvRole) {
            _phoneRemoteError.value = null
            if (_autoConnectedTv.value == null) {
                _phoneRemoteStatusText.value = "Searching same Wi-Fi for TV..."
            }
            lanDiscovery.triggerImmediateProbe()
        }
    }

    fun selectDiscoveredTv(device: DiscoveredTvDevice) {
        viewModelScope.launch {
            connectToTvAutomatically(device, userInitiated = true)
        }
    }

    private suspend fun connectToTvAutomatically(device: DiscoveredTvDevice, userInitiated: Boolean) {
        _phoneRemoteUrl.value = device.baseUrl
        _phoneRemoteError.value = null
        _phoneRemoteStatusText.value = if (userInitiated) "Connecting to ${device.name}..." else "Found ${device.name}, connecting..."
        RemoteControlClient.fetchState(device.baseUrl, lanDiscovery.selfName)
            .onSuccess { obj ->
                val remoteName = obj.optString("deviceName").ifBlank { device.name }
                val connectedDevice = device.copy(name = remoteName)
                _autoConnectedTv.value = connectedDevice
                _remoteConnected.value = true
                _phoneRemoteError.value = null
                _phoneRemoteStatusText.value = "Auto-connected • $remoteName"
                startPhoneHeartbeat(connectedDevice)
            }
            .onFailure { err ->
                if (userInitiated) {
                    _phoneRemoteStatusText.value = "Unable to reach ${device.name}"
                    _phoneRemoteError.value = err.message
                }
            }
    }

    private fun startPhoneHeartbeat(device: DiscoveredTvDevice) {
        heartbeatJob?.cancel()
        heartbeatJob = viewModelScope.launch {
            var failures = 0
            while (isActive && _autoConnectedTv.value?.id == device.id) {
                delay(5_000L)
                val res = RemoteControlClient.fetchState(device.baseUrl, lanDiscovery.selfName)
                if (res.isSuccess) {
                    failures = 0
                    _remoteConnected.value = true
                    _phoneRemoteError.value = null
                    _phoneRemoteStatusText.value = "Auto-connected • ${device.name}"
                } else {
                    failures++
                    if (failures >= 3) {
                        _autoConnectedTv.value = null
                        _remoteConnected.value = false
                        _phoneRemoteStatusText.value = "Searching same Wi-Fi for TV..."
                        lanDiscovery.triggerImmediateProbe()
                        break
                    }
                }
            }
        }
    }

    fun toggleLocalRemoteServer() {
        if (_remoteServerStatus.value.running) {
            clientWatchJob?.cancel()
            lanDiscovery.stopAdvertising()
            localServer.stop()
            _remoteServerStatus.value = RemoteServerStatus(running = false)
            _remoteConnected.value = false
            _connectedClientName.value = null
        } else {
            startLocalRemoteServer()
        }
    }

    private fun buildRemoteStateJson(): JSONObject {
        val s = _state.value
        val ext = externalMedia.value
        val useExt = s.audioSource != AudioSourceType.FILE && ext != null
        return JSONObject().apply {
            put("theme", s.theme.id)
            put("isPlaying", if (useExt) ext!!.isPlaying else isPlaying.value)
            put("volume", s.volume.toDouble())
            put("strobeEnabled", s.strobeEnabled)
            put("trackTitle", if (useExt) ext!!.title else s.currentTrack.title)
            put("trackArtist", if (useExt) ext!!.artist else s.currentTrack.artist)
            put("bpm", features.value.bpm)
        }
    }

    private fun handleIncomingRemoteAction(json: JSONObject) {
        viewModelScope.launch(Dispatchers.Main) {
            _remoteConnected.value = true
            when (json.optString("type")) {
                "toggle_play" -> togglePlayPause()
                "next_track" -> nextTrack()
                "prev_track" -> previousTrack()
                "set_theme" -> setTheme(VisualThemeType.VIDEO_DANCERS, showBanner = false)
                "set_volume" -> setVolume(json.optDouble("volume", 0.8).toFloat())
                "toggle_strobe" -> setStrobeEnabled(!_state.value.strobeEnabled)
                "toggle_bars" -> updateTmConfig { it.copy(showVisualizerBars = !it.showVisualizerBars) }
                "toggle_lightning" -> updateTmConfig { it.copy(beatLightningEnabled = !it.beatLightningEnabled) }
                "toggle_smoke" -> updateTmConfig { it.copy(smokeEnabled = !it.smokeEnabled) }
            }
        }
    }

    // In-app Phone Remote mode connecting to a TV (no PIN required)
    fun updatePhoneRemoteUrl(url: String) {
        _phoneRemoteUrl.value = url
    }

    fun connectManualRemoteUrl() {
        val url = _phoneRemoteUrl.value.trim()
        if (url.isBlank()) {
            rescanLocalWifi()
            return
        }
        viewModelScope.launch {
            _phoneRemoteError.value = null
            _phoneRemoteStatusText.value = "Connecting..."
            RemoteControlClient.fetchState(url, lanDiscovery.selfName)
                .onSuccess { obj ->
                    val name = obj.optString("deviceName").ifBlank { "TV" }
                    val manualDevice = DiscoveredTvDevice(
                        id = url,
                        name = name,
                        host = url.removePrefix("http://").removePrefix("https://").substringBefore(':').substringBefore('/'),
                        port = url.substringAfterLast(':', "8765").substringBefore('/').toIntOrNull() ?: 8765,
                    )
                    _autoConnectedTv.value = manualDevice
                    _remoteConnected.value = true
                    _phoneRemoteStatusText.value = "Connected • $name"
                    startPhoneHeartbeat(manualDevice)
                }
                .onFailure { err ->
                    _phoneRemoteStatusText.value = "Connection failed"
                    _phoneRemoteError.value = err.message
                }
        }
    }

    fun sendPhoneRemoteCommand(type: String, extras: Map<String, Any> = emptyMap()) {
        val url = _autoConnectedTv.value?.baseUrl ?: _phoneRemoteUrl.value
        if (url.isBlank()) {
            _phoneRemoteError.value = "No TV found yet on this Wi-Fi."
            return
        }
        val payload = JSONObject().apply {
            put("type", type)
            extras.forEach { (k, v) -> put(k, v) }
        }
        viewModelScope.launch {
            RemoteControlClient.sendAction(url, payload, lanDiscovery.selfName)
                .onSuccess {
                    _phoneRemoteError.value = null
                    _remoteConnected.value = true
                    val tvName = _autoConnectedTv.value?.name ?: "TV"
                    _phoneRemoteStatusText.value = "Auto-connected • $tvName"
                }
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
        autoConnectJob?.cancel()
        clientWatchJob?.cancel()
        heartbeatJob?.cancel()
        lanDiscovery.release()
        localServer.release()
        audioEngine.release()
    }
}

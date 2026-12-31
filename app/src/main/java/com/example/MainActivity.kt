package com.example

import android.Manifest
import android.app.Activity
import android.app.UiModeManager
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.hardware.display.DisplayManager
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.view.Display
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.appcheck.configureAppCheck
import com.example.audio.MediaProjectionCaptureService
import com.example.media.MediaSessionBridge
import com.example.data.AudioSourceType
import com.example.data.DrawingEngine
import com.example.data.StrobeStyle
import com.example.data.StrobeTriggerMode
import com.example.data.TvPerformanceProfile
import com.example.data.VisualThemeType
import com.example.ui.VisualizerViewModel
import com.example.ui.components.BpmCounterHud
import com.example.ui.components.LyricsOverlay
import com.example.ui.components.NowPlayingOverlay
import com.example.ui.components.RemoteControlView
import com.example.ui.components.StrobeSafetyModal
import com.example.ui.components.TMDancersOverlay
import com.example.ui.components.TVStartupWizard
import com.example.ui.components.TransportBar
import com.example.ui.components.TvFpsBadge
import com.example.ui.components.VolumeHudIndicator
import com.example.ui.components.settings.SettingsTabType
import com.example.ui.components.settings.UnifiedSettingsModal
import com.example.ui.theme.ClubCardGlass
import com.example.ui.theme.ClubMusicVisualizerTheme
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.parseHexColor
import com.example.visuals.AIThemeRenderer
import com.example.visuals.BeatBreathingController
import com.example.visuals.ClassicVisualThemes
import com.example.visuals.GlVisualizerOverlay
import com.example.visuals.LightningStrobeOverlay
import com.example.visuals.SurfaceHardwareVisualizerOverlay
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Mandatory Firebase App Check initialization before any UI or ViewModels.
        configureAppCheck(this, intent)

        enableEdgeToEdge()
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        val uiModeManager = getSystemService(UiModeManager::class.java)
        val isTvDevice = uiModeManager?.currentModeType == Configuration.UI_MODE_TYPE_TELEVISION

        val displayManager = getSystemService(DisplayManager::class.java)
        val defaultDisplay = displayManager?.getDisplay(Display.DEFAULT_DISPLAY)
        val currentMode = defaultDisplay?.mode
        val supportedModes = defaultDisplay?.supportedModes.orEmpty()
        val bestRefreshMode = if (currentMode != null) {
            supportedModes
                .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                .maxByOrNull { it.refreshRate }
                ?: supportedModes.maxByOrNull { it.refreshRate }
        } else {
            supportedModes.maxByOrNull { it.refreshRate }
        }
        val maxDisplayFps = (bestRefreshMode?.refreshRate?.roundToInt() ?: 60).coerceIn(60, 240)

        val applyPreferredRefreshMode: (Boolean) -> Unit = { useMax ->
            val targetModeId = if (useMax && bestRefreshMode != null && bestRefreshMode.refreshRate > 61f) {
                bestRefreshMode.modeId
            } else {
                0
            }
            val attrs = window.attributes
            if (attrs.preferredDisplayModeId != targetModeId) {
                attrs.preferredDisplayModeId = targetModeId
                window.attributes = attrs
            }
        }

        setContent {
            ClubMusicVisualizerTheme {
                ClubVisualizerScreen(
                    isTvDevice = isTvDevice,
                    maxDisplayFps = maxDisplayFps,
                    onRequestMaxRefreshRate = applyPreferredRefreshMode,
                )
            }
        }
    }
}

@Composable
private fun ClubVisualizerScreen(
    isTvDevice: Boolean,
    maxDisplayFps: Int = 60,
    onRequestMaxRefreshRate: (Boolean) -> Unit = {},
    vm: VisualizerViewModel = viewModel(),
) {
    val context = LocalContext.current
    val state by vm.state.collectAsStateWithLifecycle()
    val features by vm.features.collectAsStateWithLifecycle()
    val positionSec by vm.positionSec.collectAsStateWithLifecycle()
    val durationSec by vm.durationSec.collectAsStateWithLifecycle()
    val isPlaying by vm.isPlaying.collectAsStateWithLifecycle()
    val externalMedia by vm.externalMedia.collectAsStateWithLifecycle()
    val mediaAccessEnabled by vm.mediaAccessEnabled.collectAsStateWithLifecycle()
    val aiState by vm.aiState.collectAsStateWithLifecycle()
    val showStrobeModal by vm.showStrobeModal.collectAsStateWithLifecycle()
    val themeToast by vm.themeToast.collectAsStateWithLifecycle()
    val serverStatus by vm.remoteServerStatus.collectAsStateWithLifecycle()
    val remoteConnected by vm.remoteConnected.collectAsStateWithLifecycle()
    val connectedClientName by vm.connectedClientName.collectAsStateWithLifecycle()
    val discoveredTvs by vm.discoveredTvs.collectAsStateWithLifecycle()
    val autoConnectedTv by vm.autoConnectedTv.collectAsStateWithLifecycle()
    val phoneRemoteUrl by vm.phoneRemoteUrl.collectAsStateWithLifecycle()
    val phoneRemoteStatus by vm.phoneRemoteStatusText.collectAsStateWithLifecycle()
    val phoneRemoteError by vm.phoneRemoteError.collectAsStateWithLifecycle()

    var controlsVisible by remember { mutableStateOf(true) }
    var lastInteractionMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showSettings by remember { mutableStateOf(false) }
    var settingsTab by remember { mutableStateOf(SettingsTabType.INPUT) }
    var showTvWizard by remember { mutableStateOf(isTvDevice) }
    var showPhoneRemote by remember { mutableStateOf(false) }
    var volumeHudVisible by remember { mutableStateOf(false) }
    var pendingAudioSource by remember { mutableStateOf<AudioSourceType?>(null) }

    val aiRenderer = remember { AIThemeRenderer() }
    val breathController = remember { BeatBreathingController() }
    var elapsedSec by remember { mutableFloatStateOf(0f) }
    var measuredFps by remember { mutableIntStateOf(0) }

    val lifecycleOwner = LocalLifecycleOwner.current
    androidx.compose.runtime.DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshExternalMediaAccess()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isTvDevice) {
        vm.startAutoLanRemote(isTvDevice)
    }

    LaunchedEffect(autoConnectedTv?.id) {
        val tv = autoConnectedTv ?: return@LaunchedEffect
        Toast.makeText(context, "Auto-connected to ${tv.name}", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(connectedClientName) {
        val phone = connectedClientName ?: return@LaunchedEffect
        Toast.makeText(context, "$phone connected on Wi-Fi", Toast.LENGTH_SHORT).show()
    }

    LaunchedEffect(maxDisplayFps) {
        vm.setMaxDisplayFps(maxDisplayFps)
    }

    LaunchedEffect(state.fpsLimit, maxDisplayFps) {
        onRequestMaxRefreshRate(state.fpsLimit <= 0 || state.fpsLimit > 60)
    }

    // Choreographer-synced frame loop: supports 30, 60, or uncapped max display refresh rate (fpsLimit <= 0)
    LaunchedEffect(state.fpsLimit) {
        val targetFps = if (state.fpsLimit <= 0) 0 else state.fpsLimit.coerceAtLeast(15)
        val minIntervalNs = if (targetFps == 0) 0L else 1_000_000_000L / targetFps
        val toleranceNs = (minIntervalNs * 9L) / 10L
        var lastRenderNs = 0L
        var windowStartNs = 0L
        var framesInWindow = 0

        while (true) {
            withFrameNanos { frameTimeNs ->
                if (lastRenderNs == 0L) {
                    lastRenderNs = frameTimeNs
                    windowStartNs = frameTimeNs
                    framesInWindow = 1
                    return@withFrameNanos
                }
                val sinceLast = frameTimeNs - lastRenderNs
                if (targetFps == 0 || sinceLast >= toleranceNs) {
                    val dt = (sinceLast / 1_000_000_000f).coerceIn(0.001f, 0.1f)
                    lastRenderNs = frameTimeNs
                    elapsedSec += dt
                    framesInWindow++
                    val windowElapsedNs = frameTimeNs - windowStartNs
                    if (windowElapsedNs >= 500_000_000L) {
                        measuredFps = ((framesInWindow * 1_000_000_000L) / windowElapsedNs).toInt().coerceAtLeast(1)
                        framesInWindow = 0
                        windowStartNs = frameTimeNs
                    }
                }
            }
        }
    }

    // Auto-hide HUD controls after 3 seconds of inactivity
    LaunchedEffect(lastInteractionMs, showSettings, showTvWizard, showPhoneRemote) {
        if (!showSettings && !showTvWizard && !showPhoneRemote) {
            delay(3000L)
            controlsVisible = false
        }
    }

    LaunchedEffect(volumeHudVisible) {
        if (volumeHudVisible) {
            delay(1800L)
            volumeHudVisible = false
        }
    }

    LaunchedEffect(themeToast) {
        if (themeToast != null) {
            delay(1600L)
            vm.clearThemeToast()
        }
    }

    fun pokeControls() {
        controlsVisible = true
        lastInteractionMs = System.currentTimeMillis()
    }

    // MediaProjection launcher for internal device audio capture (no mic)
    val mediaProjectionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val data = result.data
        if (result.resultCode == Activity.RESULT_OK && data != null) {
            MediaProjectionCaptureService.startAndRun(context) {
                val ok = vm.startSystemAudioCapture(result.resultCode, data)
                if (!ok) {
                    MediaProjectionCaptureService.stop(context)
                    Toast.makeText(context, "Device sound capture unavailable on this device", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(context, "Device audio capture cancelled", Toast.LENGTH_SHORT).show()
        }
    }

    fun launchSystemAudioConsent() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            Toast.makeText(context, "Device sound capture requires Android 10 or newer", Toast.LENGTH_SHORT).show()
            return
        }
        val mgr = context.getSystemService(MediaProjectionManager::class.java)
        if (mgr != null) {
            mediaProjectionLauncher.launch(mgr.createScreenCaptureIntent())
        } else {
            Toast.makeText(context, "Device sound capture unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    // Runtime RECORD_AUDIO permission launcher for live mic / device capture
    val audioPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val target = pendingAudioSource
        pendingAudioSource = null
        if (granted && target != null) {
            if (target == AudioSourceType.SYSTEM_AUDIO) {
                launchSystemAudioConsent()
            } else {
                val ok = vm.setAudioSource(target)
                if (!ok) {
                    Toast.makeText(context, "Audio input unavailable on this device", Toast.LENGTH_SHORT).show()
                }
            }
        } else {
            Toast.makeText(context, "Audio permission is required for live capture", Toast.LENGTH_SHORT).show()
        }
    }

    fun requestSourceSwitch(source: AudioSourceType) {
        if (source == AudioSourceType.SYSTEM_AUDIO || source == AudioSourceType.MIC || source == AudioSourceType.DEVICE) {
            val hasPerm = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.RECORD_AUDIO
            ) == PackageManager.PERMISSION_GRANTED
            if (hasPerm) {
                if (source == AudioSourceType.SYSTEM_AUDIO) {
                    launchSystemAudioConsent()
                } else if (!vm.setAudioSource(source)) {
                    Toast.makeText(context, "Audio capture unavailable", Toast.LENGTH_SHORT).show()
                }
            } else {
                pendingAudioSource = source
                audioPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        } else {
            vm.setAudioSource(source)
        }
    }

    // Zero-permission Photo Picker for user dancer videos / GIFs
    val mediaPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        vm.importUserDancerMedia(uris)
    }

    val audioFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            vm.loadExternalAudioFile(uri)
        }
    }

    val lrcFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) vm.importLrcFile(uri)
    }

    if (showPhoneRemote) {
        RemoteControlView(
            url = phoneRemoteUrl,
            statusText = phoneRemoteStatus,
            errorMessage = phoneRemoteError,
            discoveredTvs = discoveredTvs,
            autoConnectedTv = autoConnectedTv,
            remoteConnected = remoteConnected,
            onUrlChanged = { vm.updatePhoneRemoteUrl(it) },
            onConnectManual = { vm.connectManualRemoteUrl() },
            onSelectTv = { vm.selectDiscoveredTv(it) },
            onRescanWifi = { vm.rescanLocalWifi() },
            onSendCommand = { type, extras -> vm.sendPhoneRemoteCommand(type, extras) },
            onBack = { showPhoneRemote = false }
        )
        return
    }

    val bgColor = remember(state.backgroundColor) { parseHexColor(state.backgroundColor, Color.Black) }
    val strobeBaseColor = remember(state.strobeColor) { parseHexColor(state.strobeColor, Color.White) }
    val isVideoTheme = state.theme == VisualThemeType.VIDEO_DANCERS
    val breathFrame = if (isVideoTheme) {
        remember { com.example.visuals.BeatBreathFrame() }
    } else {
        remember(features.beatCount, features.beatPulse, elapsedSec, state.beatRhythm) {
            breathController.update(features, state.beatRhythm, elapsedSec, 0.033f)
        }
    }

    // Strobe overlay alpha computation with Reduced Flash Mode safety cap (2 Hz / 35% alpha)
    val strobeAlpha = remember(
        state.strobeEnabled,
        state.strobeStyle,
        state.strobeMode,
        state.strobeIntensity,
        state.strobeSensitivity,
        state.strobeSpeedHz,
        state.reducedFlashMode,
        features.bass,
        features.kickPulse,
        elapsedSec
    ) {
        if (!state.strobeEnabled || state.strobeStyle != StrobeStyle.FLASH) 0f
        else {
            val raw = if (state.strobeMode == StrobeTriggerMode.BASS_BPM) {
                val threshold = 1.0f - state.strobeSensitivity.coerceIn(0.05f, 0.9f)
                if (features.bass >= threshold || features.isKick) {
                    (features.kickPulse * state.strobeIntensity).coerceIn(0f, 1f)
                } else 0f
            } else {
                val hz = if (state.reducedFlashMode) minOf(2f, state.strobeSpeedHz) else state.strobeSpeedHz
                if (sin(elapsedSec * hz * 6.283185f) > 0.35f) state.strobeIntensity else 0f
            }
            if (state.reducedFlashMode) raw.coerceAtMost(0.35f) else raw.coerceAtMost(0.85f)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .pointerInput(state.audioSource, state.volume) {
                detectTapGestures { pokeControls() }
            }
            .pointerInput(state.audioSource, state.volume) {
                var totalDragX = 0f
                var totalDragY = 0f
                var startedLeft = false
                detectDragGestures(
                    onDragStart = { offset ->
                        pokeControls()
                        totalDragX = 0f
                        totalDragY = 0f
                        startedLeft = offset.x < size.width * 0.35f
                    },
                    onDrag = { change, dragAmount ->
                        totalDragX += dragAmount.x
                        totalDragY += dragAmount.y
                        if (startedLeft && state.audioSource != AudioSourceType.MIC && abs(totalDragY) > abs(totalDragX)) {
                            change.consume()
                            val delta = -dragAmount.y / (size.height * 0.65f)
                            vm.setVolume(state.volume + delta)
                            volumeHudVisible = true
                        }
                    },
                    onDragEnd = {
                        if (abs(totalDragX) > 120f && abs(totalDragX) > abs(totalDragY) * 1.4f) {
                            vm.swipeTheme(forward = totalDragX < 0f)
                        }
                    }
                )
            }
    ) {
        // 1. Visual Theme Layer
        if (isVideoTheme) {
            TMDancersOverlay(
                config = state.tmConfig,
                clips = state.dancerClips,
                featuresFlow = vm.features,
                controlsVisible = controlsVisible,
                offsetXPercent = state.offsetX,
                offsetYPercent = state.offsetY,
                tvProfile = state.tvProfile,
                globalMotionBlur = state.motionBlur,
                blurAmount = state.blurAmount,
                visualizersEnabled = state.visualizersEnabled,
                drawingEngine = state.drawingEngine,
                videoDecoderMode = state.videoDecoderMode,
                fpsLimit = state.fpsLimit,
                onAssignClip = { tileIdx, clipId -> vm.assignClipToTile(tileIdx, clipId) }
            )
        } else if (!state.visualizersEnabled) {
            Box(
                modifier = Modifier.fillMaxSize().background(bgColor),
                contentAlignment = Alignment.Center
            ) {
                if (controlsVisible) {
                    Text(
                        text = "Visualizers Off (Performance Mode)",
                        color = Color.White.copy(alpha = 0.45f),
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            when (state.drawingEngine) {
                DrawingEngine.GLES2 -> {
                    GlVisualizerOverlay(
                        requestEs3 = false,
                        overlayMode = false,
                        featuresFlow = vm.features,
                        bgColor = bgColor,
                        tvProfile = state.tvProfile,
                    )
                }
                DrawingEngine.GLES3 -> {
                    GlVisualizerOverlay(
                        requestEs3 = true,
                        overlayMode = false,
                        featuresFlow = vm.features,
                        bgColor = bgColor,
                        tvProfile = state.tvProfile,
                    )
                }
                DrawingEngine.SURFACE_HARDWARE -> {
                    SurfaceHardwareVisualizerOverlay(
                        overlayMode = false,
                        featuresFlow = vm.features,
                        theme = state.theme,
                        bgColor = bgColor,
                        fpsLimit = state.fpsLimit,
                    )
                }
                DrawingEngine.COMPOSE_CANVAS -> {
                    val effectiveBlurDp = if (state.tvProfile == TvPerformanceProfile.SLOW) 0f else maxOf(state.blurAmount, 2.5f)
                    val canvasModifier = Modifier
                        .fillMaxSize()
                        .alpha(0.50f)
                        .graphicsLayer {
                            scaleX = breathFrame.scale
                            scaleY = breathFrame.scale
                            translationX = size.width * (state.offsetX / 100f)
                            translationY = size.height * (state.offsetY / 100f)
                        }
                        .let { mod ->
                            if (effectiveBlurDp > 0.2f) mod.blur(effectiveBlurDp.dp) else mod
                        }
                    Canvas(modifier = canvasModifier) {
                        when (state.theme) {
                            VisualThemeType.AI_THEME -> aiRenderer.draw(
                                scope = this,
                                config = state.aiTheme,
                                features = features,
                                elapsedSec = elapsedSec,
                                profile = state.tvProfile,
                                globalMotionBlur = state.motionBlur,
                            )
                            VisualThemeType.MINIMAL -> ClassicVisualThemes.drawMinimal(this, features, elapsedSec, state.tvProfile)
                            VisualThemeType.STROBE -> ClassicVisualThemes.drawStrobe(this, features, elapsedSec, state.tvProfile)
                            VisualThemeType.CYBER -> ClassicVisualThemes.drawCyber(this, features, elapsedSec, state.tvProfile)
                            VisualThemeType.LIQUID -> ClassicVisualThemes.drawLiquid(this, features, elapsedSec, state.tvProfile)
                            VisualThemeType.SILHOUETTE -> ClassicVisualThemes.drawSilhouette(this, features, elapsedSec, state.tvProfile)
                            VisualThemeType.VIDEO_DANCERS -> Unit
                        }

                        // Ambient Beat & Breathing Vignette / Aura overlay
                        breathController.drawOverlay(this, breathFrame, state.beatRhythm)
                    }
                }
            }
        }

        // 2. Synced Lyrics Overlay (active when playing Track / File)
        if (state.audioSource == AudioSourceType.FILE) {
            LyricsOverlay(
                enabled = state.lyricsEnabled,
                lines = state.lyricsLines,
                positionSec = positionSec,
                activeFonts = state.activeFonts,
                selectedEffect = state.selectedLyricEffect,
                features = features,
                elapsedSec = elapsedSec,
            )
        }

        // 3. Strobe Flash / Lightning Animation Overlay
        if (state.strobeEnabled && state.strobeStyle == StrobeStyle.LIGHTNING) {
            LightningStrobeOverlay(
                enabled = true,
                strobeMode = state.strobeMode,
                strobeColor = strobeBaseColor,
                strobeIntensity = state.strobeIntensity,
                strobeSensitivity = state.strobeSensitivity,
                strobeSpeedHz = state.strobeSpeedHz,
                reducedFlashMode = state.reducedFlashMode,
                features = features,
                elapsedSec = elapsedSec,
                tvProfile = state.tvProfile,
            )
        } else if (strobeAlpha > 0.01f) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(strobeBaseColor.copy(alpha = strobeAlpha))
            )
        }

        // 4. Persistent TV FPS corner counter & Auto-fading HUD Overlays
        if (isTvDevice) {
            val targetLabel = when {
                state.fpsLimit <= 0 || state.fpsLimit > 60 -> "MAX $maxDisplayFps"
                else -> "TGT ${state.fpsLimit}"
            }
            TvFpsBadge(
                fps = measuredFps,
                targetLabel = targetLabel,
                modifier = Modifier.align(Alignment.TopStart)
            )
        }

        NowPlayingOverlay(
            visible = controlsVisible,
            audioSource = state.audioSource,
            track = state.currentTrack,
            externalMedia = externalMedia,
            features = features,
            topOffset = if (isTvDevice) 46.dp else 0.dp,
            modifier = Modifier.align(Alignment.TopStart)
        )

        BpmCounterHud(
            visible = controlsVisible,
            config = state.beatRhythm,
            features = features,
            accentColor = breathFrame.activeColor,
            onClick = {
                settingsTab = SettingsTabType.VISUALIZER
                showSettings = true
            },
            modifier = Modifier.align(Alignment.TopCenter)
        )

        VolumeHudIndicator(
            visible = volumeHudVisible,
            volume = state.volume,
            modifier = Modifier.align(Alignment.CenterStart)
        )

        // Theme swipe toast
        AnimatedVisibility(
            visible = themeToast != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = ClubCardGlass
            ) {
                Text(
                    text = themeToast.orEmpty(),
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = NeonCyan,
                    modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp)
                )
            }
        }

        val effectivePlaying = if (state.audioSource != AudioSourceType.FILE && externalMedia != null) {
            externalMedia!!.isPlaying
        } else {
            isPlaying
        }
        TransportBar(
            visible = controlsVisible,
            audioSource = state.audioSource,
            isPlaying = effectivePlaying,
            positionSec = positionSec,
            durationSec = durationSec,
            onPrev = { pokeControls(); vm.previousTrack() },
            onTogglePlay = { pokeControls(); vm.togglePlayPause() },
            onNext = { pokeControls(); vm.nextTrack() },
            onSeek = { pokeControls(); vm.seekTo(it) },
            onOpenInput = {
                pokeControls()
                settingsTab = SettingsTabType.INPUT
                showSettings = true
            },
            onOpenSettings = {
                pokeControls()
                showSettings = true
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )

        // 5. Modals
        if (showSettings) {
            UnifiedSettingsModal(
                selectedTab = settingsTab,
                onSelectTab = { settingsTab = it },
                state = state,
                aiState = aiState,
                serverStatus = serverStatus,
                remoteConnected = remoteConnected,
                connectedClientName = connectedClientName,
                discoveredTvs = discoveredTvs,
                autoConnectedTv = autoConnectedTv,
                maxDisplayFps = maxDisplayFps,
                externalMedia = externalMedia,
                mediaAccessEnabled = mediaAccessEnabled,
                onOpenNotificationAccess = { MediaSessionBridge.openNotificationAccessSettings(context) },
                onMediaPrev = { vm.previousTrack() },
                onMediaPlayPause = { vm.togglePlayPause() },
                onMediaNext = { vm.nextTrack() },
                onClose = { showSettings = false; pokeControls() },
                onSelectAudioSource = { requestSourceSwitch(it) },
                onSelectBuiltInTrack = { vm.selectTrackIndex(it) },
                onPickAudioFile = { audioFileLauncher.launch(arrayOf("audio/*")) },
                onToggleLyrics = { vm.setLyricsEnabled(it) },
                onSelectLyricSource = { vm.setLyricSource(it) },
                onSelectLyricEffect = { vm.setLyricEffect(it) },
                onToggleLyricFont = { vm.toggleLyricFont(it) },
                onImportLrc = { lrcFileLauncher.launch(arrayOf("text/*", "application/octet-stream")) },
                onSelectTheme = { vm.setTheme(it, showBanner = true) },
                onUpdateTmConfig = { vm.updateTmConfig(it) },
                onPickDancerMedia = {
                    mediaPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                    )
                },
                onDeleteUserClip = { vm.deleteUserClip(it) },
                onGenerateAiTheme = { vm.generateAiTheme(it) },
                onSelectAiTheme = { vm.selectAiTheme(it) },
                onToggleLikeAiTheme = { vm.toggleLikeAiTheme(it) },
                onDeleteAiTheme = { vm.deleteAiTheme(it) },
                onUpdateParams = { vm.updateVisualizerParams(it) },
                onSetStrobeEnabled = { vm.setStrobeEnabled(it) },
                onUpdateBeatRhythm = { vm.updateBeatRhythm(it) },
                onApplyPreset = { vm.applyPreset(it) },
                onSavePreset = { vm.saveCurrentAsPreset(it) },
                onDeletePreset = { vm.deletePreset(it) },
                onSelectTvProfile = { vm.applyTvProfile(it) },
                onToggleServer = { vm.toggleLocalRemoteServer() },
                onRescanWifi = { vm.rescanLocalWifi() },
                onSelectDiscoveredTv = { vm.selectDiscoveredTv(it) },
                onOpenTvWizard = { showSettings = false; showTvWizard = true },
                onOpenPhoneRemoteMode = { showSettings = false; showPhoneRemote = true },
            )
        }

        if (showStrobeModal) {
            StrobeSafetyModal(
                onEnableFull = { vm.confirmStrobeWarning(reducedFlash = false) },
                onEnableReduced = { vm.confirmStrobeWarning(reducedFlash = true) },
                onDismiss = { vm.dismissStrobeWarning() }
            )
        }

        if (showTvWizard) {
            TVStartupWizard(
                currentProfile = state.tvProfile,
                visualizersEnabled = state.visualizersEnabled,
                serverUrl = serverStatus.baseUrl,
                remoteConnected = remoteConnected,
                connectedClientName = connectedClientName,
                onSelectProfile = { vm.applyTvProfile(it) },
                onToggleVisualizers = { en -> vm.updateVisualizerParams { it.copy(visualizersEnabled = en) } },
                onStartServer = { if (!serverStatus.running) vm.toggleLocalRemoteServer() },
                onDismiss = { showTvWizard = false; pokeControls() }
            )
        }
    }
}

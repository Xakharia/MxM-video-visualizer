package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.DancerClip
import com.example.data.DrawingEngine
import com.example.data.MusicFeatures
import com.example.data.TMDancersConfig
import com.example.data.TvPerformanceProfile
import com.example.data.VideoDecoderMode
import com.example.data.VisualizerBarsStyle
import com.example.ui.theme.ClubSurface
import com.example.ui.theme.NeonCyan
import com.example.visuals.BackgroundBarsRenderer
import com.example.visuals.BeatLightningOverlay
import com.example.visuals.GlVisualizerOverlay
import com.example.visuals.NaturalSmokeOverlay
import com.example.visuals.NormalizedTileRect
import com.example.visuals.SmokeLayer
import com.example.visuals.SurfaceHardwareVisualizerOverlay
import com.example.visuals.VideoMotionField
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlin.random.Random

private const val RANDOM_ROTATE_INTERVAL_MS = 30_000L
private const val DEFAULT_INITIAL_RATIO = 9f / 16f

@Composable
fun TMDancersOverlay(
    config: TMDancersConfig,
    clips: List<DancerClip>,
    featuresFlow: StateFlow<MusicFeatures>,
    controlsVisible: Boolean,
    offsetXPercent: Float,
    offsetYPercent: Float,
    tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    globalMotionBlur: Float = 0f,
    blurAmount: Float = 3f,
    visualizersEnabled: Boolean = true,
    drawingEngine: DrawingEngine = DrawingEngine.COMPOSE_CANVAS,
    videoDecoderMode: VideoDecoderMode = VideoDecoderMode.HARDWARE_TEXTURE,
    fpsLimit: Int = 60,
    elapsedSec: Float = 0f,
    reducedFlashMode: Boolean = false,
    onAssignClip: (tileIndex: Int, clipId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (clips.isEmpty()) return

    var chooserTileIndex by remember { mutableIntStateOf(-1) }
    val tileAspectRatios = remember { mutableStateMapOf<Int, Float>() }
    var targetPalette by remember { mutableStateOf(VideoPalette()) }
    var motionField by remember { mutableStateOf<VideoMotionField?>(null) }

    val smoothPrimary by animateColorAsState(targetPalette.primary, tween(850), label = "bar_primary")
    val smoothSecondary by animateColorAsState(targetPalette.secondary, tween(850), label = "bar_secondary")
    val smoothAccent by animateColorAsState(targetPalette.accent, tween(850), label = "bar_accent")

    // Optional random clip rotation every 30s (never driven by beats)
    LaunchedEffect(config.playMode, clips.size, config.tileCount) {
        if (config.playMode == "random" && clips.size > 1) {
            while (true) {
                delay(RANDOM_ROTATE_INTERVAL_MS)
                for (i in 0 until config.tileCount) {
                    onAssignClip(i, clips[Random.nextInt(clips.size)].id)
                }
            }
        }
    }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        val barsEnabled = visualizersEnabled && config.showVisualizerBars
        val barsBehind = barsEnabled && config.visualizerBarsLayer != "front"
        val barsFront = barsEnabled && config.visualizerBarsLayer == "front"

        // Preserve each video's ACTUAL aspect ratio, preferring full top-to-bottom height
        val count = config.tileCount.coerceIn(1, 3)
        val gap = if (count > 1) config.tileGapDp.coerceIn(0, 64).dp else 0.dp
        val outerPad = if (count > 1) (gap * 0.6f).coerceAtLeast(8.dp) else 0.dp
        val availWidth = (maxWidth - outerPad * 2 - gap * (count - 1)).coerceAtLeast(1.dp)
        val availHeight = maxHeight.coerceAtLeast(1.dp)

        val desiredWidths = (0 until count).map { idx ->
            val ratio = (tileAspectRatios[idx] ?: DEFAULT_INITIAL_RATIO).coerceIn(0.25f, 4f)
            availHeight * ratio
        }
        val totalDesiredWidth = desiredWidths.fold(0f) { acc, w -> acc + w.value }
        val widthFitScale = if (totalDesiredWidth > availWidth.value && totalDesiredWidth > 0f) {
            availWidth.value / totalDesiredWidth
        } else {
            1f
        }
        val resolvedHeight = availHeight * widthFitScale

        // Compute normalized tile rectangles (0..1) so front smoke breaks apart naturally along video frames & gaps
        val resolvedWidthsDp = (0 until count).map { idx -> desiredWidths[idx] * widthFitScale }
        val rowTotalWidth = resolvedWidthsDp.fold(0f) { acc, w -> acc + w.value } + gap.value * (count - 1)
        val safeMaxW = maxWidth.value.coerceAtLeast(1f)
        val safeMaxH = maxHeight.value.coerceAtLeast(1f)
        var cursorX = (safeMaxW - rowTotalWidth) * 0.5f
        val topNorm = (((safeMaxH - resolvedHeight.value) * 0.5f) / safeMaxH).coerceIn(0f, 1f)
        val bottomNorm = (((safeMaxH + resolvedHeight.value) * 0.5f) / safeMaxH).coerceIn(0f, 1f)
        val tileRects = ArrayList<NormalizedTileRect>(count)
        for (idx in 0 until count) {
            val wVal = resolvedWidthsDp[idx].value
            tileRects.add(
                NormalizedTileRect(
                    left = (cursorX / safeMaxW).coerceIn(0f, 1f),
                    top = topNorm,
                    right = ((cursorX + wVal) / safeMaxW).coerceIn(0f, 1f),
                    bottom = bottomNorm,
                )
            )
            cursorX += wVal + gap.value
        }

        // 1. Back Smoke Layer (very soft, heavy, low brightness behind the videos)
        if (config.smokeEnabled) {
            IsolatedSmokeLayer(
                layer = SmokeLayer.BACK,
                intensity = config.smokeIntensity,
                tileRects = tileRects,
                motionField = null,
                featuresFlow = featuresFlow,
                primaryColor = smoothPrimary,
                secondaryColor = smoothSecondary,
                tvProfile = tvProfile,
            )
        }

        // 2. Behind Spectrum Bars (optional)
        if (barsBehind) {
            SpectrumBarsLayer(
                featuresFlow = featuresFlow,
                style = config.visualizerBarsStyle,
                drawingEngine = drawingEngine,
                offsetXPercent = offsetXPercent,
                offsetYPercent = offsetYPercent,
                tvProfile = tvProfile,
                globalMotionBlur = globalMotionBlur,
                blurAmount = blurAmount,
                fpsLimit = fpsLimit,
                primaryColor = smoothPrimary,
                secondaryColor = smoothSecondary,
                accentColor = smoothAccent,
            )
        }

        // 3. Video Tiles with clear gap
        Row(
            modifier = Modifier.padding(horizontal = outerPad),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (tileIdx in 0 until count) {
                val assignedId = config.assignedClipIds.getOrNull(tileIdx)
                val clip = clips.firstOrNull { it.id == assignedId }
                    ?: clips[tileIdx % clips.size]
                val resolvedWidth = resolvedWidthsDp[tileIdx]

                DancerVideoTile(
                    tileIndex = tileIdx,
                    tileCount = count,
                    clip = clip,
                    fitMode = config.fitMode,
                    controlsVisible = controlsVisible,
                    decoderMode = videoDecoderMode,
                    sampleColors = tileIdx == 0 && (barsEnabled || config.beatLightningEnabled || config.smokeEnabled) &&
                        videoDecoderMode != VideoDecoderMode.HARDWARE_SURFACE &&
                        tvProfile != TvPerformanceProfile.SLOW,
                    onAspectRatioResolved = { idx, ratio ->
                        val prev = tileAspectRatios[idx]
                        if (prev == null || kotlin.math.abs(prev - ratio) > 0.01f) {
                            tileAspectRatios[idx] = ratio
                        }
                    },
                    onPaletteSampled = { pal -> targetPalette = pal },
                    onMotionFieldSampled = { mf -> motionField = mf },
                    onCycleClip = {
                        val curIdx = clips.indexOfFirst { it.id == clip.id }
                        val next = clips[(curIdx + 1) % clips.size]
                        onAssignClip(tileIdx, next.id)
                    },
                    onOpenChooser = { chooserTileIndex = tileIdx },
                    modifier = Modifier.size(width = resolvedWidth, height = resolvedHeight)
                )
            }
        }

        // 4. Front Smoke Layer (flows between videos & breaks apart along video frames)
        if (config.smokeEnabled) {
            IsolatedSmokeLayer(
                layer = SmokeLayer.FRONT,
                intensity = config.smokeIntensity,
                tileRects = tileRects,
                motionField = motionField,
                featuresFlow = featuresFlow,
                primaryColor = smoothPrimary,
                secondaryColor = smoothSecondary,
                tvProfile = tvProfile,
            )
        }

        // 5. Video-Color-Matched Blurred Beat Lightning (50% transparent)
        if (config.beatLightningEnabled) {
            IsolatedBeatLightningLayer(
                featuresFlow = featuresFlow,
                elapsedSec = elapsedSec,
                primaryColor = smoothPrimary,
                secondaryColor = smoothSecondary,
                accentColor = smoothAccent,
                blurAmountDp = blurAmount,
                tvProfile = tvProfile,
                reducedFlashMode = reducedFlashMode,
            )
        }

        // 6. Foreground Spectrum Bars (50% transparent + blur + animation traces + video-matched)
        if (barsFront) {
            SpectrumBarsLayer(
                featuresFlow = featuresFlow,
                style = config.visualizerBarsStyle,
                drawingEngine = drawingEngine,
                offsetXPercent = offsetXPercent,
                offsetYPercent = offsetYPercent,
                tvProfile = tvProfile,
                globalMotionBlur = globalMotionBlur,
                blurAmount = blurAmount,
                fpsLimit = fpsLimit,
                primaryColor = smoothPrimary,
                secondaryColor = smoothSecondary,
                accentColor = smoothAccent,
            )
        }
    }

    if (chooserTileIndex >= 0) {
        val currentId = config.assignedClipIds.getOrNull(chooserTileIndex)
        Dialog(onDismissRequest = { chooserTileIndex = -1 }) {
            Surface(
                shape = RoundedCornerShape(20.dp),
                color = ClubSurface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Select Clip — Tile ${chooserTileIndex + 1}",
                            style = MaterialTheme.typography.titleLarge,
                            color = Color.White
                        )
                        IconButton(onClick = { chooserTileIndex = -1 }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = Color.White
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.fillMaxHeight(0.55f)
                    ) {
                        items(clips, key = { it.id }) { item ->
                            val selected = item.id == currentId
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (selected) NeonCyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                                        RoundedCornerShape(12.dp)
                                    )
                                    .clickable {
                                        onAssignClip(chooserTileIndex, item.id)
                                        chooserTileIndex = -1
                                    }
                                    .padding(horizontal = 14.dp, vertical = 12.dp)
                                    .testTag("pick_clip_${item.id}"),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Movie,
                                        contentDescription = null,
                                        tint = if (selected) NeonCyan else Color.White.copy(alpha = 0.7f),
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Column {
                                        Text(
                                            text = item.name,
                                            color = Color.White,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = if (item.isGif) "Animated GIF" else if (item.isUser) "Custom Video" else "Built-in Loop",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = Color.White.copy(alpha = 0.55f)
                                        )
                                    }
                                }
                                if (selected) {
                                    Icon(
                                        imageVector = Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = NeonCyan
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun IsolatedSmokeLayer(
    layer: SmokeLayer,
    intensity: Float,
    tileRects: List<NormalizedTileRect>,
    motionField: VideoMotionField?,
    featuresFlow: StateFlow<MusicFeatures>,
    primaryColor: Color,
    secondaryColor: Color,
    tvProfile: TvPerformanceProfile,
) {
    val features by featuresFlow.collectAsStateWithLifecycle()
    NaturalSmokeOverlay(
        enabled = true,
        layer = layer,
        intensity = intensity,
        tileRects = tileRects,
        motionField = motionField,
        features = features,
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        tvProfile = tvProfile,
    )
}

@Composable
private fun IsolatedBeatLightningLayer(
    featuresFlow: StateFlow<MusicFeatures>,
    elapsedSec: Float,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
    blurAmountDp: Float,
    tvProfile: TvPerformanceProfile,
    reducedFlashMode: Boolean,
) {
    val features by featuresFlow.collectAsStateWithLifecycle()
    BeatLightningOverlay(
        enabled = true,
        features = features,
        elapsedSec = elapsedSec,
        primaryColor = primaryColor,
        secondaryColor = secondaryColor,
        accentColor = accentColor,
        blurAmountDp = blurAmountDp,
        tvProfile = tvProfile,
        reducedFlashMode = reducedFlashMode,
    )
}

/**
 * Isolated composable so high-frequency audio FFT updates only redraw the bars Canvas
 * without recomposing the video dancer tiles.
 */
@Composable
private fun SpectrumBarsLayer(
    featuresFlow: StateFlow<MusicFeatures>,
    style: VisualizerBarsStyle,
    drawingEngine: DrawingEngine,
    offsetXPercent: Float,
    offsetYPercent: Float,
    tvProfile: TvPerformanceProfile,
    globalMotionBlur: Float,
    blurAmount: Float,
    fpsLimit: Int,
    primaryColor: Color,
    secondaryColor: Color,
    accentColor: Color,
) {
    val offsetMod = Modifier
        .fillMaxSize()
        .graphicsLayer {
            translationX = size.width * (offsetXPercent / 100f)
            translationY = size.height * (offsetYPercent / 100f)
        }

    when (drawingEngine) {
        DrawingEngine.GLES2 -> {
            GlVisualizerOverlay(
                requestEs3 = false,
                overlayMode = true,
                featuresFlow = featuresFlow,
                barsStyle = style,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                tvProfile = tvProfile,
                motionBlur = globalMotionBlur,
                modifier = offsetMod,
            )
        }
        DrawingEngine.GLES3 -> {
            GlVisualizerOverlay(
                requestEs3 = true,
                overlayMode = true,
                featuresFlow = featuresFlow,
                barsStyle = style,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                tvProfile = tvProfile,
                motionBlur = globalMotionBlur,
                modifier = offsetMod,
            )
        }
        DrawingEngine.SURFACE_HARDWARE -> {
            SurfaceHardwareVisualizerOverlay(
                overlayMode = true,
                featuresFlow = featuresFlow,
                barsStyle = style,
                primaryColor = primaryColor,
                secondaryColor = secondaryColor,
                fpsLimit = fpsLimit,
                blurAmount = blurAmount,
                motionBlur = globalMotionBlur,
                modifier = offsetMod,
            )
        }
        DrawingEngine.COMPOSE_CANVAS -> {
            val barsRenderer = remember { BackgroundBarsRenderer() }
            val features by featuresFlow.collectAsStateWithLifecycle()
            val effectiveBlurDp = if (tvProfile == TvPerformanceProfile.SLOW) 0f else blurAmount.coerceIn(0f, 18f)
            Canvas(
                modifier = offsetMod.let { mod -> if (effectiveBlurDp > 0.2f) mod.blur(effectiveBlurDp.dp) else mod }
            ) {
                barsRenderer.draw(
                    scope = this,
                    features = features,
                    style = style,
                    tvProfile = tvProfile,
                    globalMotionBlur = globalMotionBlur,
                    primaryColor = primaryColor,
                    secondaryColor = secondaryColor,
                    accentColor = accentColor,
                )
            }
        }
    }
}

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
import com.example.visuals.GlVisualizerOverlay
import com.example.visuals.SurfaceHardwareVisualizerOverlay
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
    onAssignClip: (tileIndex: Int, clipId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (clips.isEmpty()) return

    var chooserTileIndex by remember { mutableIntStateOf(-1) }
    val tileAspectRatios = remember { mutableStateMapOf<Int, Float>() }
    var targetPalette by remember { mutableStateOf(VideoPalette()) }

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

        Row(
            modifier = Modifier.padding(horizontal = outerPad),
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (tileIdx in 0 until count) {
                val assignedId = config.assignedClipIds.getOrNull(tileIdx)
                val clip = clips.firstOrNull { it.id == assignedId }
                    ?: clips[tileIdx % clips.size]
                val resolvedWidth = desiredWidths[tileIdx] * widthFitScale

                DancerVideoTile(
                    tileIndex = tileIdx,
                    tileCount = count,
                    clip = clip,
                    fitMode = config.fitMode,
                    controlsVisible = controlsVisible,
                    decoderMode = videoDecoderMode,
                    sampleColors = tileIdx == 0 && barsEnabled &&
                        videoDecoderMode != VideoDecoderMode.HARDWARE_SURFACE &&
                        tvProfile != TvPerformanceProfile.SLOW,
                    onAspectRatioResolved = { idx, ratio ->
                        val prev = tileAspectRatios[idx]
                        if (prev == null || kotlin.math.abs(prev - ratio) > 0.01f) {
                            tileAspectRatios[idx] = ratio
                        }
                    },
                    onPaletteSampled = { pal -> targetPalette = pal },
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

        // Foreground visualizer bars IN FRONT of dancer tiles (default, 50% transparent + blurred + video-matched)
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
                modifier = offsetMod,
            )
        }
        DrawingEngine.COMPOSE_CANVAS -> {
            val barsRenderer = remember { BackgroundBarsRenderer() }
            val features by featuresFlow.collectAsStateWithLifecycle()
            val effectiveBlurDp = if (tvProfile == TvPerformanceProfile.SLOW) 0f else maxOf(blurAmount, 2.5f)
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

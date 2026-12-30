package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.DancerClip
import com.example.data.MusicFeatures
import com.example.data.TMDancersConfig
import com.example.data.TvPerformanceProfile
import com.example.ui.theme.ClubSurface
import com.example.ui.theme.NeonCyan
import com.example.visuals.BackgroundBarsRenderer
import kotlinx.coroutines.delay
import kotlin.random.Random

@Composable
fun TMDancersOverlay(
    config: TMDancersConfig,
    clips: List<DancerClip>,
    features: MusicFeatures,
    controlsVisible: Boolean,
    offsetXPercent: Float,
    offsetYPercent: Float,
    tvProfile: TvPerformanceProfile = TvPerformanceProfile.STANDARD,
    globalMotionBlur: Float = 0f,
    onAssignClip: (tileIndex: Int, clipId: String) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (clips.isEmpty()) return

    val barsRenderer = remember { BackgroundBarsRenderer() }
    val rotationPool = remember(clips, config.activeClipIds) {
        val active = if (config.activeClipIds.isEmpty()) clips else clips.filter { it.id in config.activeClipIds }
        active.ifEmpty { clips }
    }

    val tileZooms = remember { mutableStateListOf("none", "none", "none") }
    var lastZoomBeat by remember { mutableIntStateOf(0) }
    var chooserTileIndex by remember { mutableIntStateOf(-1) }

    // Random interval clip rotation
    LaunchedEffect(config.playMode, config.changeInterval, rotationPool.size, config.tileCount) {
        if (config.playMode == "random" && config.changeInterval != "bpm_change" && rotationPool.size > 1) {
            val sec = config.changeInterval.toLongOrNull() ?: 30L
            while (true) {
                delay(sec * 1000L)
                for (i in 0 until config.tileCount) {
                    val pick = rotationPool[Random.nextInt(rotationPool.size)]
                    onAssignClip(i, pick.id)
                }
            }
        }
    }

    // Beat / timer body zoom animation
    LaunchedEffect(features.beatCount, config.zoomMode, config.zoomBeats, config.zoomSync) {
        if (config.zoomMode == "beats" && config.zoomBeats > 0) {
            if (features.beatCount - lastZoomBeat >= config.zoomBeats) {
                lastZoomBeat = features.beatCount
                val targets = listOf("none", "upper", "lower")
                if (config.zoomSync == "synced") {
                    val next = targets[Random.nextInt(targets.size)]
                    for (i in 0..2) tileZooms[i] = next
                } else {
                    for (i in 0..2) tileZooms[i] = targets[Random.nextInt(targets.size)]
                }
            }
        } else if (config.zoomMode == "off") {
            for (i in 0..2) tileZooms[i] = "none"
        }
    }

    LaunchedEffect(config.zoomMode, config.zoomSeconds, config.zoomSync) {
        if (config.zoomMode == "timer" && config.zoomSeconds > 0) {
            val targets = listOf("none", "upper", "lower")
            while (true) {
                delay(config.zoomSeconds * 1000L)
                if (config.zoomSync == "synced") {
                    val next = targets[Random.nextInt(targets.size)]
                    for (i in 0..2) tileZooms[i] = next
                } else {
                    for (i in 0..2) tileZooms[i] = targets[Random.nextInt(targets.size)]
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        // Optional background visualizer bars BEHIND dancer tiles
        if (config.showVisualizerBars && config.visualizerBarsLayer != "front") {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = size.width * (offsetXPercent / 100f)
                        translationY = size.height * (offsetYPercent / 100f)
                    }
            ) {
                barsRenderer.draw(
                    scope = this,
                    features = features,
                    style = config.visualizerBarsStyle,
                    motionBlur = config.visualizerBarsMotionBlur,
                    motionBlurAmount = config.visualizerBarsMotionBlurAmount,
                    tvProfile = tvProfile,
                    globalMotionBlur = globalMotionBlur,
                )
            }
        }

        // 1 to 3 portrait dancer tiles
        Row(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    if (config.moveWithVisualizerPosition) {
                        translationX = size.width * (offsetXPercent / 100f)
                        translationY = size.height * (offsetYPercent / 100f)
                    }
                }
                .padding(horizontal = if (config.tileCount > 1) 6.dp else 0.dp),
            horizontalArrangement = Arrangement.spacedBy(if (config.tileCount > 1) 6.dp else 0.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            for (tileIdx in 0 until config.tileCount) {
                val assignedId = config.assignedClipIds.getOrNull(tileIdx)
                val clip = clips.firstOrNull { it.id == assignedId }
                    ?: rotationPool[tileIdx % rotationPool.size]
                val staggerShift = if (config.stagger && config.tileCount > 1) {
                    if (tileIdx % 2 == 1) 18f else -10f
                } else 0f

                DancerVideoTile(
                    tileIndex = tileIdx,
                    clip = clip,
                    fitMode = config.fitMode,
                    zoomTarget = tileZooms.getOrElse(tileIdx) { "none" },
                    controlsVisible = controlsVisible,
                    onCycleClip = {
                        val curIdx = rotationPool.indexOfFirst { it.id == clip.id }
                        val next = rotationPool[(curIdx + 1) % rotationPool.size]
                        onAssignClip(tileIdx, next.id)
                    },
                    onOpenChooser = { chooserTileIndex = tileIdx },
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(if (config.tileCount == 1) 1f else 0.94f)
                        .graphicsLayer { translationY = staggerShift }
                )
            }
        }

        // Optional foreground visualizer bars IN FRONT of dancer tiles
        if (config.showVisualizerBars && config.visualizerBarsLayer == "front") {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        translationX = size.width * (offsetXPercent / 100f)
                        translationY = size.height * (offsetYPercent / 100f)
                    }
            ) {
                barsRenderer.draw(
                    scope = this,
                    features = features,
                    style = config.visualizerBarsStyle,
                    motionBlur = config.visualizerBarsMotionBlur,
                    motionBlurAmount = config.visualizerBarsMotionBlurAmount,
                    tvProfile = tvProfile,
                    globalMotionBlur = globalMotionBlur,
                )
            }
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

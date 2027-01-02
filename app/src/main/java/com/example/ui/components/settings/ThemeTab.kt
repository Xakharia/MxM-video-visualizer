package com.example.ui.components.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.AiGenerationState
import com.example.data.AIThemeConfig
import com.example.data.TMDancersConfig
import com.example.data.TvPerformanceProfile
import com.example.data.VisualThemeType
import com.example.data.VisualizerBarsStyle
import com.example.data.VisualizerState
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary

@Composable
fun ThemeTab(
    state: VisualizerState,
    @Suppress("UNUSED_PARAMETER") aiState: AiGenerationState,
    @Suppress("UNUSED_PARAMETER") onSelectTheme: (VisualThemeType) -> Unit,
    onUpdateTmConfig: ((TMDancersConfig) -> TMDancersConfig) -> Unit,
    onUpdateParams: ((VisualizerState) -> VisualizerState) -> Unit,
    onPickDancerMedia: () -> Unit,
    onDeleteUserClip: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onGenerateAiTheme: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onSelectAiTheme: (AIThemeConfig) -> Unit,
    @Suppress("UNUSED_PARAMETER") onToggleLikeAiTheme: (String) -> Unit,
    @Suppress("UNUSED_PARAMETER") onDeleteAiTheme: (String) -> Unit,
) {
    val isLowPowerTv = state.tvProfile == TvPerformanceProfile.SLOW

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Video Stage & Atmosphere", style = MaterialTheme.typography.titleMedium, color = NeonCyan)

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(1, 2, 3).forEach { count ->
                FilterChip(
                    selected = state.tmConfig.tileCount == count,
                    onClick = { onUpdateTmConfig { it.copy(tileCount = count) } },
                    label = { Text("$count ${if (count == 1) "Video" else "Videos"}") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = NeonCyan.copy(alpha = 0.25f),
                        selectedLabelColor = Color.White
                    )
                )
            }
            FilterChip(
                selected = state.tmConfig.fitMode == "fill",
                onClick = { onUpdateTmConfig { it.copy(fitMode = if (it.fitMode == "fit") "fill" else "fit") } },
                label = { Text(if (state.tmConfig.fitMode == "fill") "Fill" else "Fit") }
            )
        }

        if (state.tmConfig.tileCount > 1) {
            StageSlider(
                label = "Gap Between Videos",
                value = state.tmConfig.tileGapDp.toFloat(),
                range = 0f..48f,
                readout = "${state.tmConfig.tileGapDp} dp",
                testTag = "video_gap_slider"
            ) { gap ->
                onUpdateTmConfig { it.copy(tileGapDp = gap.toInt().coerceIn(0, 64)) }
            }
        }

        // Atmosphere: Beat Lightning & Natural Smoke
        Spacer(Modifier.height(2.dp))
        Text("Stage Effects", style = MaterialTheme.typography.titleMedium, color = Color.White)

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Beat Lightning", color = Color.White, fontWeight = FontWeight.Medium)
                Text(
                    "Blurred, 50% transparent, video-matched lightning on beats",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Switch(
                checked = state.tmConfig.beatLightningEnabled,
                onCheckedChange = { en -> onUpdateTmConfig { it.copy(beatLightningEnabled = en) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan),
                modifier = Modifier.testTag("beat_lightning_toggle")
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Natural Smoke", color = Color.White, fontWeight = FontWeight.Medium)
                Text(
                    "Soft, heavy low-brightness smoke behind & between videos",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Switch(
                checked = state.tmConfig.smokeEnabled,
                onCheckedChange = { en -> onUpdateTmConfig { it.copy(smokeEnabled = en) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan),
                modifier = Modifier.testTag("smoke_toggle")
            )
        }

        if (state.tmConfig.smokeEnabled) {
            StageSlider(
                label = "Smoke Density",
                value = state.tmConfig.smokeIntensity,
                range = 0.2f..1f,
                readout = "${(state.tmConfig.smokeIntensity * 100).toInt()}%",
                testTag = "smoke_intensity_slider"
            ) { v ->
                onUpdateTmConfig { it.copy(smokeIntensity = v.coerceIn(0.15f, 1f)) }
            }
        }

        // Visualizer Bars, Blur & Animation Traces
        Spacer(Modifier.height(2.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Audio Spectrum Bars", color = Color.White, fontWeight = FontWeight.Medium)
            Switch(
                checked = state.tmConfig.showVisualizerBars,
                onCheckedChange = { show -> onUpdateTmConfig { it.copy(showVisualizerBars = show) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan)
            )
        }

        if (state.tmConfig.showVisualizerBars) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                VisualizerBarsStyle.entries.forEach { st ->
                    FilterChip(
                        selected = state.tmConfig.visualizerBarsStyle == st,
                        onClick = { onUpdateTmConfig { it.copy(visualizerBarsStyle = st) } },
                        label = { Text(st.label) }
                    )
                }
                FilterChip(
                    selected = state.tmConfig.visualizerBarsLayer == "front",
                    onClick = {
                        onUpdateTmConfig {
                            it.copy(visualizerBarsLayer = if (it.visualizerBarsLayer == "front") "behind" else "front")
                        }
                    },
                    label = { Text(if (state.tmConfig.visualizerBarsLayer == "front") "Layer: Front" else "Layer: Behind") }
                )
            }

            StageSlider(
                label = if (isLowPowerTv) "Visualizer Blur (Off on Low-Power TV)" else "Visualizer Blur",
                value = state.blurAmount,
                range = 0f..18f,
                readout = if (isLowPowerTv) "Off" else "${state.blurAmount.toInt()} dp",
                enabled = !isLowPowerTv,
                testTag = "stage_blur_slider"
            ) { v ->
                onUpdateParams { it.copy(blurAmount = v) }
            }

            StageSlider(
                label = if (isLowPowerTv) "Animation Traces (Off on Low-Power TV)" else "Animation Traces",
                value = state.motionBlur,
                range = 0f..0.95f,
                readout = if (isLowPowerTv) "Off" else "${(state.motionBlur * 100).toInt()}%",
                enabled = !isLowPowerTv,
                testTag = "stage_traces_slider"
            ) { v ->
                onUpdateParams { it.copy(motionBlur = v) }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Random Clip Rotation", color = Color.White)
            Switch(
                checked = state.tmConfig.playMode == "random",
                onCheckedChange = { r -> onUpdateTmConfig { it.copy(playMode = if (r) "random" else "loop") } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan)
            )
        }

        Button(
            onClick = onPickDancerMedia,
            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().testTag("add_dancer_media_button")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = stringResource(R.string.cd_upload_media))
            Spacer(Modifier.size(8.dp))
            Text("Add Video or GIF (Photo Picker)", fontWeight = FontWeight.Bold)
        }

        state.dancerClips.forEach { clip ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(clip.name, color = Color.White, fontWeight = FontWeight.Medium)
                    Text(
                        if (clip.isUser) "User ${if (clip.isGif) "GIF" else "Video"}" else "Built-in Loop",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary
                    )
                }
                if (clip.isUser) {
                    IconButton(onClick = { onDeleteUserClip(clip.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete), tint = NeonOrange)
                    }
                }
            }
        }
    }
}

@Composable
private fun StageSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    enabled: Boolean = true,
    testTag: String,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, color = if (enabled) Color.White else TextSecondary)
            Text(readout, color = if (enabled) NeonCyan else TextSecondary, fontWeight = FontWeight.SemiBold)
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            enabled = enabled,
            colors = SliderDefaults.colors(
                thumbColor = NeonCyan,
                activeTrackColor = NeonCyan,
                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
            ),
            modifier = Modifier.testTag(testTag)
        )
    }
}

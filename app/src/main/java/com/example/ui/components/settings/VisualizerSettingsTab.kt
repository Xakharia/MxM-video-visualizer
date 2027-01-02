package com.example.ui.components.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BeatBreathStyle
import com.example.data.BeatCadence
import com.example.data.BeatColorMode
import com.example.data.BeatRhythmConfig
import com.example.data.Preset
import com.example.data.StrobeStyle
import com.example.data.StrobeTriggerMode
import com.example.data.TvPerformanceProfile
import com.example.data.VisualizerState
import com.example.ui.theme.ClubBackgroundSwatchesHex
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.StrobeColorSwatchesHex
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.parseHexColor

@Composable
fun VisualizerSettingsTab(
    state: VisualizerState,
    maxDisplayFps: Int = 60,
    onUpdateParams: ((VisualizerState) -> VisualizerState) -> Unit,
    onSetStrobeEnabled: (Boolean) -> Unit,
    onUpdateBeatRhythm: ((BeatRhythmConfig) -> BeatRhythmConfig) -> Unit,
    onApplyPreset: (Preset) -> Unit,
    onSavePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
) {
    var presetName by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Reactivity & Performance", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text("Audio Visualizers", color = Color.White, fontWeight = FontWeight.Medium)
                Text("Turn off for smoother video playback on TV", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
            Switch(
                checked = state.visualizersEnabled,
                onCheckedChange = { enabled -> onUpdateParams { it.copy(visualizersEnabled = enabled) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan),
                modifier = Modifier.testTag("visualizers_enabled_toggle")
            )
        }
        LabeledSlider("Intensity", state.intensity, 0.4f..2.6f, "${(state.intensity * 100).toInt()}%") { v ->
            onUpdateParams { it.copy(intensity = v) }
        }
        LabeledSlider("Bass Sensitivity", state.bassSensitivity, 0.4f..2.6f, "${(state.bassSensitivity * 100).toInt()}%") { v ->
            onUpdateParams { it.copy(bassSensitivity = v) }
        }
        LabeledSlider("Beat Sensitivity", state.beatSensitivity, 0.4f..2.6f, "${(state.beatSensitivity * 100).toInt()}%") { v ->
            onUpdateParams { it.copy(beatSensitivity = v) }
        }
        val isLowPowerTv = state.tvProfile == TvPerformanceProfile.SLOW
        LabeledSlider(
            label = if (isLowPowerTv) "Animation Traces (Off on Low-Power TV)" else "Animation Traces (Trails)",
            value = state.motionBlur,
            range = 0f..0.95f,
            readout = if (isLowPowerTv) "Off" else "${(state.motionBlur * 100).toInt()}%",
            enabled = !isLowPowerTv
        ) { v ->
            onUpdateParams { it.copy(motionBlur = v) }
        }
        LabeledSlider(
            label = if (isLowPowerTv) "Visualizer Blur (Off on Low-Power TV)" else "Visualizer Blur",
            value = state.blurAmount,
            range = 0f..18f,
            readout = if (isLowPowerTv) "Off" else "${state.blurAmount.toInt()} dp",
            enabled = !isLowPowerTv
        ) { v ->
            onUpdateParams { it.copy(blurAmount = v) }
        }

        Text("Target Frame Rate", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Row(
            modifier = Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf(
                30 to "30 FPS",
                60 to "60 FPS",
                0 to "Max ($maxDisplayFps Hz)"
            ).forEach { (fps, label) ->
                FilterChip(
                    selected = if (fps == 0) state.fpsLimit <= 0 || state.fpsLimit > 60 else state.fpsLimit == fps,
                    onClick = { onUpdateParams { it.copy(fpsLimit = fps) } },
                    label = { Text(label) },
                    modifier = Modifier.testTag("fps_chip_$fps")
                )
            }
        }

        // Background color swatches
        Text("Background Color", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ClubBackgroundSwatchesHex.forEach { hex ->
                val active = state.backgroundColor.equals(hex, ignoreCase = true)
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .padding(6.dp)
                        .background(parseHexColor(hex), CircleShape)
                        .border(2.dp, if (active) NeonCyan else Color.White.copy(alpha = 0.25f), CircleShape)
                        .clickable { onUpdateParams { it.copy(backgroundColor = hex) } }
                )
            }
        }

        // Strobe Controls
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Strobe Lights", style = MaterialTheme.typography.titleMedium, color = NeonOrange)
            Switch(
                checked = state.strobeEnabled,
                onCheckedChange = onSetStrobeEnabled,
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonOrange),
                modifier = Modifier.testTag("strobe_toggle")
            )
        }
        if (state.strobeEnabled) {
            Text("Strobe Style", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StrobeStyle.entries.forEach { style ->
                    FilterChip(
                        selected = state.strobeStyle == style,
                        onClick = { onUpdateParams { it.copy(strobeStyle = style) } },
                        label = { Text(style.label) },
                        modifier = Modifier.testTag("strobe_style_${style.id}")
                    )
                }
            }
            Text("Trigger Mode", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StrobeTriggerMode.entries.forEach { mode ->
                    FilterChip(
                        selected = state.strobeMode == mode,
                        onClick = { onUpdateParams { it.copy(strobeMode = mode) } },
                        label = { Text(mode.label) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Reduced Flash (2 Hz max)", color = Color.White)
                Switch(
                    checked = state.reducedFlashMode,
                    onCheckedChange = { safe -> onUpdateParams { it.copy(reducedFlashMode = safe) } }
                )
            }
            if (state.strobeMode == StrobeTriggerMode.BASS_BPM) {
                LabeledSlider("Strobe Sensitivity", state.strobeSensitivity, 0.05f..0.9f, "${(state.strobeSensitivity * 100).toInt()}%") { v ->
                    onUpdateParams { it.copy(strobeSensitivity = v) }
                }
            } else {
                LabeledSlider("Manual Speed", state.strobeSpeedHz, 1f..20f, "${state.strobeSpeedHz.toInt()} Hz") { v ->
                    onUpdateParams { it.copy(strobeSpeedHz = v) }
                }
            }
            LabeledSlider("Strobe Brightness", state.strobeIntensity, 0.1f..1f, "${(state.strobeIntensity * 100).toInt()}%") { v ->
                onUpdateParams { it.copy(strobeIntensity = v) }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StrobeColorSwatchesHex.forEach { hex ->
                    val active = state.strobeColor.equals(hex, ignoreCase = true)
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .padding(8.dp)
                            .background(parseHexColor(hex), CircleShape)
                            .border(2.dp, if (active) NeonCyan else Color.White.copy(alpha = 0.25f), CircleShape)
                            .clickable { onUpdateParams { it.copy(strobeColor = hex) } }
                    )
                }
            }
        }

        // Beat & Breathing Rhythm
        Spacer(Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("Beat & Breathing Rhythm", style = MaterialTheme.typography.titleMedium, color = NeonCyan)
            Switch(
                checked = state.beatRhythm.enabled,
                onCheckedChange = { en -> onUpdateBeatRhythm { it.copy(enabled = en) } }
            )
        }
        if (state.beatRhythm.enabled) {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BeatCadence.entries.forEach { cad ->
                    FilterChip(
                        selected = state.beatRhythm.cadence == cad,
                        onClick = { onUpdateBeatRhythm { it.copy(cadence = cad) } },
                        label = { Text(cad.shortLabel) }
                    )
                }
            }
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BeatBreathStyle.entries.forEach { st ->
                    FilterChip(
                        selected = state.beatRhythm.style == st,
                        onClick = { onUpdateBeatRhythm { it.copy(style = st) } },
                        label = { Text(st.label) }
                    )
                }
                BeatColorMode.entries.forEach { cm ->
                    FilterChip(
                        selected = state.beatRhythm.colorMode == cm,
                        onClick = { onUpdateBeatRhythm { it.copy(colorMode = cm) } },
                        label = { Text(cm.label) }
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Show BPM Counter HUD", color = Color.White)
                Switch(
                    checked = state.beatRhythm.showBpmHud,
                    onCheckedChange = { show -> onUpdateBeatRhythm { it.copy(showBpmHud = show) } }
                )
            }
        }

        // X/Y Position Offset
        Spacer(Modifier.height(4.dp))
        Text("Visualizer Position", style = MaterialTheme.typography.titleMedium, color = Color.White)
        LabeledSlider("Offset X", state.offsetX, -50f..50f, "${state.offsetX.toInt()}%") { v ->
            onUpdateParams { it.copy(offsetX = v) }
        }
        LabeledSlider("Offset Y", state.offsetY, -50f..50f, "${state.offsetY.toInt()}%") { v ->
            onUpdateParams { it.copy(offsetY = v) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onUpdateParams { it.copy(offsetY = -25f) } }) { Text("Upper", color = Color.White) }
            OutlinedButton(onClick = { onUpdateParams { it.copy(offsetX = 0f, offsetY = 0f) } }) { Text("Center", color = NeonCyan) }
            OutlinedButton(onClick = { onUpdateParams { it.copy(offsetY = 25f) } }) { Text("Lower", color = Color.White) }
        }

        // Presets
        Spacer(Modifier.height(6.dp))
        Text("Presets", style = MaterialTheme.typography.titleMedium, color = NeonMagenta)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = presetName,
                onValueChange = { presetName = it },
                placeholder = { Text("Preset name") },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    onSavePreset(presetName)
                    presetName = ""
                },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
            ) {
                Text("Save", fontWeight = FontWeight.Bold)
            }
        }
        state.presets.forEach { preset ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(10.dp))
                    .clickable { onApplyPreset(preset) }
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(preset.name, color = Color.White, fontWeight = FontWeight.Medium)
                    Text(preset.theme.displayName, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
                if (!preset.isBuiltIn) {
                    IconButton(onClick = { onDeletePreset(preset.id) }) {
                        Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete), tint = NeonOrange)
                    }
                }
            }
        }
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    readout: String,
    enabled: Boolean = true,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = if (enabled) Color.White else TextSecondary)
            Text(readout, style = MaterialTheme.typography.labelLarge, color = if (enabled) NeonCyan else TextSecondary)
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
            )
        )
    }
}

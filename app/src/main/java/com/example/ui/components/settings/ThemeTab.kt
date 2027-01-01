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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.example.ai.AiGenerationState
import com.example.data.AIThemeConfig
import com.example.data.SAMPLE_AI_PROMPTS
import com.example.data.TMDancersConfig
import com.example.data.VisualThemeType
import com.example.data.VisualizerBarsStyle
import com.example.data.VisualizerState
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.parseHexColor

@Composable
fun ThemeTab(
    state: VisualizerState,
    aiState: AiGenerationState,
    onSelectTheme: (VisualThemeType) -> Unit,
    onUpdateTmConfig: ((TMDancersConfig) -> TMDancersConfig) -> Unit,
    onPickDancerMedia: () -> Unit,
    onDeleteUserClip: (String) -> Unit,
    onGenerateAiTheme: (String) -> Unit,
    onSelectAiTheme: (AIThemeConfig) -> Unit,
    onToggleLikeAiTheme: (String) -> Unit,
    onDeleteAiTheme: (String) -> Unit,
) {
    var aiPrompt by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Visual Theme", style = MaterialTheme.typography.titleMedium, color = Color.White)

        VisualThemeType.SWIPE_ORDER.forEach { theme ->
            val selected = state.theme == theme
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) NeonCyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                        RoundedCornerShape(14.dp)
                    )
                    .border(
                        1.dp,
                        if (selected) NeonCyan else Color.White.copy(alpha = 0.1f),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelectTheme(theme) }
                    .padding(14.dp)
                    .testTag("theme_card_${theme.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(theme.displayName, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(theme.shortDesc, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(10.dp)
                            .background(NeonCyan, CircleShape)
                    )
                }
            }
        }

        // Video Dancers configuration
        if (state.theme == VisualThemeType.VIDEO_DANCERS) {
            Spacer(Modifier.height(4.dp))
            Text("Video Dancers Settings", style = MaterialTheme.typography.titleMedium, color = NeonCyan)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(1, 2, 3).forEach { count ->
                    FilterChip(
                        selected = state.tmConfig.tileCount == count,
                        onClick = { onUpdateTmConfig { it.copy(tileCount = count) } },
                        label = { Text("$count ${if (count == 1) "Tile" else "Tiles"}") },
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
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gap Between Videos", color = Color.White)
                        Text("${state.tmConfig.tileGapDp} dp", color = NeonCyan, fontWeight = FontWeight.SemiBold)
                    }
                    androidx.compose.material3.Slider(
                        value = state.tmConfig.tileGapDp.toFloat(),
                        onValueChange = { gap -> onUpdateTmConfig { it.copy(tileGapDp = gap.toInt().coerceIn(0, 64)) } },
                        valueRange = 0f..48f,
                        colors = androidx.compose.material3.SliderDefaults.colors(
                            thumbColor = NeonCyan,
                            activeTrackColor = NeonCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.testTag("video_gap_slider")
                    )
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

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Audio Spectrum Bars", color = Color.White)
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

        // AI Visualizer Studio powered by Firebase AI Logic
        if (state.theme == VisualThemeType.AI_THEME) {
            Spacer(Modifier.height(4.dp))
            Text("AI Visualizer Studio", style = MaterialTheme.typography.titleMedium, color = NeonMagenta)
            Text(
                "Describe a club world and AI will design its geometry, neon palette, and beat reactions.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
            OutlinedTextField(
                value = aiPrompt,
                onValueChange = { aiPrompt = it },
                placeholder = { Text("e.g. Electric aurora cavern with golden mandala pulses") },
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = NeonCyan,
                    unfocusedBorderColor = Color.White.copy(alpha = 0.25f),
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                ),
                minLines = 2,
                modifier = Modifier.fillMaxWidth().testTag("ai_prompt_input")
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SAMPLE_AI_PROMPTS.take(4).forEachIndexed { idx, sample ->
                    FilterChip(
                        selected = false,
                        onClick = { aiPrompt = sample },
                        label = { Text("Idea ${idx + 1}") }
                    )
                }
            }

            Button(
                onClick = { onGenerateAiTheme(aiPrompt) },
                enabled = aiPrompt.isNotBlank() && aiState !is AiGenerationState.Loading && aiState !is AiGenerationState.Streaming,
                colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta, contentColor = Color.White),
                modifier = Modifier.fillMaxWidth().testTag("generate_ai_theme_button")
            ) {
                if (aiState is AiGenerationState.Loading || aiState is AiGenerationState.Streaming) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), color = Color.White, strokeWidth = 2.dp)
                    Spacer(Modifier.size(8.dp))
                    Text(if (aiState is AiGenerationState.Streaming) aiState.status else "Designing...")
                } else {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null)
                    Spacer(Modifier.size(8.dp))
                    Text("Generate AI Visualizer", fontWeight = FontWeight.Bold)
                }
            }

            if (aiState is AiGenerationState.Error) {
                Text(
                    text = aiState.message,
                    color = NeonOrange,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(NeonOrange.copy(alpha = 0.14f), RoundedCornerShape(10.dp))
                        .padding(10.dp)
                        .testTag("ai_error_banner")
                )
            }

            Text("Saved AI Themes", style = MaterialTheme.typography.titleMedium, color = Color.White)
            state.savedAiThemes.forEach { t ->
                val active = state.aiTheme.id == t.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (active) NeonMagenta.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectAiTheme(t) }
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                        Text(t.geometry.label, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp), modifier = Modifier.padding(top = 4.dp)) {
                            t.palette.take(5).forEach { hex ->
                                Box(modifier = Modifier.size(12.dp).background(parseHexColor(hex), CircleShape))
                            }
                        }
                    }
                    IconButton(onClick = { onToggleLikeAiTheme(t.id) }) {
                        Icon(
                            imageVector = if (t.isLiked) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = stringResource(R.string.cd_favorite),
                            tint = if (t.isLiked) NeonMagenta else Color.White.copy(alpha = 0.6f)
                        )
                    }
                    if (state.savedAiThemes.size > 1) {
                        IconButton(onClick = { onDeleteAiTheme(t.id) }) {
                            Icon(Icons.Rounded.Delete, contentDescription = stringResource(R.string.cd_delete), tint = NeonOrange)
                        }
                    }
                }
            }
        }
    }
}

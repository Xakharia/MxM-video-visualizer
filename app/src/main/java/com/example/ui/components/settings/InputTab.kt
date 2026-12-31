package com.example.ui.components.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.AudioSourceType
import com.example.data.BUILT_IN_TRACKS
import com.example.data.LyricEffect
import com.example.data.LyricFont
import com.example.data.LyricSourceType
import com.example.data.VisualizerState
import com.example.media.ExternalMediaInfo
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonLime
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.TextSecondary

@Composable
fun InputTab(
    state: VisualizerState,
    externalMedia: ExternalMediaInfo?,
    mediaAccessEnabled: Boolean,
    onOpenNotificationAccess: () -> Unit,
    onMediaPrev: () -> Unit,
    onMediaPlayPause: () -> Unit,
    onMediaNext: () -> Unit,
    onSelectSource: (AudioSourceType) -> Unit,
    onSelectBuiltInTrack: (Int) -> Unit,
    onPickAudioFile: () -> Unit,
    onToggleLyrics: (Boolean) -> Unit,
    onSelectLyricSource: (LyricSourceType) -> Unit,
    onSelectLyricEffect: (LyricEffect) -> Unit,
    onToggleLyricFont: (LyricFont) -> Unit,
    onImportLrc: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("Now Playing Media Notification", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    if (mediaAccessEnabled) NeonLime.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.05f),
                    RoundedCornerShape(14.dp)
                )
                .border(
                    1.dp,
                    if (mediaAccessEnabled) NeonLime.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.12f),
                    RoundedCornerShape(14.dp)
                )
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (mediaAccessEnabled) {
                if (externalMedia != null) {
                    Text(
                        text = externalMedia.title,
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Text(
                        text = externalMedia.artist.ifBlank { "External Media Player" },
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onMediaPrev, modifier = Modifier.testTag("media_prev_button")) {
                            Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous Track", tint = Color.White)
                        }
                        IconButton(onClick = onMediaPlayPause, modifier = Modifier.testTag("media_play_pause_button")) {
                            Icon(
                                imageVector = if (externalMedia.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = if (externalMedia.isPlaying) "Pause" else "Play",
                                tint = NeonLime
                            )
                        }
                        IconButton(onClick = onMediaNext, modifier = Modifier.testTag("media_next_button")) {
                            Icon(Icons.Rounded.SkipNext, contentDescription = "Next Track", tint = Color.White)
                        }
                    }
                } else {
                    Text(
                        text = "Media Access Active ✓",
                        color = NeonLime,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "Play music in Spotify, YouTube Music, or any player to show its song title and control playback here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            } else {
                Text(
                    text = "Read song title and control Play/Pause, Next & Previous from other music apps.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
                Button(
                    onClick = onOpenNotificationAccess,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().testTag("enable_media_access_button")
                ) {
                    Text("Enable Notification Access", fontWeight = FontWeight.Bold)
                }
            }
        }

        Spacer(Modifier.height(2.dp))
        Text("Audio Input Source", style = MaterialTheme.typography.titleMedium, color = Color.White)

        AudioSourceType.entries.forEach { source ->
            val selected = state.audioSource == source
            val icon = when (source) {
                AudioSourceType.NONE -> Icons.Rounded.AutoAwesome
                AudioSourceType.SYSTEM_AUDIO -> Icons.Rounded.VolumeUp
                AudioSourceType.MIC -> Icons.Rounded.Mic
                AudioSourceType.DEVICE -> Icons.Rounded.GraphicEq
                AudioSourceType.FILE -> Icons.Rounded.AudioFile
            }
            val desc = when (source) {
                AudioSourceType.NONE -> "Auto-generated club drops, grooves & breaks"
                AudioSourceType.SYSTEM_AUDIO -> "Monitors internal device sound directly without mic (Android 10+)"
                AudioSourceType.MIC -> "Live room microphone via AudioRecord FFT"
                AudioSourceType.DEVICE -> "Unprocessed raw capture for line-in / speakers"
                AudioSourceType.FILE -> "Play built-in club tracks or pick local audio"
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) NeonCyan.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                        RoundedCornerShape(14.dp)
                    )
                    .border(
                        1.dp,
                        if (selected) NeonCyan else Color.White.copy(alpha = 0.1f),
                        RoundedCornerShape(14.dp)
                    )
                    .clickable { onSelectSource(source) }
                    .padding(14.dp)
                    .testTag("input_source_${source.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = source.label,
                    tint = if (selected) NeonCyan else Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(source.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                    Text(desc, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                }
                if (selected) {
                    Icon(Icons.Rounded.Check, contentDescription = null, tint = NeonCyan)
                }
            }
        }

        // Built-in club tracks + file picker
        Spacer(Modifier.height(4.dp))
        Text("Club Tracks & Audio File", style = MaterialTheme.typography.titleMedium, color = Color.White)
        BUILT_IN_TRACKS.forEachIndexed { idx, track ->
            val active = state.audioSource == AudioSourceType.FILE && state.currentTrack.id == track.id
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (active) NeonMagenta.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.04f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelectBuiltInTrack(idx) }
                    .padding(12.dp)
                    .testTag("builtin_track_${track.id}"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MusicNote,
                    contentDescription = null,
                    tint = if (active) NeonMagenta else NeonCyan
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, color = Color.White, fontWeight = FontWeight.Medium)
                    Text("${track.artist} • ${track.genre} • ${track.bpm} BPM", style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                }
                if (active) Icon(Icons.Rounded.Check, contentDescription = null, tint = NeonMagenta)
            }
        }
        Button(
            onClick = onPickAudioFile,
            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().testTag("pick_audio_button")
        ) {
            Icon(Icons.Rounded.AudioFile, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Pick Local Audio File", fontWeight = FontWeight.Bold)
        }

        // Lyrics controls shown only when playing a track/file
        if (state.audioSource == AudioSourceType.FILE) {
            Spacer(Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Rounded.Subtitles, contentDescription = null, tint = NeonCyan)
                    Text("Synced Lyrics Overlay", style = MaterialTheme.typography.titleMedium, color = Color.White)
                }
                Switch(
                    checked = state.lyricsEnabled,
                    onCheckedChange = onToggleLyrics,
                    colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan),
                    modifier = Modifier.testTag("lyrics_toggle")
                )
            }

            if (state.lyricsEnabled) {
                Text("Lyric Source", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LyricSourceType.entries.forEach { src ->
                        FilterChip(
                            selected = state.lyricSourceChoice == src,
                            onClick = { onSelectLyricSource(src) },
                            label = { Text(src.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonCyan.copy(alpha = 0.25f),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
                OutlinedButton(
                    onClick = onImportLrc,
                    modifier = Modifier.fillMaxWidth().testTag("import_lrc_button")
                ) {
                    Text(
                        text = state.customLrcFileName?.let { "Loaded: $it (Replace .LRC)" } ?: "Import .LRC / .TXT Lyrics File",
                        color = NeonCyan
                    )
                }

                Text("Visual Effect", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LyricEffect.entries.forEach { fx ->
                        FilterChip(
                            selected = state.selectedLyricEffect == fx,
                            onClick = { onSelectLyricEffect(fx) },
                            label = { Text(fx.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonMagenta.copy(alpha = 0.25f),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }

                Text("Fonts (Select up to 3)", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    LyricFont.entries.forEach { font ->
                        FilterChip(
                            selected = font in state.activeFonts,
                            onClick = { onToggleLyricFont(font) },
                            label = { Text(font.displayName) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = NeonCyan.copy(alpha = 0.25f),
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }
        }
    }
}

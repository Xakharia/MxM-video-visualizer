package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AudioSourceType
import com.example.data.BeatRhythmConfig
import com.example.data.ClubTrackItem
import com.example.data.MusicFeatures
import com.example.media.ExternalMediaInfo
import com.example.ui.theme.ClubBorder
import com.example.ui.theme.ClubCardGlass
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonLime
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.OrbitronFontFamily
import com.example.ui.theme.TextSecondary

@Composable
fun NowPlayingOverlay(
    visible: Boolean,
    audioSource: AudioSourceType,
    track: ClubTrackItem,
    externalMedia: ExternalMediaInfo? = null,
    features: MusicFeatures,
    topOffset: Dp = 0.dp,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
            .statusBarsPadding()
            .padding(top = topOffset)
            .padding(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = ClubCardGlass,
            modifier = Modifier
                .border(1.dp, ClubBorder, RoundedCornerShape(14.dp))
                .testTag("now_playing_hud")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)
            ) {
                val srcIcon = when (audioSource) {
                    AudioSourceType.SYSTEM_AUDIO -> Icons.Rounded.VolumeUp
                    AudioSourceType.MIC, AudioSourceType.DEVICE -> Icons.Rounded.Mic
                    AudioSourceType.FILE -> Icons.Rounded.MusicNote
                    AudioSourceType.NONE -> Icons.Rounded.AutoAwesome
                }
                Icon(
                    imageVector = srcIcon,
                    contentDescription = audioSource.label,
                    tint = NeonCyan,
                    modifier = Modifier.size(20.dp)
                )
                val showExternal = audioSource != AudioSourceType.FILE && externalMedia != null
                Column {
                    Text(
                        text = when {
                            audioSource == AudioSourceType.FILE -> track.title
                            showExternal -> externalMedia!!.title
                            audioSource == AudioSourceType.SYSTEM_AUDIO -> if (features.isAutoFallback) "Device Sound Silent (Auto)" else "Device Sound (No Mic)"
                            audioSource == AudioSourceType.MIC -> if (features.isAutoFallback) "Mic Silent (Auto Synth)" else "Live Microphone"
                            audioSource == AudioSourceType.DEVICE -> if (features.isAutoFallback) "Input Silent (Auto Synth)" else "Raw Audio Input"
                            else -> "Autonomous Club Synth"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        maxLines = 1
                    )
                    Text(
                        text = when {
                            audioSource == AudioSourceType.FILE -> "${track.artist} • ${features.bpm} BPM"
                            showExternal -> buildString {
                                if (externalMedia!!.artist.isNotBlank()) append("${externalMedia.artist} • ")
                                append("${features.bpm} BPM")
                            }
                            else -> "${features.bpm} BPM • ${audioSource.label}"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = TextSecondary,
                        maxLines = 1
                    )
                }
                // Mini 3-bar reactive level meter
                Row(
                    horizontalArrangement = Arrangement.spacedBy(3.dp),
                    verticalAlignment = Alignment.Bottom,
                    modifier = Modifier.height(18.dp)
                ) {
                    listOf(features.bass, features.mid, features.high).forEachIndexed { idx, lvl ->
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight((0.2f + lvl * 0.8f).coerceIn(0.2f, 1f))
                                .background(
                                    if (idx == 0) NeonCyan else if (idx == 1) NeonMagenta else NeonLime,
                                    RoundedCornerShape(2.dp)
                                )
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun BpmCounterHud(
    visible: Boolean,
    config: BeatRhythmConfig,
    features: MusicFeatures,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible && config.showBpmHud,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
            .statusBarsPadding()
            .padding(top = 14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ClubCardGlass,
            modifier = Modifier
                .border(1.dp, accentColor.copy(alpha = 0.45f), RoundedCornerShape(18.dp))
                .clickable(onClick = onClick)
                .testTag("bpm_counter_hud")
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp + (features.beatPulse * 4f).dp)
                        .clip(CircleShape)
                        .background(accentColor.copy(alpha = 0.65f + features.beatPulse * 0.35f))
                )
                Text(
                    text = "${features.bpm}",
                    fontFamily = OrbitronFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 18.sp,
                    color = Color.White
                )
                Column {
                    Text(
                        text = "BPM • ${config.cadence.shortLabel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor
                    )
                    // 4-step beat sequencer dots
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        val activeStep = features.beatCount % 4
                        repeat(4) { step ->
                            Box(
                                modifier = Modifier
                                    .size(5.dp)
                                    .clip(CircleShape)
                                    .background(if (step == activeStep) accentColor else Color.White.copy(alpha = 0.2f))
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TransportBar(
    visible: Boolean,
    audioSource: AudioSourceType,
    isPlaying: Boolean,
    positionSec: Float,
    durationSec: Float,
    onPrev: () -> Unit,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Float) -> Unit,
    onOpenInput: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 14.dp)
            .widthIn(max = 560.dp)
            .fillMaxWidth()
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ClubCardGlass,
            modifier = Modifier
                .border(1.dp, ClubBorder, RoundedCornerShape(22.dp))
                .testTag("transport_bar")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                if (audioSource == AudioSourceType.FILE) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = formatTime(positionSec),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                        Slider(
                            value = positionSec.coerceIn(0f, durationSec.coerceAtLeast(1f)),
                            onValueChange = onSeek,
                            valueRange = 0f..durationSec.coerceAtLeast(1f),
                            colors = SliderDefaults.colors(
                                thumbColor = NeonCyan,
                                activeTrackColor = NeonCyan,
                                inactiveTrackColor = Color.White.copy(alpha = 0.2f)
                            ),
                            modifier = Modifier.weight(1f).testTag("track_scrubber")
                        )
                        Text(
                            text = formatTime(durationSec),
                            style = MaterialTheme.typography.labelSmall,
                            color = TextSecondary
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Input source quick chip
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = NeonCyan.copy(alpha = 0.14f),
                        modifier = Modifier
                            .clickable(onClick = onOpenInput)
                            .padding(2.dp)
                            .testTag("source_chip")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.GraphicEq,
                                contentDescription = "Audio Input Source",
                                tint = NeonCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = audioSource.label,
                                style = MaterialTheme.typography.labelLarge,
                                color = NeonCyan,
                                maxLines = 1
                            )
                        }
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        IconButton(
                            onClick = onPrev,
                            modifier = Modifier.testTag("prev_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipPrevious,
                                contentDescription = stringResource(R.string.cd_previous_track),
                                tint = Color.White
                            )
                        }
                        Surface(
                            shape = CircleShape,
                            color = NeonCyan
                        ) {
                            IconButton(
                                onClick = onTogglePlay,
                                modifier = Modifier.testTag("play_pause_button")
                            ) {
                                Icon(
                                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (isPlaying) stringResource(R.string.cd_pause) else stringResource(R.string.cd_play),
                                    tint = Color.Black
                                )
                            }
                        }
                        IconButton(
                            onClick = onNext,
                            modifier = Modifier.testTag("next_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.SkipNext,
                                contentDescription = stringResource(R.string.cd_next_track),
                                tint = Color.White
                            )
                        }
                    }

                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = stringResource(R.string.cd_settings),
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun VolumeHudIndicator(
    visible: Boolean,
    volume: Float,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(),
        exit = fadeOut(),
        modifier = modifier.padding(start = 24.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ClubCardGlass,
            modifier = Modifier.border(1.dp, ClubBorder, RoundedCornerShape(18.dp))
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.VolumeUp,
                    contentDescription = "Volume",
                    tint = NeonCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .width(6.dp)
                        .height(110.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color.White.copy(alpha = 0.2f)),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(volume.coerceIn(0f, 1f))
                            .background(NeonCyan, RoundedCornerShape(3.dp))
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "${(volume * 100).toInt()}%",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun TvFpsBadge(
    fps: Int,
    targetLabel: String,
    modifier: Modifier = Modifier,
) {
    val accent = when {
        fps >= 50 -> NeonLime
        fps >= 25 -> NeonCyan
        else -> NeonOrange
    }
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = ClubCardGlass,
        modifier = modifier
            .statusBarsPadding()
            .padding(start = 14.dp, top = 14.dp)
            .border(1.dp, accent.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
            .testTag("tv_fps_badge")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = "${fps} FPS",
                fontFamily = OrbitronFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color.White
            )
            Text(
                text = targetLabel,
                style = MaterialTheme.typography.labelSmall,
                color = accent
            )
        }
    }
}

private fun formatTime(sec: Float): String {
    val total = sec.toInt().coerceAtLeast(0)
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

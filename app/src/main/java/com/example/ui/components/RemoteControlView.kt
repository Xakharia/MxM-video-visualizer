package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.VisualThemeType
import com.example.remote.DiscoveredTvDevice
import com.example.ui.theme.ClubVoid
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonLime
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlView(
    url: String,
    statusText: String,
    errorMessage: String?,
    discoveredTvs: List<DiscoveredTvDevice>,
    autoConnectedTv: DiscoveredTvDevice?,
    remoteConnected: Boolean,
    onUrlChanged: (String) -> Unit,
    onConnectManual: () -> Unit,
    onSelectTv: (DiscoveredTvDevice) -> Unit,
    onRescanWifi: () -> Unit,
    onSendCommand: (String, Map<String, Any>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var remoteVolume by remember { mutableFloatStateOf(0.8f) }
    var showManualAddress by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ClubVoid)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier.testTag("remote_back_button")
                ) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    text = "Phone Remote",
                    style = MaterialTheme.typography.headlineMedium,
                    color = NeonCyan
                )
            }
            IconButton(
                onClick = onRescanWifi,
                modifier = Modifier.testTag("remote_rescan_button")
            ) {
                Icon(Icons.Rounded.Refresh, contentDescription = "Rescan Wi-Fi", tint = NeonCyan)
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
                .border(
                    1.dp,
                    if (remoteConnected) NeonLime.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.1f),
                    RoundedCornerShape(16.dp)
                )
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (remoteConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = if (remoteConnected) NeonLime else NeonCyan
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.titleMedium,
                        color = if (remoteConnected) NeonLime else NeonCyan,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "Connects automatically on the same Wi-Fi — no code or confirmation needed.",
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }

            if (discoveredTvs.isNotEmpty()) {
                discoveredTvs.forEach { tv ->
                    val selected = autoConnectedTv?.id == tv.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (selected) NeonLime.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.04f),
                                RoundedCornerShape(12.dp)
                            )
                            .border(
                                1.dp,
                                if (selected) NeonLime else Color.White.copy(alpha = 0.12f),
                                RoundedCornerShape(12.dp)
                            )
                            .clickable { onSelectTv(tv) }
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Tv,
                                contentDescription = null,
                                tint = if (selected) NeonLime else Color.White
                            )
                            Column {
                                Text(tv.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                                Text(tv.baseUrl, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                            }
                        }
                        Text(
                            text = if (selected) "Active" else "Switch",
                            color = if (selected) NeonLime else NeonCyan,
                            fontWeight = FontWeight.Bold,
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            if (errorMessage != null) {
                Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = NeonOrange)
            }
        }

        Text("Playback", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(
                onClick = { onSendCommand("prev_track", emptyMap()) },
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White)
            }
            Button(
                onClick = { onSendCommand("toggle_play", emptyMap()) },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                modifier = Modifier.weight(1.4f).height(48.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play or Pause")
                Spacer(Modifier.size(4.dp))
                Text("Play/Pause", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = { onSendCommand("next_track", emptyMap()) },
                modifier = Modifier.weight(1f).height(48.dp)
            ) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", tint = Color.White)
            }
        }

        Text("Volume: ${(remoteVolume * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Slider(
            value = remoteVolume,
            onValueChange = {
                remoteVolume = it
                onSendCommand("set_volume", mapOf("volume" to it.toDouble()))
            },
            colors = SliderDefaults.colors(thumbColor = NeonCyan, activeTrackColor = NeonCyan)
        )

        Text("Stage Controls", style = MaterialTheme.typography.titleMedium, color = Color.White)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = false,
                onClick = { onSendCommand("toggle_bars", emptyMap()) },
                label = { Text("Toggle Bars") }
            )
            FilterChip(
                selected = false,
                onClick = { onSendCommand("toggle_lightning", emptyMap()) },
                label = { Text("Toggle Beat Lightning") }
            )
            FilterChip(
                selected = false,
                onClick = { onSendCommand("toggle_smoke", emptyMap()) },
                label = { Text("Toggle Smoke") }
            )
        }

        Button(
            onClick = { onSendCommand("toggle_strobe", emptyMap()) },
            colors = ButtonDefaults.buttonColors(containerColor = NeonMagenta, contentColor = Color.White),
            modifier = Modifier.fillMaxWidth().height(52.dp)
        ) {
            Icon(Icons.Rounded.FlashOn, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Toggle Strobe Lights", fontWeight = FontWeight.Bold)
        }

        TextButton(
            onClick = { showManualAddress = !showManualAddress },
            modifier = Modifier.testTag("toggle_manual_url_button")
        ) {
            Text(
                text = if (showManualAddress) "Hide manual TV address" else "Enter TV address manually (optional)",
                color = TextSecondary
            )
        }

        if (showManualAddress) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(14.dp))
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = url,
                    onValueChange = onUrlChanged,
                    label = { Text("TV Address (e.g. http://192.168.1.25:8765)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("remote_url_input")
                )
                Button(
                    onClick = onConnectManual,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().testTag("remote_connect_button")
                ) {
                    Text("Connect", fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

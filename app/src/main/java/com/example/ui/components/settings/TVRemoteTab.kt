package com.example.ui.components.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import com.example.data.DrawingEngine
import com.example.data.TvPerformanceProfile
import com.example.data.VideoDecoderMode
import com.example.data.VisualizerState
import com.example.remote.DiscoveredTvDevice
import com.example.remote.RemoteServerStatus
import com.example.ui.components.QrCodeView
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonLime
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary

@Composable
fun TVRemoteTab(
    state: VisualizerState,
    serverStatus: RemoteServerStatus,
    remoteConnected: Boolean,
    connectedClientName: String?,
    discoveredTvs: List<DiscoveredTvDevice>,
    autoConnectedTv: DiscoveredTvDevice?,
    onSelectTvProfile: (TvPerformanceProfile) -> Unit,
    onUpdateParams: ((VisualizerState) -> VisualizerState) -> Unit,
    onToggleServer: () -> Unit,
    onRescanWifi: () -> Unit,
    onSelectDiscoveredTv: (DiscoveredTvDevice) -> Unit,
    onOpenTvWizard: () -> Unit,
    onOpenPhoneRemoteMode: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        Text("TV Performance Profile", style = MaterialTheme.typography.titleMedium, color = Color.White)
        TvPerformanceProfile.entries.forEach { prof ->
            val selected = state.tvProfile == prof
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) NeonCyan.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                        RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (selected) NeonCyan else Color.White.copy(alpha = 0.1f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onSelectTvProfile(prof) }
                    .padding(12.dp)
            ) {
                Text(prof.label, color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(prof.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
            }
        }

        // Master Visualizers toggle for TV performance
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
                Text("Audio Visualizers", color = Color.White, fontWeight = FontWeight.SemiBold)
                Text(
                    text = if (state.visualizersEnabled) "Bars, shaders & effects active" else "Off for fastest TV video playback",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary
                )
            }
            Switch(
                checked = state.visualizersEnabled,
                onCheckedChange = { enabled -> onUpdateParams { it.copy(visualizersEnabled = enabled) } },
                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonLime),
                modifier = Modifier.testTag("tv_visualizers_toggle")
            )
        }

        Spacer(Modifier.height(2.dp))
        Text("Drawing Engine (Compare Live FPS)", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Text(
            text = "Switch engines while watching the FPS corner badge to find the fastest renderer on your TV. OpenGL ES 2.0 and ES 3.0 are native Android shaders modeled after Godot 3.6 GLES2 and Godot 4 pipelines.",
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        DrawingEngine.entries.forEach { engine ->
            val selected = state.drawingEngine == engine
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) NeonLime.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                        RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (selected) NeonLime else Color.White.copy(alpha = 0.1f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onUpdateParams { it.copy(drawingEngine = engine) } }
                    .padding(12.dp)
                    .testTag("drawing_engine_${engine.id}")
            ) {
                Text(engine.label, color = if (selected) NeonLime else Color.White, fontWeight = FontWeight.SemiBold)
                Text(engine.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }

        Spacer(Modifier.height(2.dp))
        Text("Video Hardware Processor", style = MaterialTheme.typography.titleMedium, color = Color.White)
        VideoDecoderMode.entries.forEach { mode ->
            val selected = state.videoDecoderMode == mode
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (selected) NeonCyan.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                        RoundedCornerShape(12.dp)
                    )
                    .border(
                        1.dp,
                        if (selected) NeonCyan else Color.White.copy(alpha = 0.1f),
                        RoundedCornerShape(12.dp)
                    )
                    .clickable { onUpdateParams { it.copy(videoDecoderMode = mode) } }
                    .padding(12.dp)
                    .testTag("video_decoder_${mode.id}")
            ) {
                Text(mode.label, color = if (selected) NeonCyan else Color.White, fontWeight = FontWeight.SemiBold)
                Text(mode.description, style = MaterialTheme.typography.bodySmall, color = TextSecondary)
            }
        }

        Spacer(Modifier.height(4.dp))
        Text("Automatic Wi-Fi Connection", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(
                    imageVector = if (remoteConnected) Icons.Rounded.CheckCircle else Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = if (remoteConnected || serverStatus.running) NeonLime else Color.White.copy(alpha = 0.6f)
                )
                Column {
                    Text(
                        text = when {
                            autoConnectedTv != null -> "Connected to ${autoConnectedTv.name}"
                            serverStatus.running -> (serverStatus.baseUrl ?: "TV Server Ready")
                            else -> "Ready for Same Wi-Fi"
                        },
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when {
                            serverStatus.error != null -> serverStatus.error
                            autoConnectedTv != null -> "Auto-connected • no code required"
                            remoteConnected && !connectedClientName.isNullOrBlank() -> "Auto-connected to $connectedClientName"
                            remoteConnected -> "Phone auto-connected ✓"
                            serverStatus.running -> "Phones on same Wi-Fi connect automatically"
                            else -> "Start server or open Phone Remote Mode"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = if (serverStatus.error != null) NeonOrange else TextSecondary
                    )
                }
            }
            Button(
                onClick = onToggleServer,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (serverStatus.running) NeonOrange else NeonCyan,
                    contentColor = Color.Black
                ),
                modifier = Modifier.testTag("toggle_wifi_server_button")
            ) {
                Text(if (serverStatus.running) "Stop" else "Host", fontWeight = FontWeight.Bold)
            }
        }

        if (discoveredTvs.isNotEmpty() || autoConnectedTv != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("TVs on This Wi-Fi", style = MaterialTheme.typography.titleMedium, color = Color.White)
                IconButton(
                    onClick = onRescanWifi,
                    modifier = Modifier.testTag("rescan_wifi_button")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan Wi-Fi", tint = NeonCyan)
                }
            }
            discoveredTvs.forEach { tv ->
                val isSelected = autoConnectedTv?.id == tv.id
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isSelected) NeonLime.copy(alpha = 0.14f) else Color.White.copy(alpha = 0.05f),
                            RoundedCornerShape(12.dp)
                        )
                        .border(
                            1.dp,
                            if (isSelected) NeonLime else Color.White.copy(alpha = 0.1f),
                            RoundedCornerShape(12.dp)
                        )
                        .clickable { onSelectDiscoveredTv(tv) }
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
                            tint = if (isSelected) NeonLime else NeonCyan
                        )
                        Column {
                            Text(tv.name, color = Color.White, fontWeight = FontWeight.SemiBold)
                            Text(tv.baseUrl, style = MaterialTheme.typography.labelSmall, color = TextSecondary)
                        }
                    }
                    Text(
                        text = if (isSelected) "Connected" else "Connect",
                        color = if (isSelected) NeonLime else NeonCyan,
                        fontWeight = FontWeight.Bold,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        if (serverStatus.running && !serverStatus.baseUrl.isNullOrBlank()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(16.dp))
                    .padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                QrCodeView(data = serverStatus.baseUrl, modifier = Modifier.size(164.dp))
                Spacer(Modifier.height(10.dp))
                Text(
                    text = "No Code Required",
                    style = MaterialTheme.typography.titleMedium,
                    color = NeonLime,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Phones with this app connect automatically on the same Wi-Fi, or scan to open the web remote.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
            }
        }

        OutlinedButton(
            onClick = onOpenTvWizard,
            modifier = Modifier.fillMaxWidth().testTag("open_tv_wizard_button")
        ) {
            Icon(Icons.Rounded.Tv, contentDescription = null, tint = NeonCyan)
            Spacer(Modifier.size(8.dp))
            Text("Launch TV Setup Wizard", color = Color.White)
        }
        Button(
            onClick = onOpenPhoneRemoteMode,
            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan.copy(alpha = 0.2f), contentColor = NeonCyan),
            modifier = Modifier.fillMaxWidth().testTag("open_phone_remote_button")
        ) {
            Icon(Icons.Rounded.PhoneAndroid, contentDescription = null)
            Spacer(Modifier.size(8.dp))
            Text("Open Phone Remote Controller")
        }
    }
}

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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.TvPerformanceProfile
import com.example.data.VisualizerState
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
    onSelectTvProfile: (TvPerformanceProfile) -> Unit,
    onToggleServer: () -> Unit,
    onRegeneratePin: () -> Unit,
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

        Spacer(Modifier.height(4.dp))
        Text("Local Wi-Fi Remote Server", style = MaterialTheme.typography.titleMedium, color = Color.White)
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
                    imageVector = Icons.Rounded.Wifi,
                    contentDescription = null,
                    tint = if (serverStatus.running) NeonLime else Color.White.copy(alpha = 0.6f)
                )
                Column {
                    Text(
                        text = if (serverStatus.running) (serverStatus.baseUrl ?: "Running") else "Server Stopped",
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = when {
                            serverStatus.error != null -> serverStatus.error
                            remoteConnected -> "Phone connected ✓"
                            serverStatus.running -> "Scan QR on same Wi-Fi"
                            else -> "Start to pair phones"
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
                Text(if (serverStatus.running) "Stop" else "Start", fontWeight = FontWeight.Bold)
            }
        }

        // QR Code & 6-digit PIN
        val qrData = if (!serverStatus.baseUrl.isNullOrBlank()) {
            "${serverStatus.baseUrl}/?code=${state.tvPairCode}"
        } else {
            "clubviz://pair?code=${state.tvPairCode}"
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.04f), RoundedCornerShape(16.dp))
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            QrCodeView(data = qrData, modifier = Modifier.size(164.dp))
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "PIN: ${state.tvPairCode}",
                    style = MaterialTheme.typography.headlineMedium,
                    color = NeonCyan
                )
                IconButton(onClick = onRegeneratePin) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Regenerate PIN", tint = Color.White)
                }
            }
            Text(
                text = "Open the URL in any phone browser on the same Wi-Fi or use Phone Remote Mode.",
                style = MaterialTheme.typography.bodyMedium,
                color = TextSecondary
            )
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

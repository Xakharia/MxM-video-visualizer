package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.example.R
import com.example.data.TvPerformanceProfile
import com.example.remote.QrCodeGenerator
import com.example.ui.theme.ClubSurface
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary

@Composable
fun StrobeSafetyModal(
    onEnableFull: () -> Unit,
    onEnableReduced: () -> Unit,
    onDismiss: () -> Unit,
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = ClubSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonOrange.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                .testTag("strobe_safety_modal")
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = "Warning",
                        tint = NeonOrange
                    )
                    Text(
                        text = stringResource(R.string.strobe_warning_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.strobe_warning_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Spacer(Modifier.height(18.dp))
                Button(
                    onClick = onEnableReduced,
                    colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                    modifier = Modifier.fillMaxWidth().testTag("strobe_safe_button")
                ) {
                    Text(stringResource(R.string.strobe_enable_safe), fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onEnableFull,
                    modifier = Modifier.fillMaxWidth().testTag("strobe_full_button")
                ) {
                    Text(stringResource(R.string.strobe_enable_anyway), color = Color.White)
                }
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text(stringResource(R.string.cancel), color = TextSecondary)
                }
            }
        }
    }
}

@Composable
fun TVStartupWizard(
    currentProfile: TvPerformanceProfile,
    visualizersEnabled: Boolean,
    serverUrl: String?,
    remoteConnected: Boolean,
    connectedClientName: String?,
    onSelectProfile: (TvPerformanceProfile) -> Unit,
    onToggleVisualizers: (Boolean) -> Unit,
    onStartServer: () -> Unit,
    onDismiss: () -> Unit,
) {
    var step by remember { mutableIntStateOf(0) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ClubSurface,
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, NeonCyan.copy(alpha = 0.4f), RoundedCornerShape(24.dp))
                .testTag("tv_startup_wizard")
        ) {
            Column(modifier = Modifier.padding(20.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(Icons.Rounded.Tv, contentDescription = null, tint = NeonCyan)
                    Text(
                        text = if (step == 0) "TV Performance Profile" else "Auto Wi-Fi Remote Ready",
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                }
                Spacer(Modifier.height(14.dp))

                if (step == 0) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        TvPerformanceProfile.entries.forEach { prof ->
                            val selected = prof == currentProfile
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (selected) NeonCyan.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.05f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .border(
                                        1.dp,
                                        if (selected) NeonCyan else Color.White.copy(alpha = 0.12f),
                                        RoundedCornerShape(14.dp)
                                    )
                                    .clickable { onSelectProfile(prof) }
                                    .padding(14.dp)
                            ) {
                                Text(prof.label, color = Color.White, fontWeight = FontWeight.Bold)
                                Text(prof.description, style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                            }
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
                                .padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text("Audio Visualizers", color = Color.White, fontWeight = FontWeight.Bold)
                                Text("Turn off for smoothest 2-video playback", style = MaterialTheme.typography.bodySmall, color = TextSecondary)
                            }
                            Switch(
                                checked = visualizersEnabled,
                                onCheckedChange = onToggleVisualizers,
                                colors = SwitchDefaults.colors(checkedThumbColor = Color.Black, checkedTrackColor = NeonCyan)
                            )
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = { onStartServer(); step = 1 },
                        colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Next: Wi-Fi Remote", fontWeight = FontWeight.Bold)
                    }
                } else {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (!serverUrl.isNullOrBlank()) {
                            QrCodeView(data = serverUrl, modifier = Modifier.size(168.dp))
                            Spacer(Modifier.height(10.dp))
                        }
                        Text(
                            text = when {
                                remoteConnected && !connectedClientName.isNullOrBlank() -> "Connected to $connectedClientName ✓"
                                remoteConnected -> "Phone Connected Automatically ✓"
                                else -> "No Code or Confirmation Needed"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = NeonCyan,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = serverUrl ?: "Starting Wi-Fi remote server...",
                            style = MaterialTheme.typography.bodyMedium,
                            color = Color.White
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Open this app on your phone on the same Wi-Fi to connect automatically, or scan to control from a browser.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = { step = 0 }) {
                            Text("Back", color = TextSecondary)
                        }
                        Button(
                            onClick = onDismiss,
                            colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black)
                        ) {
                            Text("Start Visualizer", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun QrCodeView(data: String, modifier: Modifier = Modifier) {
    val matrix = remember(data) { QrCodeGenerator.generateMatrix(data) }
    val size = matrix.size
    Box(
        modifier = modifier
            .background(Color.White, RoundedCornerShape(12.dp))
            .padding(10.dp)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            val cell = this.size.minDimension / size
            for (r in 0 until size) {
                for (c in 0 until size) {
                    if (matrix[r][c]) {
                        drawRect(
                            color = Color.Black,
                            topLeft = Offset(c * cell, r * cell),
                            size = Size(cell + 0.5f, cell + 0.5f)
                        )
                    }
                }
            }
        }
    }
}

package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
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
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.VisualThemeType
import com.example.ui.theme.ClubVoid
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.NeonMagenta
import com.example.ui.theme.NeonOrange
import com.example.ui.theme.TextSecondary

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemoteControlView(
    url: String,
    pin: String,
    statusText: String,
    errorMessage: String?,
    onFieldsChanged: (String, String) -> Unit,
    onConnect: () -> Unit,
    onSendCommand: (String, Map<String, Any>) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    var remoteVolume by remember { mutableFloatStateOf(0.8f) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(ClubVoid)
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("remote_back_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }
            Text(
                text = "Phone Remote Control",
                style = MaterialTheme.typography.headlineMedium,
                color = NeonCyan
            )
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedTextField(
                value = url,
                onValueChange = { onFieldsChanged(it, pin) },
                label = { Text("TV Address (e.g. http://192.168.1.25:8765)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("remote_url_input")
            )
            OutlinedTextField(
                value = pin,
                onValueChange = { onFieldsChanged(url, it) },
                label = { Text("6-Digit PIN") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("remote_pin_input")
            )
            Button(
                onClick = onConnect,
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth().testTag("remote_connect_button")
            ) {
                Text("Connect to TV", fontWeight = FontWeight.Bold)
            }
            Text(statusText, style = MaterialTheme.typography.bodyMedium, color = NeonCyan)
            if (errorMessage != null) {
                Text(errorMessage, style = MaterialTheme.typography.bodyMedium, color = NeonOrange)
            }
        }

        Text("Playback", style = MaterialTheme.typography.titleMedium, color = Color.White)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            OutlinedButton(onClick = { onSendCommand("prev_track", emptyMap()) }, modifier = Modifier.weight(1f)) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", tint = Color.White)
            }
            Button(
                onClick = { onSendCommand("toggle_play", emptyMap()) },
                colors = ButtonDefaults.buttonColors(containerColor = NeonCyan, contentColor = Color.Black),
                modifier = Modifier.weight(1.4f)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = "Play or Pause")
                Spacer(Modifier.size(4.dp))
                Text("Play/Pause", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(onClick = { onSendCommand("next_track", emptyMap()) }, modifier = Modifier.weight(1f)) {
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

        Text("Themes", style = MaterialTheme.typography.titleMedium, color = Color.White)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            VisualThemeType.SWIPE_ORDER.forEach { t ->
                FilterChip(
                    selected = false,
                    onClick = { onSendCommand("set_theme", mapOf("theme" to t.id)) },
                    label = { Text(t.displayName) }
                )
            }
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

        Text(
            text = "Ensure both devices are connected to the same local Wi-Fi network.",
            style = MaterialTheme.typography.bodyMedium,
            color = TextSecondary
        )
    }
}

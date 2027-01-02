package com.example.ui.components.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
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
import com.example.data.AudioSourceType
import com.example.data.BeatRhythmConfig
import com.example.data.LyricEffect
import com.example.data.LyricFont
import com.example.data.LyricSourceType
import com.example.data.Preset
import com.example.data.TMDancersConfig
import com.example.data.TvPerformanceProfile
import com.example.data.VisualThemeType
import com.example.data.VisualizerState
import com.example.media.ExternalMediaInfo
import com.example.remote.DiscoveredTvDevice
import com.example.remote.RemoteServerStatus
import com.example.ui.theme.ClubBorder
import com.example.ui.theme.ClubSurface
import com.example.ui.theme.NeonCyan
import com.example.ui.theme.TextSecondary

enum class SettingsTabType(val label: String) {
    INPUT("1. Input"),
    THEME("2. Theme"),
    VISUALIZER("3. Visualizer"),
    TV_REMOTE("4. TV Remote"),
}

@Composable
fun UnifiedSettingsModal(
    selectedTab: SettingsTabType,
    onSelectTab: (SettingsTabType) -> Unit,
    state: VisualizerState,
    aiState: AiGenerationState,
    serverStatus: RemoteServerStatus,
    remoteConnected: Boolean,
    connectedClientName: String?,
    discoveredTvs: List<DiscoveredTvDevice>,
    autoConnectedTv: DiscoveredTvDevice?,
    maxDisplayFps: Int = 60,
    externalMedia: ExternalMediaInfo? = null,
    mediaAccessEnabled: Boolean = false,
    onOpenNotificationAccess: () -> Unit = {},
    onMediaPrev: () -> Unit = {},
    onMediaPlayPause: () -> Unit = {},
    onMediaNext: () -> Unit = {},
    onClose: () -> Unit,
    onSelectAudioSource: (AudioSourceType) -> Unit,
    onSelectBuiltInTrack: (Int) -> Unit,
    onPickAudioFile: () -> Unit,
    onToggleLyrics: (Boolean) -> Unit,
    onSelectLyricSource: (LyricSourceType) -> Unit,
    onSelectLyricEffect: (LyricEffect) -> Unit,
    onToggleLyricFont: (LyricFont) -> Unit,
    onImportLrc: () -> Unit,
    onSelectTheme: (VisualThemeType) -> Unit,
    onUpdateTmConfig: ((TMDancersConfig) -> TMDancersConfig) -> Unit,
    onPickDancerMedia: () -> Unit,
    onDeleteUserClip: (String) -> Unit,
    onGenerateAiTheme: (String) -> Unit,
    onSelectAiTheme: (AIThemeConfig) -> Unit,
    onToggleLikeAiTheme: (String) -> Unit,
    onDeleteAiTheme: (String) -> Unit,
    onUpdateParams: ((VisualizerState) -> VisualizerState) -> Unit,
    onSetStrobeEnabled: (Boolean) -> Unit,
    onUpdateBeatRhythm: ((BeatRhythmConfig) -> BeatRhythmConfig) -> Unit,
    onApplyPreset: (Preset) -> Unit,
    onSavePreset: (String) -> Unit,
    onDeletePreset: (String) -> Unit,
    onSelectTvProfile: (TvPerformanceProfile) -> Unit,
    onToggleServer: () -> Unit,
    onRescanWifi: () -> Unit,
    onSelectDiscoveredTv: (DiscoveredTvDevice) -> Unit,
    onOpenTvWizard: () -> Unit,
    onOpenPhoneRemoteMode: () -> Unit,
) {
    BackHandler(onBack = onClose)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.72f))
            .safeDrawingPadding()
            .padding(12.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = ClubSurface.copy(alpha = 0.96f),
            modifier = Modifier
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .border(1.dp, ClubBorder, RoundedCornerShape(24.dp))
                .testTag("unified_settings_modal")
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Club Visualizer Settings",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier.testTag("close_settings_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.cd_close),
                            tint = Color.White
                        )
                    }
                }

                ScrollableTabRow(
                    selectedTabIndex = selectedTab.ordinal,
                    containerColor = Color.Transparent,
                    contentColor = NeonCyan,
                    edgePadding = 12.dp,
                    indicator = { positions ->
                        if (selectedTab.ordinal in positions.indices) {
                            TabRowDefaults.SecondaryIndicator(
                                modifier = Modifier.tabIndicatorOffset(positions[selectedTab.ordinal]),
                                color = NeonCyan
                            )
                        }
                    }
                ) {
                    SettingsTabType.entries.forEach { tab ->
                        Tab(
                            selected = selectedTab == tab,
                            onClick = { onSelectTab(tab) },
                            text = {
                                Text(
                                    text = tab.label,
                                    fontWeight = if (selectedTab == tab) FontWeight.Bold else FontWeight.Medium,
                                    color = if (selectedTab == tab) NeonCyan else TextSecondary
                                )
                            },
                            modifier = Modifier.testTag("settings_tab_${tab.name.lowercase()}")
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp)
                ) {
                    when (selectedTab) {
                        SettingsTabType.INPUT -> InputTab(
                            state = state,
                            externalMedia = externalMedia,
                            mediaAccessEnabled = mediaAccessEnabled,
                            onOpenNotificationAccess = onOpenNotificationAccess,
                            onMediaPrev = onMediaPrev,
                            onMediaPlayPause = onMediaPlayPause,
                            onMediaNext = onMediaNext,
                            onSelectSource = onSelectAudioSource,
                            onSelectBuiltInTrack = onSelectBuiltInTrack,
                            onPickAudioFile = onPickAudioFile,
                            onToggleLyrics = onToggleLyrics,
                            onSelectLyricSource = onSelectLyricSource,
                            onSelectLyricEffect = onSelectLyricEffect,
                            onToggleLyricFont = onToggleLyricFont,
                            onImportLrc = onImportLrc,
                        )
                        SettingsTabType.THEME -> ThemeTab(
                            state = state,
                            aiState = aiState,
                            onSelectTheme = onSelectTheme,
                            onUpdateTmConfig = onUpdateTmConfig,
                            onUpdateParams = onUpdateParams,
                            onPickDancerMedia = onPickDancerMedia,
                            onDeleteUserClip = onDeleteUserClip,
                            onGenerateAiTheme = onGenerateAiTheme,
                            onSelectAiTheme = onSelectAiTheme,
                            onToggleLikeAiTheme = onToggleLikeAiTheme,
                            onDeleteAiTheme = onDeleteAiTheme,
                        )
                        SettingsTabType.VISUALIZER -> VisualizerSettingsTab(
                            state = state,
                            maxDisplayFps = maxDisplayFps,
                            onUpdateParams = onUpdateParams,
                            onSetStrobeEnabled = onSetStrobeEnabled,
                            onUpdateBeatRhythm = onUpdateBeatRhythm,
                            onApplyPreset = onApplyPreset,
                            onSavePreset = onSavePreset,
                            onDeletePreset = onDeletePreset,
                        )
                        SettingsTabType.TV_REMOTE -> TVRemoteTab(
                            state = state,
                            serverStatus = serverStatus,
                            remoteConnected = remoteConnected,
                            connectedClientName = connectedClientName,
                            discoveredTvs = discoveredTvs,
                            autoConnectedTv = autoConnectedTv,
                            onSelectTvProfile = onSelectTvProfile,
                            onUpdateParams = onUpdateParams,
                            onToggleServer = onToggleServer,
                            onRescanWifi = onRescanWifi,
                            onSelectDiscoveredTv = onSelectDiscoveredTv,
                            onOpenTvWizard = onOpenTvWizard,
                            onOpenPhoneRemoteMode = onOpenPhoneRemoteMode,
                        )
                    }
                }
            }
        }
    }
}

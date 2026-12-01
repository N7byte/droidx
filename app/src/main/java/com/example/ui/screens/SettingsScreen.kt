package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.HelpOutline
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.HighQuality
import androidx.compose.material.icons.rounded.NetworkCheck
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.FrameRateOption
import com.example.data.ResolutionPreset
import com.example.data.VideoCodecPreference
import com.example.ui.DroidCamViewModel
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ThemePreference

@Composable
fun SettingsScreen(
    viewModel: DroidCamViewModel,
    onOpenGuide: () -> Unit,
    modifier: Modifier = Modifier
) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("Settings", style = MaterialTheme.typography.headlineMedium)

        // Video Quality & Encoding
        SettingsSectionCard(title = "Video Quality & Encoding", icon = Icons.Rounded.HighQuality) {
            Text("Resolution Preset", style = MaterialTheme.typography.labelLarge)
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ResolutionPreset.entries.forEach { preset ->
                    FilterChip(
                        selected = settings.resolutionPreset == preset,
                        onClick = { viewModel.updateResolution(preset) },
                        label = { Text(preset.label) }
                    )
                }
            }

            Text("Frame Rate", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FrameRateOption.entries.forEach { fps ->
                    FilterChip(
                        selected = settings.frameRate == fps,
                        onClick = { viewModel.updateFrameRate(fps) },
                        label = { Text(fps.label) }
                    )
                }
            }

            Text("Video Codec", style = MaterialTheme.typography.labelLarge)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                VideoCodecPreference.entries.forEach { codec ->
                    FilterChip(
                        selected = settings.codecPreference == codec,
                        onClick = { viewModel.updateCodec(codec) },
                        label = { Text(codec.label) }
                    )
                }
            }
        }

        // Video Transforms & Effects
        SettingsSectionCard(title = "Video Orientation & Effects", icon = Icons.Rounded.Videocam) {
            SettingsToggleRow(
                title = "Mirror Video",
                subtitle = "Flip feed horizontally like a mirror",
                checked = settings.mirrorVideo,
                onCheckedChange = { viewModel.toggleMirror() },
                testTag = "settings_mirror_switch"
            )
            SettingsToggleRow(
                title = "Background Blur",
                subtitle = "Soft edge bokeh vignette during video calls",
                checked = settings.backgroundBlur,
                onCheckedChange = { viewModel.toggleBackgroundBlur() },
                testTag = "settings_blur_switch"
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Stream Rotation", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        text = "Current offset: ${settings.rotationDegrees}°",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(onClick = { viewModel.cycleRotation() }) {
                    Text("Rotate +90°")
                }
            }
        }

        // Network & Reliability
        SettingsSectionCard(title = "Streaming Reliability", icon = Icons.Rounded.NetworkCheck) {
            SettingsToggleRow(
                title = "Adaptive Bitrate",
                subtitle = "Automatically adjusts bitrate on Wi-Fi congestion or heat",
                checked = settings.adaptiveBitrate,
                onCheckedChange = { viewModel.updateAdaptiveBitrate(it) },
                testTag = "settings_abr_switch"
            )
            SettingsToggleRow(
                title = "Automatic Reconnect",
                subtitle = "Recover dropped Wi-Fi / USB sessions automatically",
                checked = settings.autoReconnect,
                onCheckedChange = { viewModel.updateAutoReconnect(it) },
                testTag = "settings_reconnect_switch"
            )
            SettingsToggleRow(
                title = "Microphone Enabled by Default",
                subtitle = "Stream phone microphone audio to Windows",
                checked = settings.micEnabledByDefault,
                onCheckedChange = { viewModel.toggleMic() },
                testTag = "settings_mic_switch"
            )
            SettingsToggleRow(
                title = "Keep Screen On",
                subtitle = "Prevent display timeout while previewing in Studio",
                checked = settings.keepScreenOn,
                onCheckedChange = { viewModel.updateKeepScreenOn(it) },
                testTag = "settings_screen_on_switch"
            )
        }

        // Appearance
        SettingsSectionCard(title = "Appearance", icon = Icons.Rounded.DarkMode) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePreference.entries.forEach { theme ->
                    FilterChip(
                        selected = settings.themePreference == theme,
                        onClick = { viewModel.updateTheme(theme) },
                        label = {
                            Text(
                                when (theme) {
                                    ThemePreference.DARK -> "Dark Studio"
                                    ThemePreference.LIGHT -> "Light"
                                    ThemePreference.SYSTEM -> "System"
                                }
                            )
                        },
                        modifier = Modifier.testTag("theme_chip_${theme.name.lowercase()}")
                    )
                }
            }
        }

        // Setup Guide & Troubleshooting
        Card(
            onClick = onOpenGuide,
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.4f))
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.HelpOutline, contentDescription = null, tint = ElectricBlue)
                Column(modifier = Modifier.weight(1f)) {
                    Text("First-Time Setup & Troubleshooting", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Windows 11/10 Virtual Camera setup, USB ADB guide, and firewall tips",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable () -> Unit
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(icon, contentDescription = null, tint = ElectricBlue)
                Text(title, style = MaterialTheme.typography.titleMedium)
            }
            content()
        }
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = Modifier.testTag(testTag)
        )
    }
}

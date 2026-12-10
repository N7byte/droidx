package com.example.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.connection.DiscoveredPc
import com.example.ui.DroidCamViewModel
import com.example.ui.components.GlassCard
import com.example.ui.theme.LocalDroidCamTokens
import com.example.ui.theme.StatusEmerald
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun HistoryScreen(
    viewModel: DroidCamViewModel,
    onReconnectStudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val paired by viewModel.pairedDevices.collectAsStateWithLifecycle()
    val history by viewModel.historyEntries.collectAsStateWithLifecycle()
    val formatter = remember { SimpleDateFormat("MMM d, HH:mm", Locale.getDefault()) }

    val totalDurationMin = remember(history) {
        (history.sumOf { it.durationSeconds } / 60L).coerceAtLeast(if (history.isNotEmpty()) 1L else 0L)
    }
    val avgKbps = remember(history) {
        if (history.isEmpty()) 0 else history.map { it.avgBitrateKbps }.average().toInt()
    }

    LazyColumn(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Saved PCs & History", style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                text = "Quickly reconnect to paired Windows workstations or inspect past webcam sessions.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (history.isNotEmpty()) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HistorySummaryTile(
                        label = "Sessions",
                        value = "${history.size}",
                        modifier = Modifier.weight(1f)
                    )
                    HistorySummaryTile(
                        label = "Stream Time",
                        value = "${totalDurationMin}m",
                        modifier = Modifier.weight(1f)
                    )
                    HistorySummaryTile(
                        label = "Avg Bitrate",
                        value = "${avgKbps}k",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        if (paired.isNotEmpty()) {
            item {
                Text("Paired Windows Devices", style = MaterialTheme.typography.titleMedium)
            }
            items(paired, key = { it.deviceKey }) { dev ->
                GlassCard(
                    cornerRadius = 18.dp,
                    elevated = true,
                    accentBorder = tokens.accentStart
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .background(tokens.accentStart.copy(alpha = 0.14f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.Computer, contentDescription = null, tint = tokens.accentStart)
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(dev.pcName, style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = "${dev.hostIp}:${dev.port} • ${dev.lastMode}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(
                            onClick = {
                                viewModel.connectToPc(
                                    DiscoveredPc(
                                        id = dev.deviceKey,
                                        name = dev.pcName,
                                        hostIp = dev.hostIp,
                                        port = dev.port,
                                        source = "Saved",
                                        pairingToken = dev.pairingToken
                                    )
                                )
                                onReconnectStudio()
                            }
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = "Reconnect", tint = StatusEmerald)
                        }
                        IconButton(onClick = { viewModel.removePairedDevice(dev.deviceKey) }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Remove device")
                        }
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Session Log", style = MaterialTheme.typography.titleMedium)
                if (history.isNotEmpty()) {
                    TextButton(
                        onClick = { viewModel.clearHistory() },
                        modifier = Modifier.testTag("clear_history_button")
                    ) {
                        Text("Clear")
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item {
                GlassCard(
                    cornerRadius = 20.dp,
                    elevated = true,
                    contentPadding = PaddingValues(26.dp)
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .background(tokens.accentEnd.copy(alpha = 0.14f), CircleShape)
                                .border(1.dp, tokens.accentEnd.copy(alpha = 0.3f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.History,
                                contentDescription = null,
                                tint = tokens.accentEnd,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                        Text("No webcam sessions yet", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "Start streaming to your Windows PC and your session telemetry & durations will appear here.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else {
            items(history, key = { it.id }) { entry ->
                GlassCard(cornerRadius = 16.dp) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(entry.pcName, style = MaterialTheme.typography.titleMedium)
                            Surface(
                                shape = CircleShape,
                                color = tokens.accentStart.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    text = entry.mode,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = tokens.accentStart,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        Text(
                            text = "${entry.resolutionLabel} @ ${entry.targetFps} FPS • ${entry.avgBitrateKbps} kbps • ${entry.durationSeconds}s",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${formatter.format(Date(entry.startedAtMs))} • ${entry.statusNote}",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun HistorySummaryTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    GlassCard(
        modifier = modifier,
        cornerRadius = 16.dp,
        elevated = true,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            color = tokens.accentStart
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

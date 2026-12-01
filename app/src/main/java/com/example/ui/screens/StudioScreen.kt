package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Flip
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.RotateRight
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.camera.FocusMode
import com.example.connection.StreamConnectionState
import com.example.data.FrameRateOption
import com.example.data.ResolutionPreset
import com.example.ui.DroidCamViewModel
import com.example.ui.components.CameraPreviewSurface
import com.example.ui.components.ConnectionModeSelector
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.StatusPulseBadge
import com.example.ui.components.TelemetryChip
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.RoyalPurple
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusEmerald
import java.util.Locale

@Composable
fun StudioScreen(
    viewModel: DroidCamViewModel,
    isExpandedWidth: Boolean,
    onNavigateConnect: () -> Unit,
    onNavigateSettings: () -> Unit,
    onNavigateQr: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val session by viewModel.session.collectAsStateWithLifecycle()
    val camState by viewModel.cameraState.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val rtcStats by viewModel.webRtcStats.collectAsStateWithLifecycle()
    val health by viewModel.deviceHealth.collectAsStateWithLifecycle()

    var hasCameraPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var showProControls by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasCameraPerm = results[Manifest.permission.CAMERA] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
    }

    val requestMediaPermissions = {
        val reqs = buildList {
            add(Manifest.permission.CAMERA)
            add(Manifest.permission.RECORD_AUDIO)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
            }
        }.toTypedArray()
        permissionLauncher.launch(reqs)
    }

    val isStreamingOrConnecting = session.connectionState == StreamConnectionState.STREAMING ||
        session.connectionState == StreamConnectionState.CONNECTING ||
        session.connectionState == StreamConnectionState.RECONNECTING

    if (isExpandedWidth) {
        // Tablet / Landscape Studio layout: Side-by-side large preview + control deck
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StudioPreviewCard(
                hasCameraPerm = hasCameraPerm,
                onRequestCamera = requestMediaPermissions,
                onBindPreview = { pv -> viewModel.bindCamera(lifecycleOwner, pv) },
                viewModel = viewModel,
                session = session,
                camState = camState,
                rtcStats = rtcStats,
                health = health,
                onNavigateQr = onNavigateQr,
                onNavigateSettings = onNavigateSettings,
                modifier = Modifier
                    .weight(1.35f)
                    .fillMaxHeight()
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                StudioControlsDeck(
                    viewModel = viewModel,
                    session = session,
                    camState = camState,
                    settings = settings,
                    isStreamingOrConnecting = isStreamingOrConnecting,
                    showProControls = showProControls,
                    onToggleProControls = { showProControls = !showProControls },
                    onNavigateConnect = onNavigateConnect,
                    hasCameraPerm = hasCameraPerm,
                    onRequestPermissions = requestMediaPermissions
                )
            }
        }
    } else {
        // Mobile Portrait Studio layout
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            StudioPreviewCard(
                hasCameraPerm = hasCameraPerm,
                onRequestCamera = requestMediaPermissions,
                onBindPreview = { pv -> viewModel.bindCamera(lifecycleOwner, pv) },
                viewModel = viewModel,
                session = session,
                camState = camState,
                rtcStats = rtcStats,
                health = health,
                onNavigateQr = onNavigateQr,
                onNavigateSettings = onNavigateSettings,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(290.dp)
            )

            StudioControlsDeck(
                viewModel = viewModel,
                session = session,
                camState = camState,
                settings = settings,
                isStreamingOrConnecting = isStreamingOrConnecting,
                showProControls = showProControls,
                onToggleProControls = { showProControls = !showProControls },
                onNavigateConnect = onNavigateConnect,
                hasCameraPerm = hasCameraPerm,
                onRequestPermissions = requestMediaPermissions
            )
        }
    }
}

@Composable
private fun StudioPreviewCard(
    hasCameraPerm: Boolean,
    onRequestCamera: () -> Unit,
    onBindPreview: (androidx.camera.view.PreviewView) -> Unit,
    viewModel: DroidCamViewModel,
    session: com.example.service.SessionRuntimeState,
    camState: com.example.camera.CameraControlsState,
    rtcStats: com.example.webrtc.WebRtcStats,
    health: com.example.camera.DeviceHealthTelemetry,
    onNavigateQr: () -> Unit,
    onNavigateSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF0A0D14)),
        border = BorderStroke(
            1.dp,
            if (session.connectionState == StreamConnectionState.STREAMING) {
                StatusEmerald.copy(alpha = 0.6f)
            } else {
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
            }
        )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (hasCameraPerm) {
                CameraPreviewSurface(
                    mirrorVideo = camState.mirrorVideo,
                    rotationDegrees = camState.rotationDegrees,
                    backgroundBlur = camState.backgroundBlur,
                    currentZoom = camState.zoomRatio,
                    minZoom = camState.minZoomRatio,
                    maxZoom = camState.maxZoomRatio,
                    onPreviewReady = onBindPreview,
                    onTapFocus = { x, y, w, h -> viewModel.tapToFocus(x, y, w, h) },
                    onPinchZoom = { viewModel.setZoom(it) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color(0xFF101626), Color(0xFF090B10))
                            )
                        )
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Videocam,
                        contentDescription = null,
                        tint = ElectricBlue,
                        modifier = Modifier.size(48.dp)
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = stringResource(R.string.perm_camera_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = stringResource(R.string.perm_camera_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White.copy(alpha = 0.72f)
                    )
                    Spacer(Modifier.height(16.dp))
                    Button(
                        onClick = onRequestCamera,
                        modifier = Modifier.testTag("grant_camera_button")
                    ) {
                        Text(stringResource(R.string.perm_grant_camera))
                    }
                }
            }

            // Top HUD Overlay
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusPulseBadge(
                    connectionState = session.connectionState,
                    mode = session.mode
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = onNavigateQr,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("studio_qr_button")
                    ) {
                        Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan QR")
                    }
                    IconButton(
                        onClick = onNavigateSettings,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.55f),
                            contentColor = Color.White
                        ),
                        modifier = Modifier.testTag("studio_settings_button")
                    ) {
                        Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_open_settings))
                    }
                }
            }

            // Bottom Overlay: Telemetry + Camera Flip/Torch
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                        )
                    )
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.Bottom
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        TelemetryChip(
                            label = "FPS",
                            value = "${rtcStats.actualFps}",
                            accentColor = ElectricBlue
                        )
                        TelemetryChip(
                            label = "KBPS",
                            value = if (rtcStats.bitrateKbps > 0) "${rtcStats.bitrateKbps}" else "—",
                            accentColor = RoyalPurple
                        )
                        TelemetryChip(
                            label = "TEMP",
                            value = String.format(Locale.US, "%.0f°C", health.temperatureCelsius),
                            accentColor = if (health.thermalWarning) StatusAmber else StatusEmerald
                        )
                        TelemetryChip(
                            label = if (health.isCharging) "CHG" else "BAT",
                            value = "${health.batteryPercent}%",
                            accentColor = if (health.batteryPercent < 20) StatusCoral else StatusEmerald
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (camState.hasFlash) {
                            IconButton(
                                onClick = { viewModel.toggleTorch() },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (camState.torchEnabled) StatusAmber else Color.Black.copy(alpha = 0.6f),
                                    contentColor = if (camState.torchEnabled) Color.Black else Color.White
                                ),
                                modifier = Modifier.testTag("torch_button")
                            ) {
                                Icon(
                                    imageVector = if (camState.torchEnabled) Icons.Rounded.FlashlightOn else Icons.Rounded.FlashlightOff,
                                    contentDescription = stringResource(R.string.action_toggle_torch)
                                )
                            }
                        }
                        IconButton(
                            onClick = { viewModel.switchCamera() },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.6f),
                                contentColor = Color.White
                            ),
                            modifier = Modifier.testTag("switch_camera_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Cameraswitch,
                                contentDescription = stringResource(R.string.action_switch_camera)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StudioControlsDeck(
    viewModel: DroidCamViewModel,
    session: com.example.service.SessionRuntimeState,
    camState: com.example.camera.CameraControlsState,
    settings: com.example.data.AppSettings,
    isStreamingOrConnecting: Boolean,
    showProControls: Boolean,
    onToggleProControls: () -> Unit,
    onNavigateConnect: () -> Unit,
    hasCameraPerm: Boolean,
    onRequestPermissions: () -> Unit
) {
    // Optional notification/status banner
    AnimatedVisibility(visible = session.banner != null) {
        val banner = session.banner
        if (banner != null) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (banner.isWarning) StatusAmber.copy(alpha = 0.16f) else ElectricBlue.copy(alpha = 0.16f),
                border = BorderStroke(
                    1.dp,
                    if (banner.isWarning) StatusAmber.copy(alpha = 0.5f) else ElectricBlue.copy(alpha = 0.5f)
                )
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = banner.message,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = { viewModel.dismissBanner() }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Dismiss")
                    }
                }
            }
        }
    }

    // Session info bar
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.connectedPcName.ifBlank { "No PC Selected" },
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = if (session.sessionDurationSeconds > 0) {
                        val mins = session.sessionDurationSeconds / 60
                        val secs = session.sessionDurationSeconds % 60
                        "${session.statusDetail} • %02d:%02d".format(mins, secs)
                    } else {
                        session.statusDetail
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(
                onClick = onNavigateConnect,
                modifier = Modifier.testTag("pair_pc_shortcut")
            ) {
                Text(if (session.targetHost.isBlank()) "Pair PC" else "Change")
            }
        }
    }

    // Connection Mode Selector (Wi-Fi / USB / Bluetooth)
    ConnectionModeSelector(
        selectedMode = session.mode,
        onModeSelected = { viewModel.selectMode(it) }
    )

    // Primary Start / Stop Webcam Button
    GradientPrimaryButton(
        text = if (isStreamingOrConnecting) {
            stringResource(R.string.action_stop_webcam)
        } else {
            stringResource(R.string.action_start_webcam)
        },
        icon = if (isStreamingOrConnecting) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
        isActiveStreaming = isStreamingOrConnecting,
        onClick = {
            if (!hasCameraPerm) {
                onRequestPermissions()
            } else {
                viewModel.startOrStopWebcam()
            }
        },
        modifier = Modifier.fillMaxWidth(),
        testTag = "start_stop_webcam_button"
    )

    // Quick Action Strip (Mic, Shutter, Mirror, Rotate, Blur, Pro Camera Controls)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickStudioToggle(
            icon = if (camState.micEnabled) Icons.Rounded.Mic else Icons.Rounded.MicOff,
            label = if (camState.micEnabled) "Mic On" else "Muted",
            active = camState.micEnabled,
            onClick = { viewModel.toggleMic() },
            testTag = "toggle_mic_button"
        )
        QuickStudioToggle(
            icon = Icons.Rounded.CameraAlt,
            label = "Shutter",
            active = false,
            onClick = { viewModel.triggerShutter() },
            testTag = "remote_shutter_button"
        )
        QuickStudioToggle(
            icon = Icons.Rounded.Flip,
            label = "Mirror",
            active = camState.mirrorVideo,
            onClick = { viewModel.toggleMirror() },
            testTag = "toggle_mirror_button"
        )
        QuickStudioToggle(
            icon = Icons.Rounded.RotateRight,
            label = "${camState.rotationDegrees}°",
            active = camState.rotationDegrees != 0,
            onClick = { viewModel.cycleRotation() },
            testTag = "cycle_rotation_button"
        )
        QuickStudioToggle(
            icon = Icons.Rounded.BlurOn,
            label = "Blur",
            active = camState.backgroundBlur,
            onClick = { viewModel.toggleBackgroundBlur() },
            testTag = "toggle_blur_button"
        )
        QuickStudioToggle(
            icon = Icons.Rounded.Tune,
            label = "Optics",
            active = showProControls,
            onClick = onToggleProControls,
            testTag = "toggle_optics_button"
        )
    }

    // Expandable Pro Optics & Quality Drawer
    AnimatedVisibility(
        visible = showProControls,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surfaceContainer,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Camera Optics & Quality", style = MaterialTheme.typography.titleMedium)

                // Zoom Slider
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Zoom", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = String.format(Locale.US, "%.1fx", camState.zoomRatio),
                            style = MaterialTheme.typography.labelMedium,
                            color = ElectricBlue
                        )
                    }
                    Slider(
                        value = camState.zoomRatio,
                        onValueChange = { viewModel.setZoom(it) },
                        valueRange = camState.minZoomRatio..camState.maxZoomRatio.coerceAtLeast(1.1f),
                        colors = SliderDefaults.colors(thumbColor = ElectricBlue, activeTrackColor = ElectricBlue)
                    )
                }

                // Exposure EV Slider
                if (camState.exposureMax > camState.exposureMin) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Exposure (EV)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = String.format(Locale.US, "%+.1f EV", camState.exposureIndex * camState.exposureStepEv),
                                style = MaterialTheme.typography.labelMedium,
                                color = RoyalPurple
                            )
                        }
                        Slider(
                            value = camState.exposureIndex.toFloat(),
                            onValueChange = { viewModel.setExposure(it.toInt()) },
                            valueRange = camState.exposureMin.toFloat()..camState.exposureMax.toFloat(),
                            colors = SliderDefaults.colors(thumbColor = RoyalPurple, activeTrackColor = RoyalPurple)
                        )
                    }
                }

                // Focus Mode (Auto / Manual)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Focus", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    FocusMode.entries.forEach { mode ->
                        FilterChip(
                            selected = camState.focusMode == mode,
                            onClick = { viewModel.setFocusMode(mode) },
                            label = { Text(mode.label) },
                            enabled = mode == FocusMode.AUTO || camState.supportsManualFocus
                        )
                    }
                }

                if (camState.focusMode == FocusMode.MANUAL && camState.supportsManualFocus) {
                    Slider(
                        value = camState.manualFocusProgress,
                        onValueChange = { viewModel.setManualFocus(it) },
                        valueRange = 0f..1f
                    )
                }

                // Camera Lens Selector
                if (camState.availableLenses.size > 1) {
                    Text("Camera Lens", style = MaterialTheme.typography.bodyMedium)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        camState.availableLenses.forEach { lens ->
                            FilterChip(
                                selected = lens.cameraId == camState.selectedCameraId,
                                onClick = { viewModel.selectCamera(lens.cameraId) },
                                label = { Text(lens.displayName) }
                            )
                        }
                    }
                }

                // Resolution & FPS Presets
                Text("Video Quality", style = MaterialTheme.typography.bodyMedium)
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ResolutionPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = settings.resolutionPreset == preset,
                            onClick = { viewModel.updateResolution(preset) },
                            label = { Text(preset.label) }
                        )
                    }
                    FrameRateOption.entries.forEach { fps ->
                        FilterChip(
                            selected = settings.frameRate == fps,
                            onClick = { viewModel.updateFrameRate(fps) },
                            label = { Text(fps.label) },
                            enabled = fps == FrameRateOption.FPS_30 || camState.supports60Fps
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickStudioToggle(
    icon: ImageVector,
    label: String,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.testTag(testTag),
        shape = RoundedCornerShape(14.dp),
        color = if (active) ElectricBlue.copy(alpha = 0.2f) else MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(
            1.dp,
            if (active) ElectricBlue.copy(alpha = 0.7f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) ElectricBlue else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

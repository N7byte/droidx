package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BlurOn
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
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
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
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
import com.example.ui.components.GlassCard
import com.example.ui.components.GradientPrimaryButton
import com.example.ui.components.StatusPulseBadge
import com.example.ui.components.TelemetryChip
import com.example.ui.components.ThemeOptionChip
import com.example.ui.components.ViewfinderCornerFrame
import com.example.ui.theme.LocalDroidCamTokens
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemePreference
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
    var previewViewRef by remember { mutableStateOf<PreviewView?>(null) }
    var showProControls by remember { mutableStateOf(false) }
    var showThemeTray by remember { mutableStateOf(false) }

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

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        hasCameraPerm = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        val pv = previewViewRef
        if (hasCameraPerm && pv != null) {
            viewModel.bindCamera(lifecycleOwner, pv)
        }
    }

    LaunchedEffect(hasCameraPerm, previewViewRef) {
        val pv = previewViewRef
        if (hasCameraPerm && pv != null) {
            viewModel.bindCamera(lifecycleOwner, pv)
        }
    }

    val isStreamingOrConnecting = session.connectionState == StreamConnectionState.STREAMING ||
        session.connectionState == StreamConnectionState.CONNECTING ||
        session.connectionState == StreamConnectionState.RECONNECTING

    val quickThemes = remember {
        listOf(
            ThemePreference.NIGHT,
            ThemePreference.LIGHT,
            ThemePreference.CREAM,
            ThemePreference.BLUSH,
            ThemePreference.MINT
        )
    }

    if (isExpandedWidth) {
        Row(
            modifier = modifier
                .fillMaxSize()
                .padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            StudioPreviewCard(
                hasCameraPerm = hasCameraPerm,
                onRequestCamera = requestMediaPermissions,
                onBindPreview = { pv ->
                    previewViewRef = pv
                    viewModel.bindCamera(lifecycleOwner, pv)
                },
                viewModel = viewModel,
                session = session,
                camState = camState,
                settings = settings,
                rtcStats = rtcStats,
                health = health,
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
                StudioHeaderBar(
                    themeName = LocalDroidCamTokens.current.themeName,
                    showThemeTray = showThemeTray,
                    onToggleThemeTray = { showThemeTray = !showThemeTray },
                    onNavigateQr = onNavigateQr,
                    onNavigateSettings = onNavigateSettings
                )
                QuickThemeTray(
                    visible = showThemeTray,
                    themes = quickThemes,
                    selected = settings.themePreference,
                    onSelect = { viewModel.updateTheme(it) }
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
    } else {
        Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)
        ) {
            StudioHeaderBar(
                themeName = LocalDroidCamTokens.current.themeName,
                showThemeTray = showThemeTray,
                onToggleThemeTray = { showThemeTray = !showThemeTray },
                onNavigateQr = onNavigateQr,
                onNavigateSettings = onNavigateSettings
            )

            QuickThemeTray(
                visible = showThemeTray,
                themes = quickThemes,
                selected = settings.themePreference,
                onSelect = { viewModel.updateTheme(it) }
            )

            StudioPreviewCard(
                hasCameraPerm = hasCameraPerm,
                onRequestCamera = requestMediaPermissions,
                onBindPreview = { pv ->
                    previewViewRef = pv
                    viewModel.bindCamera(lifecycleOwner, pv)
                },
                viewModel = viewModel,
                session = session,
                camState = camState,
                settings = settings,
                rtcStats = rtcStats,
                health = health,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(274.dp)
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
private fun QuickThemeTray(
    visible: Boolean,
    themes: List<ThemePreference>,
    selected: ThemePreference,
    onSelect: (ThemePreference) -> Unit
) {
    AnimatedVisibility(
        visible = visible,
        enter = expandVertically() + fadeIn(tween(180)),
        exit = shrinkVertically() + fadeOut(tween(140))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            themes.forEach { theme ->
                ThemeOptionChip(
                    preference = theme,
                    selected = selected == theme,
                    onClick = { onSelect(theme) },
                    modifier = Modifier.testTag("studio_theme_${theme.name.lowercase()}")
                )
            }
        }
    }
}

@Composable
private fun StudioHeaderBar(
    themeName: String,
    showThemeTray: Boolean,
    onToggleThemeTray: () -> Unit,
    onNavigateQr: () -> Unit,
    onNavigateSettings: () -> Unit
) {
    val tokens = LocalDroidCamTokens.current
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        Brush.linearGradient(listOf(tokens.accentStart, tokens.accentEnd)),
                        RoundedCornerShape(12.dp)
                    )
                    .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Videocam,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(19.dp)
                )
            }
            Column {
                Text("DroidCamX", style = MaterialTheme.typography.titleLarge)
                Text(
                    text = "Pro Webcam Studio",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(CircleShape)
                    .background(
                        if (showThemeTray) tokens.accentStart.copy(alpha = 0.16f) else tokens.glassElevatedFill,
                        CircleShape
                    )
                    .border(
                        1.dp,
                        if (showThemeTray) tokens.accentStart else tokens.glassBorderTop,
                        CircleShape
                    )
                    .clickable(onClick = onToggleThemeTray)
                    .testTag("studio_quick_theme_button")
                    .padding(horizontal = 11.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .background(tokens.swatchColor, CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.7f), CircleShape)
                )
                Text(
                    text = themeName,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (showThemeTray) tokens.accentStart else MaterialTheme.colorScheme.onSurface
                )
            }

            IconButton(
                onClick = onNavigateQr,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = tokens.glassElevatedFill,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .border(1.dp, tokens.glassBorderTop, CircleShape)
                    .testTag("studio_qr_button")
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = "Scan QR")
            }
            IconButton(
                onClick = onNavigateSettings,
                colors = IconButtonDefaults.iconButtonColors(
                    containerColor = tokens.glassElevatedFill,
                    contentColor = MaterialTheme.colorScheme.onSurface
                ),
                modifier = Modifier
                    .border(1.dp, tokens.glassBorderTop, CircleShape)
                    .testTag("studio_settings_button")
            ) {
                Icon(Icons.Rounded.Settings, contentDescription = stringResource(R.string.action_open_settings))
            }
        }
    }
}

@Composable
private fun StudioPreviewCard(
    hasCameraPerm: Boolean,
    onRequestCamera: () -> Unit,
    onBindPreview: (PreviewView) -> Unit,
    viewModel: DroidCamViewModel,
    session: com.example.service.SessionRuntimeState,
    camState: com.example.camera.CameraControlsState,
    settings: com.example.data.AppSettings,
    rtcStats: com.example.webrtc.WebRtcStats,
    health: com.example.camera.DeviceHealthTelemetry,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val shape = RoundedCornerShape(24.dp)
    val isLive = session.connectionState == StreamConnectionState.STREAMING
    val borderBrush = if (isLive) {
        Brush.verticalGradient(listOf(StatusEmerald.copy(alpha = 0.85f), StatusEmerald.copy(alpha = 0.35f)))
    } else {
        Brush.verticalGradient(listOf(tokens.glassBorderTop, tokens.glassBorderBottom))
    }

    Box(
        modifier = modifier
            .clip(shape)
            .background(Color.Black, shape)
            .border(1.2.dp, borderBrush, shape)
    ) {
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
            ViewfinderCornerFrame(isLive = isLive)
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(tokens.bgMid, tokens.bgStart)
                        )
                    )
                    .padding(22.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .border(1.dp, tokens.accentStart.copy(alpha = 0.28f), CircleShape)
                    )
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(tokens.accentStart.copy(alpha = 0.16f), CircleShape)
                            .border(1.dp, tokens.accentStart.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Videocam,
                            contentDescription = null,
                            tint = tokens.accentStart,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.perm_camera_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.perm_camera_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(14.dp))
                Button(
                    onClick = onRequestCamera,
                    shape = CircleShape,
                    modifier = Modifier.testTag("grant_camera_button")
                ) {
                    Text(stringResource(R.string.perm_grant_camera))
                }
            }
        }

        // Top HUD Strip: Status + Output Spec Pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusPulseBadge(
                connectionState = session.connectionState,
                mode = session.mode
            )

            Surface(
                shape = CircleShape,
                color = tokens.hudFill,
                border = BorderStroke(1.dp, tokens.hudBorder)
            ) {
                Text(
                    text = "${settings.resolutionPreset.height}p • ${settings.frameRate.fps}fps",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }

        // Bottom HUD Overlay: Telemetry + Camera Flip/Torch
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                    )
                )
                .padding(10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                TelemetryChip(
                    label = "FPS",
                    value = "${rtcStats.actualFps}",
                    accentColor = tokens.accentStart
                )
                TelemetryChip(
                    label = "KBPS",
                    value = if (rtcStats.bitrateKbps > 0) "${rtcStats.bitrateKbps}" else "—",
                    accentColor = tokens.accentEnd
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

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (camState.hasFlash) {
                    IconButton(
                        onClick = { viewModel.toggleTorch() },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = if (camState.torchEnabled) StatusAmber else tokens.hudFill,
                            contentColor = if (camState.torchEnabled) Color.Black else Color.White
                        ),
                        modifier = Modifier
                            .border(1.dp, tokens.hudBorder, CircleShape)
                            .testTag("torch_button")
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
                        containerColor = tokens.hudFill,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .border(1.dp, tokens.hudBorder, CircleShape)
                        .testTag("switch_camera_button")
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
    val tokens = LocalDroidCamTokens.current

    AnimatedVisibility(visible = session.banner != null) {
        val banner = session.banner
        if (banner != null) {
            val accent = if (banner.isWarning) StatusAmber else tokens.accentStart
            GlassCard(
                cornerRadius = 16.dp,
                elevated = true,
                accentBorder = accent,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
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

    // Minimal Glass Target PC Bar
    GlassCard(
        cornerRadius = 18.dp,
        elevated = true,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .background(
                        if (session.targetHost.isNotBlank()) tokens.accentStart.copy(alpha = 0.14f)
                        else tokens.glassFill,
                        RoundedCornerShape(12.dp)
                    )
                    .border(1.dp, tokens.glassBorderBottom, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Computer,
                    contentDescription = null,
                    tint = if (session.connectionState == StreamConnectionState.STREAMING) {
                        StatusEmerald
                    } else {
                        tokens.accentStart
                    },
                    modifier = Modifier.size(20.dp)
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = session.connectedPcName.ifBlank { "No PC Selected" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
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
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            OutlinedButton(
                onClick = onNavigateConnect,
                shape = CircleShape,
                border = BorderStroke(1.dp, tokens.accentStart.copy(alpha = 0.5f)),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                modifier = Modifier.testTag("pair_pc_shortcut")
            ) {
                Text(if (session.targetHost.isBlank()) "Pair PC" else "Switch")
            }
        }
    }

    ConnectionModeSelector(
        selectedMode = session.mode,
        onModeSelected = { viewModel.selectMode(it) }
    )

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

    AnimatedVisibility(
        visible = showProControls,
        enter = expandVertically(),
        exit = shrinkVertically()
    ) {
        GlassCard(cornerRadius = 20.dp, elevated = true) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Camera Optics & Quality", style = MaterialTheme.typography.titleMedium)

                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Zoom", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            text = String.format(Locale.US, "%.1fx", camState.zoomRatio),
                            style = MaterialTheme.typography.labelMedium,
                            color = tokens.accentStart
                        )
                    }
                    Slider(
                        value = camState.zoomRatio,
                        onValueChange = { viewModel.setZoom(it) },
                        valueRange = camState.minZoomRatio..camState.maxZoomRatio.coerceAtLeast(1.1f),
                        colors = SliderDefaults.colors(
                            thumbColor = tokens.accentStart,
                            activeTrackColor = tokens.accentStart
                        )
                    )
                }

                if (camState.exposureMax > camState.exposureMin) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text("Exposure (EV)", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                text = String.format(
                                    Locale.US,
                                    "%+.1f EV",
                                    camState.exposureIndex * camState.exposureStepEv
                                ),
                                style = MaterialTheme.typography.labelMedium,
                                color = tokens.accentEnd
                            )
                        }
                        Slider(
                            value = camState.exposureIndex.toFloat(),
                            onValueChange = { viewModel.setExposure(it.toInt()) },
                            valueRange = camState.exposureMin.toFloat()..camState.exposureMax.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = tokens.accentEnd,
                                activeTrackColor = tokens.accentEnd
                            )
                        )
                    }
                }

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
    val tokens = LocalDroidCamTokens.current
    val shape = RoundedCornerShape(16.dp)
    val bgColor by animateColorAsState(
        targetValue = if (active) tokens.accentStart.copy(alpha = 0.18f) else tokens.glassFill,
        animationSpec = tween(180),
        label = "toggle_bg_$label"
    )
    val borderColor by animateColorAsState(
        targetValue = if (active) tokens.accentStart.copy(alpha = 0.72f) else tokens.glassBorderBottom,
        animationSpec = tween(180),
        label = "toggle_border_$label"
    )

    Column(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(bgColor, shape)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .testTag(testTag)
            .padding(horizontal = 13.dp, vertical = 9.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (active) tokens.accentStart else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

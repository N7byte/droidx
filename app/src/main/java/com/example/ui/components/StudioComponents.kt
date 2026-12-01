package com.example.ui.components

import android.view.MotionEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.connection.ConnectionMode
import com.example.connection.StreamConnectionState
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.RoyalPurple
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusEmerald
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

@Composable
fun StatusPulseBadge(
    connectionState: StreamConnectionState,
    mode: ConnectionMode,
    modifier: Modifier = Modifier
) {
    val dotColor by animateColorAsState(
        targetValue = when (connectionState) {
            StreamConnectionState.STREAMING -> StatusEmerald
            StreamConnectionState.CONNECTING,
            StreamConnectionState.DISCOVERING,
            StreamConnectionState.RECONNECTING -> StatusAmber
            StreamConnectionState.ERROR -> StatusCoral
            StreamConnectionState.IDLE -> MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "status_color"
    )

    val infiniteTransition = rememberInfiniteTransition(label = "pulse")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(750, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse_alpha"
    )

    val isAnimated = connectionState != StreamConnectionState.IDLE &&
        connectionState != StreamConnectionState.ERROR

    Surface(
        modifier = modifier,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.62f),
        border = BorderStroke(1.dp, dotColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .alpha(if (isAnimated) pulseAlpha else 1f)
                    .background(dotColor, CircleShape)
            )
            Text(
                text = "${connectionState.label.uppercase()} • ${mode.label}",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
        }
    }
}

@Composable
fun ConnectionModeSelector(
    selectedMode: ConnectionMode,
    onModeSelected: (ConnectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            ConnectionMode.entries.forEach { mode ->
                val selected = mode == selectedMode
                val icon: ImageVector = when (mode) {
                    ConnectionMode.WIFI -> Icons.Rounded.Wifi
                    ConnectionMode.USB -> Icons.Rounded.Usb
                    ConnectionMode.BLUETOOTH -> Icons.Rounded.Bluetooth
                }
                val bgBrush = if (selected) {
                    Brush.horizontalGradient(listOf(ElectricBlue, RoyalPurple))
                } else {
                    Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
                }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(12.dp))
                        .background(bgBrush)
                        .clickable { onModeSelected(mode) }
                        .testTag("mode_tab_${mode.name.lowercase()}")
                        .padding(vertical = 10.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = mode.label,
                            tint = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GradientPrimaryButton(
    text: String,
    icon: ImageVector,
    isActiveStreaming: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    testTag: String = "primary_action_button"
) {
    val scale by animateFloatAsState(
        targetValue = if (isActiveStreaming) 0.99f else 1f,
        animationSpec = spring(),
        label = "btn_scale"
    )

    val gradient = if (isActiveStreaming) {
        Brush.horizontalGradient(listOf(StatusCoral, Color(0xFFB91C1C)))
    } else {
        Brush.horizontalGradient(listOf(ElectricBlue, RoyalPurple))
    }

    Button(
        onClick = onClick,
        modifier = modifier
            .scale(scale)
            .height(54.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(16.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient, RoundedCornerShape(16.dp))
                .padding(horizontal = 20.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = text,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    color = Color.White
                )
            }
        }
    }
}

@Composable
fun CameraPreviewSurface(
    mirrorVideo: Boolean,
    rotationDegrees: Int,
    backgroundBlur: Boolean,
    currentZoom: Float,
    minZoom: Float,
    maxZoom: Float,
    onPreviewReady: (PreviewView) -> Unit,
    onTapFocus: (Float, Float, Float, Float) -> Unit,
    onPinchZoom: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var viewSize by remember { mutableStateOf(IntSize.Zero) }
    var focusReticle by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    LaunchedEffect(focusReticle) {
        if (focusReticle != null) {
            delay(1400L)
            focusReticle = null
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewSize = it }
            .pointerInput(currentZoom, minZoom, maxZoom) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom != 1f) {
                        onPinchZoom((currentZoom * zoom).coerceIn(minZoom, maxZoom))
                    }
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PreviewView(ctx).apply {
                    implementationMode = PreviewView.ImplementationMode.COMPATIBLE
                    scaleType = PreviewView.ScaleType.FILL_CENTER
                    setOnTouchListener { v, event ->
                        if (event.action == MotionEvent.ACTION_UP) {
                            focusReticle = event.x to event.y
                            onTapFocus(event.x, event.y, v.width.toFloat(), v.height.toFloat())
                            v.performClick()
                        }
                        true
                    }
                    onPreviewReady(this)
                }
            },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = if (mirrorVideo) -1f else 1f
                    rotationZ = rotationDegrees.toFloat()
                }
                .then(if (backgroundBlur) Modifier else Modifier)
        )

        // Subtle bokeh vignette border indicator when portrait edge blur is enabled
        if (backgroundBlur) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 6.dp,
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, RoyalPurple.copy(alpha = 0.28f))
                        ),
                        shape = RoundedCornerShape(0.dp)
                    )
            )
        }

        // Animated Tap-to-Focus Reticle
        AnimatedVisibility(
            visible = focusReticle != null,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val pt = focusReticle
            if (pt != null) {
                Box(
                    modifier = Modifier
                        .offset {
                            IntOffset(
                                (pt.first - 28.dp.toPx()).roundToInt(),
                                (pt.second - 28.dp.toPx()).roundToInt()
                            )
                        }
                        .size(56.dp)
                        .border(2.dp, ElectricBlue, CircleShape)
                )
            }
        }
    }
}

@Composable
fun TelemetryChip(
    label: String,
    value: String,
    accentColor: Color = ElectricBlue,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = Color.Black.copy(alpha = 0.58f),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.35f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.68f)
            )
        }
    }
}

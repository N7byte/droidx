package com.example.ui.components

import android.view.MotionEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Usb
import androidx.compose.material.icons.rounded.Videocam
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.connection.ConnectionMode
import com.example.connection.StreamConnectionState
import com.example.ui.theme.LocalDroidCamTokens
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusCoralDeep
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.buildThemeTokens
import com.example.ui.theme.themeSwatchColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Full-bleed ambient frosted backdrop rendered cleanly on Canvas/drawBehind at 60/120fps,
 * giving GlassCard panels realistic translucent depth across Night, Light, Cream, Blush, and Mint.
 */
@Composable
fun AmbientGlassBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalDroidCamTokens.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(tokens.bgStart, tokens.bgMid, tokens.bgEnd)
                    )
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tokens.orbPrimary, Color.Transparent),
                        center = Offset(size.width * 0.14f, size.height * 0.12f),
                        radius = size.maxDimension * 0.56f
                    ),
                    radius = size.maxDimension * 0.56f,
                    center = Offset(size.width * 0.14f, size.height * 0.12f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tokens.orbSecondary, Color.Transparent),
                        center = Offset(size.width * 0.88f, size.height * 0.72f),
                        radius = size.maxDimension * 0.58f
                    ),
                    radius = size.maxDimension * 0.58f,
                    center = Offset(size.width * 0.88f, size.height * 0.72f)
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tokens.accentStart.copy(alpha = 0.08f), Color.Transparent),
                        center = Offset(size.width * 0.5f, size.height * 0.45f),
                        radius = size.maxDimension * 0.48f
                    ),
                    radius = size.maxDimension * 0.48f,
                    center = Offset(size.width * 0.5f, size.height * 0.45f)
                )
            }
    ) {
        content()
    }
}

/**
 * Smooth, non-blocking app opening reveal (~390ms) combining crisp content settle
 * with concentric studio aperture emblem fade-out.
 */
@Composable
fun AppOpeningReveal(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val tokens = LocalDroidCamTokens.current
    val contentReveal = remember { Animatable(0f) }
    val overlayAlpha = remember { Animatable(1f) }
    var showOverlay by remember { mutableStateOf(true) }

    LaunchedEffect(Unit) {
        launch {
            contentReveal.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 380, easing = FastOutSlowInEasing)
            )
        }
        delay(150L)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 240, easing = FastOutSlowInEasing)
        )
        showOverlay = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = contentReveal.value
                    alpha = 0.2f + 0.8f * p
                    val scaleVal = 0.965f + 0.035f * p
                    scaleX = scaleVal
                    scaleY = scaleVal
                    translationY = (1f - p) * 20f
                }
        ) {
            content()
        }

        if (showOverlay) {
            val logoScale = 1f + (1f - overlayAlpha.value) * 0.1f
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha.value }
                    .background(
                        Brush.verticalGradient(
                            listOf(tokens.bgStart, tokens.bgEnd)
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.scale(logoScale)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Box(
                            modifier = Modifier
                                .size(92.dp)
                                .background(
                                    Brush.radialGradient(
                                        listOf(tokens.accentStart.copy(alpha = 0.25f), Color.Transparent)
                                    ),
                                    CircleShape
                                )
                                .border(1.dp, tokens.glassBorderTop, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(66.dp)
                                .background(
                                    Brush.linearGradient(listOf(tokens.accentStart, tokens.accentEnd)),
                                    RoundedCornerShape(21.dp)
                                )
                                .border(
                                    1.dp,
                                    Color.White.copy(alpha = 0.4f),
                                    RoundedCornerShape(21.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Videocam,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(32.dp)
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "DroidCamX",
                            style = MaterialTheme.typography.headlineSmall,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "PRO WEBCAM STUDIO",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Frosted glass container with subtle vertical top sheen and specular hairline border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 20.dp,
    elevated: Boolean = false,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalDroidCamTokens.current
    val shape = RoundedCornerShape(cornerRadius)
    val baseFill = if (elevated) tokens.glassElevatedFill else tokens.glassFill
    val surfaceBrush = Brush.verticalGradient(
        colors = listOf(
            if (elevated) tokens.glassHighlight else baseFill,
            baseFill
        )
    )
    val borderBrush = if (accentBorder != null) {
        Brush.verticalGradient(listOf(accentBorder.copy(alpha = 0.72f), accentBorder.copy(alpha = 0.24f)))
    } else {
        Brush.verticalGradient(listOf(tokens.glassBorderTop, tokens.glassBorderBottom))
    }

    val clickableMod = if (onClick != null) {
        Modifier
            .clip(shape)
            .clickable(onClick = onClick)
    } else {
        Modifier.clip(shape)
    }

    Column(
        modifier = modifier
            .then(clickableMod)
            .background(surfaceBrush, shape)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Minimalist precision L-corner studio frame guides rendered inside the camera viewfinder.
 */
@Composable
fun ViewfinderCornerFrame(
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val frameColor by animateColorAsState(
        targetValue = if (isLive) StatusEmerald.copy(alpha = 0.88f) else Color.White.copy(alpha = 0.42f),
        animationSpec = tween(250),
        label = "reticle_color"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val inset = 14.dp.toPx()
        val arm = 16.dp.toPx()
        val stroke = 2.dp.toPx()
        val w = size.width
        val h = size.height

        // Top-left
        drawLine(frameColor, Offset(inset, inset), Offset(inset + arm, inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(inset, inset), Offset(inset, inset + arm), stroke, StrokeCap.Round)

        // Top-right
        drawLine(frameColor, Offset(w - inset - arm, inset), Offset(w - inset, inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(w - inset, inset), Offset(w - inset, inset + arm), stroke, StrokeCap.Round)

        // Bottom-left
        drawLine(frameColor, Offset(inset, h - inset - arm), Offset(inset, h - inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(inset, h - inset), Offset(inset + arm, h - inset), stroke, StrokeCap.Round)

        // Bottom-right
        drawLine(frameColor, Offset(w - inset - arm, h - inset), Offset(w - inset, h - inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(w - inset, h - inset - arm), Offset(w - inset, h - inset), stroke, StrokeCap.Round)
    }
}

@Composable
fun StatusPulseBadge(
    connectionState: StreamConnectionState,
    mode: ConnectionMode,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val dotColor by animateColorAsState(
        targetValue = when (connectionState) {
            StreamConnectionState.STREAMING -> StatusEmerald
            StreamConnectionState.CONNECTING,
            StreamConnectionState.DISCOVERING,
            StreamConnectionState.RECONNECTING -> StatusAmber
            StreamConnectionState.ERROR -> StatusCoral
            StreamConnectionState.IDLE -> Color.White.copy(alpha = 0.78f)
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
        color = tokens.hudFill,
        border = BorderStroke(1.dp, tokens.hudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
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

/**
 * Animated sliding pill selector for Wi-Fi, USB, and Bluetooth modes.
 */
@Composable
fun ConnectionModeSelector(
    selectedMode: ConnectionMode,
    onModeSelected: (ConnectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val outerShape = RoundedCornerShape(18.dp)
    val pillShape = RoundedCornerShape(14.dp)
    val selectedIdx = ConnectionMode.entries.indexOf(selectedMode).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(tokens.glassFill, outerShape)
            .border(
                1.dp,
                Brush.verticalGradient(listOf(tokens.glassBorderTop, tokens.glassBorderBottom)),
                outerShape
            )
            .padding(4.dp)
    ) {
        val segmentWidth = maxWidth / ConnectionMode.entries.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIdx,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMediumLow
            ),
            label = "mode_pill_offset"
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .height(48.dp)
                .background(
                    Brush.horizontalGradient(listOf(tokens.accentStart, tokens.accentEnd)),
                    pillShape
                )
                .border(1.dp, Color.White.copy(alpha = 0.25f), pillShape)
        )

        Row(
            modifier = Modifier.fillMaxWidth()
        ) {
            ConnectionMode.entries.forEach { mode ->
                val selected = mode == selectedMode
                val icon: ImageVector = when (mode) {
                    ConnectionMode.WIFI -> Icons.Rounded.Wifi
                    ConnectionMode.USB -> Icons.Rounded.Usb
                    ConnectionMode.BLUETOOTH -> Icons.Rounded.Bluetooth
                }
                val contentTint by animateColorAsState(
                    targetValue = if (selected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                    animationSpec = tween(180),
                    label = "mode_tint_${mode.name}"
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .clip(pillShape)
                        .clickable { onModeSelected(mode) }
                        .testTag("mode_tab_${mode.name.lowercase()}"),
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = mode.label,
                            tint = contentTint,
                            modifier = Modifier.size(17.dp)
                        )
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.labelLarge,
                            color = contentTint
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
    val tokens = LocalDroidCamTokens.current
    val scale by animateFloatAsState(
        targetValue = if (isActiveStreaming) 0.99f else 1f,
        animationSpec = spring(),
        label = "btn_scale"
    )

    val gradient = if (isActiveStreaming) {
        Brush.horizontalGradient(listOf(StatusCoral, StatusCoralDeep))
    } else {
        Brush.horizontalGradient(listOf(tokens.accentStart, tokens.accentEnd))
    }

    Button(
        onClick = onClick,
        modifier = modifier
            .scale(scale)
            .height(54.dp)
            .testTag(testTag),
        shape = RoundedCornerShape(17.dp),
        contentPadding = PaddingValues(0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(gradient, RoundedCornerShape(17.dp))
                .border(1.dp, Color.White.copy(alpha = 0.28f), RoundedCornerShape(17.dp))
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
    val tokens = LocalDroidCamTokens.current
    var focusReticle by remember { mutableStateOf<Pair<Float, Float>?>(null) }

    LaunchedEffect(focusReticle) {
        if (focusReticle != null) {
            delay(1400L)
            focusReticle = null
        }
    }

    Box(
        modifier = modifier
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
        )

        if (backgroundBlur) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .border(
                        width = 6.dp,
                        brush = Brush.radialGradient(
                            colors = listOf(Color.Transparent, tokens.accentEnd.copy(alpha = 0.28f))
                        ),
                        shape = RoundedCornerShape(0.dp)
                    )
            )
        }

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
                                (pt.first - 26.dp.toPx()).roundToInt(),
                                (pt.second - 26.dp.toPx()).roundToInt()
                            )
                        }
                        .size(52.dp)
                        .border(2.dp, tokens.accentStart, CircleShape)
                )
            }
        }
    }
}

@Composable
fun TelemetryChip(
    label: String,
    value: String,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = tokens.hudFill,
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.36f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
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
                color = Color.White.copy(alpha = 0.72f)
            )
        }
    }
}

@Composable
fun ThemeOptionChip(
    preference: ThemePreference,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val shape = RoundedCornerShape(14.dp)
    val swatch = themeSwatchColor(preference)

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(
                if (selected) tokens.accentStart.copy(alpha = 0.16f) else tokens.glassElevatedFill,
                shape
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) tokens.accentStart else tokens.glassBorderBottom,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Box(
            modifier = Modifier
                .size(15.dp)
                .background(swatch, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.6f), CircleShape)
        )
        Text(
            text = preference.displayName,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) tokens.accentStart else MaterialTheme.colorScheme.onSurface
        )
    }
}

/**
 * Miniature frosted glass palette card showing an authentic preview of each theme.
 */
@Composable
fun ThemePreviewTile(
    preference: ThemePreference,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val systemDark = isSystemInDarkTheme()
    val previewTokens = remember(preference, systemDark) {
        buildThemeTokens(preference, systemDark)
    }
    val activeTokens = LocalDroidCamTokens.current
    val shape = RoundedCornerShape(16.dp)

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(activeTokens.glassFill, shape)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) activeTokens.accentStart else activeTokens.glassBorderBottom,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        // Miniature glass preview window
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    Brush.linearGradient(
                        listOf(previewTokens.bgStart, previewTokens.bgEnd)
                    )
                )
                .border(1.dp, previewTokens.glassBorderBottom, RoundedCornerShape(10.dp))
                .padding(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .fillMaxHeight()
                    .background(previewTokens.glassElevatedFill, RoundedCornerShape(6.dp))
                    .border(0.8.dp, previewTokens.glassBorderTop, RoundedCornerShape(6.dp))
            )
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .align(Alignment.CenterEnd)
                    .background(
                        Brush.linearGradient(listOf(previewTokens.accentStart, previewTokens.accentEnd)),
                        CircleShape
                    )
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = preference.displayName,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) activeTokens.accentStart else MaterialTheme.colorScheme.onSurface
            )
            if (selected) {
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .background(activeTokens.accentStart, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                }
            }
        }
    }
}

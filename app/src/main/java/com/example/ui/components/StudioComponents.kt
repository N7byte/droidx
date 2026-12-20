package com.example.ui.components

import android.view.MotionEvent
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.connection.ConnectionMode
import com.example.connection.StreamConnectionState
import com.example.ui.theme.LocalDroidCamTokens
import com.example.ui.theme.StatusAmber
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusEmerald
import com.example.ui.theme.ThemePreference
import com.example.ui.theme.buildThemeTokens
import com.example.ui.theme.themeSwatchColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Crisp geometric LensLink logo mark matching the launcher & Windows EXE icon.
 * Frosted pearl-white rounded tile, electric cobalt frame, deep slate lens ring, and sky-cyan sensor dot.
 */
@Composable
fun DroidCamLogoMark(
    modifier: Modifier = Modifier,
    size: Dp = 36.dp,
    tileColor: Color = Color(0xFFF4F7FB),
    frameColor: Color = Color(0xFF2563EB),
    ringColor: Color = Color(0xFF0F172A),
    dotColor: Color = Color(0xFF0EA5E9),
    showBorder: Boolean = true
) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val corner = w * 0.28f

        drawRoundRect(
            color = tileColor,
            cornerRadius = CornerRadius(corner, corner)
        )
        if (showBorder) {
            drawRoundRect(
                color = Color(0xFFCBD5E1).copy(alpha = 0.7f),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = w * 0.03f)
            )
        }

        // Electric Cobalt rounded square lens housing
        val inset = w * 0.19f
        drawRoundRect(
            color = frameColor,
            topLeft = Offset(inset, inset),
            size = Size(w - inset * 2f, h - inset * 2f),
            cornerRadius = CornerRadius(w * 0.20f, w * 0.20f),
            style = Stroke(width = w * 0.085f)
        )

        // Deep slate optical ring
        drawCircle(
            color = ringColor,
            radius = w * 0.19f,
            center = Offset(w * 0.5f, h * 0.5f),
            style = Stroke(width = w * 0.078f)
        )

        // Luminous sky-cyan center sensor dot
        drawCircle(
            color = dotColor.copy(alpha = 0.28f),
            radius = w * 0.11f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
        drawCircle(
            color = dotColor,
            radius = w * 0.062f,
            center = Offset(w * 0.5f, h * 0.5f)
        )
    }
}

/**
 * Luminous frosted pearl-glass canvas with soft ambient sky/indigo light blooms (cached via drawWithCache).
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
            .drawWithCache {
                val bgBrush = Brush.verticalGradient(
                    colors = listOf(tokens.bgStart, tokens.bgMid, tokens.bgEnd)
                )
                val topLeftCenter = Offset(size.width * 0.12f, size.height * 0.08f)
                val topLeftRadius = size.maxDimension * 0.56f
                val orbOne = Brush.radialGradient(
                    colors = listOf(tokens.orbPrimary, Color.Transparent),
                    center = topLeftCenter,
                    radius = topLeftRadius
                )
                val bottomRightCenter = Offset(size.width * 0.90f, size.height * 0.72f)
                val bottomRightRadius = size.maxDimension * 0.60f
                val orbTwo = Brush.radialGradient(
                    colors = listOf(tokens.orbSecondary, Color.Transparent),
                    center = bottomRightCenter,
                    radius = bottomRightRadius
                )
                onDrawBehind {
                    drawRect(brush = bgBrush)
                    drawCircle(brush = orbOne, radius = topLeftRadius, center = topLeftCenter)
                    drawCircle(brush = orbTwo, radius = bottomRightRadius, center = bottomRightCenter)
                }
            }
    ) {
        content()
    }
}

/**
 * Crisp, ultra-fast studio opening reveal (~320ms) featuring the new aperture reticle mark.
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
                animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing)
            )
        }
        delay(110L)
        overlayAlpha.animateTo(
            targetValue = 0f,
            animationSpec = tween(durationMillis = 200, easing = FastOutSlowInEasing)
        )
        showOverlay = false
    }

    Box(modifier = modifier.fillMaxSize()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val p = contentReveal.value
                    alpha = 0.25f + 0.75f * p
                    translationY = (1f - p) * 14f
                }
        ) {
            content()
        }

        if (showOverlay) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = overlayAlpha.value }
                    .background(tokens.bgStart),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.graphicsLayer {
                        val s = 1f + (1f - overlayAlpha.value) * 0.06f
                        scaleX = s
                        scaleY = s
                    }
                ) {
                    DroidCamLogoMark(size = 80.dp, showBorder = true)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            text = "LensLink",
                            style = MaterialTheme.typography.headlineSmall.copy(letterSpacing = (-0.4).sp),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "GLASS WEBCAM STUDIO",
                            style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.6.sp),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

/**
 * Frosted glass card with translucent pearl surface, specular top highlight, and crisp hairline border.
 */
@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 18.dp,
    elevated: Boolean = false,
    accentBorder: Color? = null,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val tokens = LocalDroidCamTokens.current
    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val fillBrush = remember(tokens.glassFill, tokens.glassElevatedFill, tokens.glassHighlight, elevated) {
        val base = if (elevated) tokens.glassElevatedFill else tokens.glassFill
        Brush.verticalGradient(colors = listOf(base, base.copy(alpha = (base.alpha * 0.90f).coerceAtLeast(0.55f))))
    }
    val borderBrush = remember(tokens.glassBorderTop, tokens.glassBorderBottom, accentBorder) {
        if (accentBorder != null) {
            Brush.verticalGradient(listOf(accentBorder.copy(alpha = 0.85f), accentBorder.copy(alpha = 0.45f)))
        } else {
            Brush.verticalGradient(listOf(tokens.glassBorderTop, tokens.glassBorderBottom))
        }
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
            .background(fillBrush, shape)
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .padding(contentPadding),
        content = content
    )
}

/**
 * Minimalist precision L-corner viewfinder guide frame.
 */
@Composable
fun ViewfinderCornerFrame(
    isLive: Boolean,
    modifier: Modifier = Modifier
) {
    val frameColor by animateColorAsState(
        targetValue = if (isLive) StatusEmerald.copy(alpha = 0.9f) else Color.White.copy(alpha = 0.36f),
        animationSpec = tween(200),
        label = "reticle_color"
    )
    Canvas(modifier = modifier.fillMaxSize()) {
        val inset = 14.dp.toPx()
        val arm = 14.dp.toPx()
        val stroke = 1.75.dp.toPx()
        val w = size.width
        val h = size.height

        drawLine(frameColor, Offset(inset, inset), Offset(inset + arm, inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(inset, inset), Offset(inset, inset + arm), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(w - inset - arm, inset), Offset(w - inset, inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(w - inset, inset), Offset(w - inset, inset + arm), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(inset, h - inset - arm), Offset(inset, h - inset), stroke, StrokeCap.Round)
        drawLine(frameColor, Offset(inset, h - inset), Offset(inset + arm, h - inset), stroke, StrokeCap.Round)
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
            StreamConnectionState.IDLE -> Color.White.copy(alpha = 0.65f)
        },
        label = "status_color"
    )

    val isAnimated = connectionState != StreamConnectionState.IDLE &&
        connectionState != StreamConnectionState.ERROR

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(8.dp),
        color = tokens.hudFill,
        border = BorderStroke(1.dp, tokens.hudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (isAnimated) {
                val infiniteTransition = rememberInfiniteTransition(label = "pulse")
                val pulseAlpha by infiniteTransition.animateFloat(
                    initialValue = 0.35f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(
                        animation = tween(700, easing = FastOutSlowInEasing),
                        repeatMode = RepeatMode.Reverse
                    ),
                    label = "pulse_alpha"
                )
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .graphicsLayer { alpha = pulseAlpha }
                        .background(dotColor, CircleShape)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .background(dotColor, CircleShape)
                )
            }
            Text(
                text = "${connectionState.label.uppercase()} · ${mode.label.uppercase()}",
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
        }
    }
}

/**
 * Razor-sharp segmented selector for Wi-Fi, USB, and Bluetooth modes.
 */
@Composable
fun ConnectionModeSelector(
    selectedMode: ConnectionMode,
    onModeSelected: (ConnectionMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalDroidCamTokens.current
    val outerShape = RoundedCornerShape(13.dp)
    val pillShape = RoundedCornerShape(10.dp)
    val selectedIdx = ConnectionMode.entries.indexOf(selectedMode).coerceAtLeast(0)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .clip(outerShape)
            .background(tokens.glassFill, outerShape)
            .border(1.dp, tokens.glassBorderTop, outerShape)
            .padding(3.dp)
    ) {
        val segmentWidth = maxWidth / ConnectionMode.entries.size
        val indicatorIndex by animateFloatAsState(
            targetValue = selectedIdx.toFloat(),
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioNoBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "mode_pill_index"
        )

        Box(
            modifier = Modifier
                .width(segmentWidth)
                .height(48.dp)
                .graphicsLayer {
                    translationX = size.width * indicatorIndex
                }
                .background(
                    if (tokens.isDark) tokens.accentStart.copy(alpha = 0.24f) else Color.White,
                    pillShape
                )
                .border(
                    1.dp,
                    if (tokens.isDark) tokens.accentStart.copy(alpha = 0.55f) else tokens.accentStart.copy(alpha = 0.30f),
                    pillShape
                )
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            ConnectionMode.entries.forEach { mode ->
                val selected = mode == selectedMode
                val icon: ImageVector = when (mode) {
                    ConnectionMode.WIFI -> Icons.Rounded.Wifi
                    ConnectionMode.USB -> Icons.Rounded.Usb
                    ConnectionMode.BLUETOOTH -> Icons.Rounded.Bluetooth
                }
                val contentTint by animateColorAsState(
                    targetValue = when {
                        selected -> tokens.accentStart
                        else -> MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = tween(160),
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
                            modifier = Modifier.size(16.dp)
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

/**
 * Luminous Electric Cobalt -> Sky Cyan frosted glass primary action button.
 */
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
        targetValue = if (isActiveStreaming) 0.992f else 1f,
        animationSpec = spring(),
        label = "btn_scale"
    )
    val shape = remember { RoundedCornerShape(14.dp) }
    val bgBrush = remember(isActiveStreaming, tokens.accentStart, tokens.accentEnd) {
        if (isActiveStreaming) {
            Brush.horizontalGradient(listOf(StatusCoral, Color(0xFFDC2626)))
        } else {
            Brush.horizontalGradient(listOf(tokens.accentStart, tokens.accentEnd))
        }
    }

    Button(
        onClick = onClick,
        modifier = modifier
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .height(52.dp)
            .clip(shape)
            .background(bgBrush, shape)
            .border(1.dp, Color.White.copy(alpha = 0.28f), shape)
            .testTag(testTag),
        shape = shape,
        elevation = ButtonDefaults.buttonElevation(defaultElevation = 0.dp, pressedElevation = 0.dp),
        colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent, contentColor = Color.White),
        contentPadding = PaddingValues(horizontal = 20.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(9.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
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
            delay(1300L)
            focusReticle = null
        }
    }

    val latestZoom by rememberUpdatedState(currentZoom)
    val latestMinZoom by rememberUpdatedState(minZoom)
    val latestMaxZoom by rememberUpdatedState(maxZoom)
    val latestOnPinchZoom by rememberUpdatedState(onPinchZoom)

    Box(
        modifier = modifier
            .pointerInput(Unit) {
                detectTransformGestures { _, _, zoom, _ ->
                    if (zoom != 1f) {
                        latestOnPinchZoom((latestZoom * zoom).coerceIn(latestMinZoom, latestMaxZoom))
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
                            colors = listOf(Color.Transparent, tokens.accentStart.copy(alpha = 0.25f))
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
                                (pt.first - 24.dp.toPx()).roundToInt(),
                                (pt.second - 24.dp.toPx()).roundToInt()
                            )
                        }
                        .size(48.dp)
                        .border(1.5.dp, tokens.accentStart, RoundedCornerShape(8.dp))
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
        shape = RoundedCornerShape(7.dp),
        color = tokens.hudFill,
        border = BorderStroke(1.dp, tokens.hudBorder)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(4.5.dp)
                    .background(accentColor, CircleShape)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                color = Color.White
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.58f)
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
    val shape = RoundedCornerShape(10.dp)
    val swatch = themeSwatchColor(preference)

    Row(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(
                if (selected) tokens.accentStart.copy(alpha = 0.14f) else tokens.glassFill,
                shape
            )
            .border(
                width = 1.dp,
                color = if (selected) tokens.accentStart else tokens.glassBorderTop,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(swatch, CircleShape)
                .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape)
        )
        Text(
            text = preference.displayName,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) tokens.accentStart else MaterialTheme.colorScheme.onSurface
        )
    }
}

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
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(shape)
            .background(activeTokens.glassFill, shape)
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) activeTokens.accentStart else activeTokens.glassBorderTop,
                shape = shape
            )
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(previewTokens.bgStart)
                .border(1.dp, previewTokens.glassBorderTop, RoundedCornerShape(8.dp))
                .padding(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(0.72f)
                    .fillMaxHeight()
                    .background(previewTokens.glassElevatedFill, RoundedCornerShape(5.dp))
                    .border(0.8.dp, previewTokens.glassBorderTop, RoundedCornerShape(5.dp))
            )
            Box(
                modifier = Modifier
                    .size(11.dp)
                    .align(Alignment.CenterEnd)
                    .background(previewTokens.accentStart, CircleShape)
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
                        .size(16.dp)
                        .background(activeTokens.accentStart, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(11.dp)
                    )
                }
            }
        }
    }
}

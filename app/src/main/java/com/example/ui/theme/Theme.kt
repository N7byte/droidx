package com.example.ui.theme

import android.app.Activity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemePreference(val displayName: String) {
    NIGHT("Night"),
    LIGHT("Light"),
    CREAM("Cream"),
    BLUSH("Blush"),
    MINT("Mint"),
    SYSTEM("System");

    companion object {
        fun fromStored(raw: String?): ThemePreference {
            if (raw.equals("DARK", ignoreCase = true)) return NIGHT
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NIGHT
        }
    }
}

@Immutable
data class DroidCamThemeTokens(
    val isDark: Boolean,
    val themeName: String,
    val bgStart: Color,
    val bgMid: Color,
    val bgEnd: Color,
    val orbPrimary: Color,
    val orbSecondary: Color,
    val glassFill: Color,
    val glassElevatedFill: Color,
    val glassHighlight: Color,
    val glassBorderTop: Color,
    val glassBorderBottom: Color,
    val divider: Color,
    val hudFill: Color,
    val hudBorder: Color,
    val accentStart: Color,
    val accentEnd: Color,
    val swatchColor: Color
)

val LocalDroidCamTokens = staticCompositionLocalOf {
    buildThemeTokens(ThemePreference.NIGHT, systemDark = true)
}

private val NightColorScheme = darkColorScheme(
    primary = NightAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1D366B),
    onPrimaryContainer = Color(0xFFDBEAFE),
    secondary = NightAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF39206E),
    onSecondaryContainer = Color(0xFFEDE9FE),
    tertiary = NightTertiary,
    onTertiary = Color(0xFF042F2E),
    background = NightBgStart,
    onBackground = NightTextPrimary,
    surface = NightSurface,
    onSurface = NightTextPrimary,
    surfaceVariant = NightSurfaceElevated,
    onSurfaceVariant = NightTextSecondary,
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurfaceElevated,
    surfaceContainerHigh = Color(0xFF232C44),
    outline = Color(0xFF33415C),
    outlineVariant = Color(0xFF1E2638),
    error = StatusCoral,
    onError = Color.White,
    errorContainer = StatusCoralContainer,
    onErrorContainer = Color(0xFFFEE2E2)
)

private val LightColorScheme = lightColorScheme(
    primary = LightAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBEAFE),
    onPrimaryContainer = Color(0xFF1E3A8A),
    secondary = LightAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE0E7FF),
    onSecondaryContainer = Color(0xFF312E81),
    tertiary = LightTertiary,
    onTertiary = Color.White,
    background = LightBgStart,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLow = LightSurface,
    surfaceContainer = LightSurfaceElevated,
    surfaceContainerHigh = Color(0xFFE4ECF9),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val CreamColorScheme = lightColorScheme(
    primary = CreamAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE6D2),
    onPrimaryContainer = Color(0xFF5A2B0C),
    secondary = CreamAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFFEF0D1),
    onSecondaryContainer = Color(0xFF6B3B05),
    tertiary = CreamTertiary,
    onTertiary = Color.White,
    background = CreamBgStart,
    onBackground = CreamTextPrimary,
    surface = CreamSurface,
    onSurface = CreamTextPrimary,
    surfaceVariant = CreamSurfaceElevated,
    onSurfaceVariant = CreamTextSecondary,
    surfaceContainerLow = CreamSurface,
    surfaceContainer = CreamSurfaceElevated,
    surfaceContainerHigh = Color(0xFFEFE4D0),
    outline = Color(0xFFD9CBB3),
    outlineVariant = Color(0xFFEAE0CE),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val BlushColorScheme = lightColorScheme(
    primary = BlushAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFDE0EA),
    onPrimaryContainer = Color(0xFF6B1536),
    secondary = BlushAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF3E8FF),
    onSecondaryContainer = Color(0xFF4C1D95),
    tertiary = BlushTertiary,
    onTertiary = Color.White,
    background = BlushBgStart,
    onBackground = BlushTextPrimary,
    surface = BlushSurface,
    onSurface = BlushTextPrimary,
    surfaceVariant = BlushSurfaceElevated,
    onSurfaceVariant = BlushTextSecondary,
    surfaceContainerLow = BlushSurface,
    surfaceContainer = BlushSurfaceElevated,
    surfaceContainerHigh = Color(0xFFF6DDE6),
    outline = Color(0xFFE5C5D1),
    outlineVariant = Color(0xFFF2DCE4),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val MintColorScheme = lightColorScheme(
    primary = MintAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCCFBF1),
    onPrimaryContainer = Color(0xFF115E59),
    secondary = MintAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF065F46),
    tertiary = MintTertiary,
    onTertiary = Color.White,
    background = MintBgStart,
    onBackground = MintTextPrimary,
    surface = MintSurface,
    onSurface = MintTextPrimary,
    surfaceVariant = MintSurfaceElevated,
    onSurfaceVariant = MintTextSecondary,
    surfaceContainerLow = MintSurface,
    surfaceContainer = MintSurfaceElevated,
    surfaceContainerHigh = Color(0xFFD4EEE3),
    outline = Color(0xFFB7DEC8),
    outlineVariant = Color(0xFFD5ECE0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

fun themeSwatchColor(pref: ThemePreference): Color = when (pref) {
    ThemePreference.NIGHT -> Color(0xFF121827)
    ThemePreference.LIGHT -> Color(0xFFE8EFFA)
    ThemePreference.CREAM -> Color(0xFFF2DEC2)
    ThemePreference.BLUSH -> Color(0xFFF7CBD9)
    ThemePreference.MINT -> Color(0xFFC7EFE0)
    ThemePreference.SYSTEM -> Color(0xFF64748B)
}

fun buildThemeTokens(preference: ThemePreference, systemDark: Boolean): DroidCamThemeTokens {
    val resolved = if (preference == ThemePreference.SYSTEM) {
        if (systemDark) ThemePreference.NIGHT else ThemePreference.LIGHT
    } else {
        preference
    }

    return when (resolved) {
        ThemePreference.NIGHT -> DroidCamThemeTokens(
            isDark = true,
            themeName = "Night",
            bgStart = NightBgStart,
            bgMid = NightBgMid,
            bgEnd = NightBgEnd,
            orbPrimary = NightAccentPrimary.copy(alpha = 0.24f),
            orbSecondary = NightAccentSecondary.copy(alpha = 0.20f),
            glassFill = Color(0xFF141B2D).copy(alpha = 0.72f),
            glassElevatedFill = Color(0xFF1C263E).copy(alpha = 0.84f),
            glassHighlight = Color.White.copy(alpha = 0.06f),
            glassBorderTop = Color.White.copy(alpha = 0.20f),
            glassBorderBottom = Color.White.copy(alpha = 0.05f),
            divider = Color.White.copy(alpha = 0.08f),
            hudFill = Color.Black.copy(alpha = 0.56f),
            hudBorder = Color.White.copy(alpha = 0.18f),
            accentStart = NightAccentPrimary,
            accentEnd = NightAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.NIGHT)
        )

        ThemePreference.LIGHT -> DroidCamThemeTokens(
            isDark = false,
            themeName = "Light",
            bgStart = LightBgStart,
            bgMid = LightBgMid,
            bgEnd = LightBgEnd,
            orbPrimary = LightAccentPrimary.copy(alpha = 0.15f),
            orbSecondary = LightAccentSecondary.copy(alpha = 0.13f),
            glassFill = Color.White.copy(alpha = 0.72f),
            glassElevatedFill = Color.White.copy(alpha = 0.90f),
            glassHighlight = Color.White.copy(alpha = 0.96f),
            glassBorderTop = Color.White.copy(alpha = 0.98f),
            glassBorderBottom = LightAccentPrimary.copy(alpha = 0.16f),
            divider = Color(0xFF0F172A).copy(alpha = 0.07f),
            hudFill = Color(0xFF0F172A).copy(alpha = 0.64f),
            hudBorder = Color.White.copy(alpha = 0.24f),
            accentStart = LightAccentPrimary,
            accentEnd = LightAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.LIGHT)
        )

        ThemePreference.CREAM -> DroidCamThemeTokens(
            isDark = false,
            themeName = "Cream",
            bgStart = CreamBgStart,
            bgMid = CreamBgMid,
            bgEnd = CreamBgEnd,
            orbPrimary = CreamAccentPrimary.copy(alpha = 0.17f),
            orbSecondary = CreamAccentSecondary.copy(alpha = 0.15f),
            glassFill = Color(0xFFFFFDF9).copy(alpha = 0.72f),
            glassElevatedFill = Color(0xFFFFFBF3).copy(alpha = 0.90f),
            glassHighlight = Color.White.copy(alpha = 0.92f),
            glassBorderTop = Color.White.copy(alpha = 0.95f),
            glassBorderBottom = CreamAccentPrimary.copy(alpha = 0.19f),
            divider = CreamTextPrimary.copy(alpha = 0.08f),
            hudFill = Color(0xFF2B211A).copy(alpha = 0.66f),
            hudBorder = Color(0xFFFFF8EC).copy(alpha = 0.24f),
            accentStart = CreamAccentPrimary,
            accentEnd = CreamAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.CREAM)
        )

        ThemePreference.BLUSH -> DroidCamThemeTokens(
            isDark = false,
            themeName = "Blush",
            bgStart = BlushBgStart,
            bgMid = BlushBgMid,
            bgEnd = BlushBgEnd,
            orbPrimary = BlushAccentPrimary.copy(alpha = 0.17f),
            orbSecondary = BlushAccentSecondary.copy(alpha = 0.13f),
            glassFill = Color(0xFFFFFAFC).copy(alpha = 0.72f),
            glassElevatedFill = Color(0xFFFFF5F8).copy(alpha = 0.90f),
            glassHighlight = Color.White.copy(alpha = 0.94f),
            glassBorderTop = Color.White.copy(alpha = 0.96f),
            glassBorderBottom = BlushAccentPrimary.copy(alpha = 0.19f),
            divider = BlushTextPrimary.copy(alpha = 0.08f),
            hudFill = Color(0xFF2E1822).copy(alpha = 0.66f),
            hudBorder = Color.White.copy(alpha = 0.24f),
            accentStart = BlushAccentPrimary,
            accentEnd = BlushAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.BLUSH)
        )

        ThemePreference.MINT -> DroidCamThemeTokens(
            isDark = false,
            themeName = "Mint",
            bgStart = MintBgStart,
            bgMid = MintBgMid,
            bgEnd = MintBgEnd,
            orbPrimary = MintAccentPrimary.copy(alpha = 0.17f),
            orbSecondary = MintAccentSecondary.copy(alpha = 0.15f),
            glassFill = Color(0xFFF9FFFC).copy(alpha = 0.72f),
            glassElevatedFill = Color(0xFFF3FDF8).copy(alpha = 0.90f),
            glassHighlight = Color.White.copy(alpha = 0.94f),
            glassBorderTop = Color.White.copy(alpha = 0.96f),
            glassBorderBottom = MintAccentPrimary.copy(alpha = 0.19f),
            divider = MintTextPrimary.copy(alpha = 0.08f),
            hudFill = Color(0xFF102A23).copy(alpha = 0.66f),
            hudBorder = Color.White.copy(alpha = 0.24f),
            accentStart = MintAccentPrimary,
            accentEnd = MintAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.MINT)
        )

        ThemePreference.SYSTEM -> buildThemeTokens(ThemePreference.NIGHT, systemDark)
    }
}

val DroidCamXShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Composable
fun DroidCamXTheme(
    themePreference: ThemePreference = ThemePreference.NIGHT,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val resolved = if (themePreference == ThemePreference.SYSTEM) {
        if (systemDark) ThemePreference.NIGHT else ThemePreference.LIGHT
    } else {
        themePreference
    }

    val rawTokens = buildThemeTokens(resolved, systemDark)
    val animSpec = tween<Color>(durationMillis = 280)

    val animatedTokens = DroidCamThemeTokens(
        isDark = rawTokens.isDark,
        themeName = rawTokens.themeName,
        bgStart = animateColorAsState(rawTokens.bgStart, animSpec, label = "bgStart").value,
        bgMid = animateColorAsState(rawTokens.bgMid, animSpec, label = "bgMid").value,
        bgEnd = animateColorAsState(rawTokens.bgEnd, animSpec, label = "bgEnd").value,
        orbPrimary = animateColorAsState(rawTokens.orbPrimary, animSpec, label = "orbPrimary").value,
        orbSecondary = animateColorAsState(rawTokens.orbSecondary, animSpec, label = "orbSecondary").value,
        glassFill = animateColorAsState(rawTokens.glassFill, animSpec, label = "glassFill").value,
        glassElevatedFill = animateColorAsState(rawTokens.glassElevatedFill, animSpec, label = "glassElevated").value,
        glassHighlight = animateColorAsState(rawTokens.glassHighlight, animSpec, label = "glassHighlight").value,
        glassBorderTop = animateColorAsState(rawTokens.glassBorderTop, animSpec, label = "borderTop").value,
        glassBorderBottom = animateColorAsState(rawTokens.glassBorderBottom, animSpec, label = "borderBot").value,
        divider = animateColorAsState(rawTokens.divider, animSpec, label = "divider").value,
        hudFill = rawTokens.hudFill,
        hudBorder = rawTokens.hudBorder,
        accentStart = animateColorAsState(rawTokens.accentStart, animSpec, label = "accentStart").value,
        accentEnd = animateColorAsState(rawTokens.accentEnd, animSpec, label = "accentEnd").value,
        swatchColor = rawTokens.swatchColor
    )

    val colorScheme = when (resolved) {
        ThemePreference.NIGHT -> NightColorScheme
        ThemePreference.LIGHT -> LightColorScheme
        ThemePreference.CREAM -> CreamColorScheme
        ThemePreference.BLUSH -> BlushColorScheme
        ThemePreference.MINT -> MintColorScheme
        ThemePreference.SYSTEM -> NightColorScheme
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !rawTokens.isDark
                    isAppearanceLightNavigationBars = !rawTokens.isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalDroidCamTokens provides animatedTokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DroidCamXTypography,
            shapes = DroidCamXShapes,
            content = content
        )
    }
}

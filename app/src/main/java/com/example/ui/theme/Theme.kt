package com.example.ui.theme

import android.app.Activity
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat

enum class ThemePreference(val displayName: String) {
    NIGHT("Obsidian"),
    LIGHT("Pearl Glass"),
    CREAM("Cream"),
    BLUSH("Blush"),
    MINT("Mint"),
    SYSTEM("System");

    companion object {
        fun fromStored(raw: String?): ThemePreference {
            if (raw.equals("DARK", ignoreCase = true)) return NIGHT
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: LIGHT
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
    buildThemeTokens(ThemePreference.LIGHT, systemDark = false)
}

private val NightColorScheme = darkColorScheme(
    primary = NightAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2D1912),
    onPrimaryContainer = Color(0xFFFFD8CC),
    secondary = NightAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF22252D),
    onSecondaryContainer = Color(0xFFE4E7EC),
    tertiary = NightTertiary,
    onTertiary = Color(0xFF052010),
    background = NightBgStart,
    onBackground = NightTextPrimary,
    surface = NightSurface,
    onSurface = NightTextPrimary,
    surfaceVariant = NightSurfaceElevated,
    onSurfaceVariant = NightTextSecondary,
    surfaceContainerLow = NightSurface,
    surfaceContainer = NightSurfaceElevated,
    surfaceContainerHigh = Color(0xFF22262F),
    outline = Color(0xFF2B303B),
    outlineVariant = Color(0xFF1F232C),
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
    secondaryContainer = Color(0xFFE0F2FE),
    onSecondaryContainer = Color(0xFF0C4A6E),
    tertiary = LightTertiary,
    onTertiary = Color.White,
    background = LightBgStart,
    onBackground = LightTextPrimary,
    surface = LightSurface,
    onSurface = LightTextPrimary,
    surfaceVariant = LightSurfaceElevated,
    onSurfaceVariant = LightTextSecondary,
    surfaceContainerLow = Color(0xDFFFFFFF),
    surfaceContainer = Color(0xECFFFFFF),
    surfaceContainerHigh = Color(0xFFF1F5FD),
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
    primaryContainer = Color(0xFFF7E4D8),
    onPrimaryContainer = Color(0xFF5A250E),
    secondary = CreamAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFEEE6D8),
    onSecondaryContainer = Color(0xFF3E3228),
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
    surfaceContainerHigh = Color(0xFFECE4D6),
    outline = Color(0xFFD9CFC0),
    outlineVariant = Color(0xFFEAE2D4),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val BlushColorScheme = lightColorScheme(
    primary = BlushAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFF9DFE8),
    onPrimaryContainer = Color(0xFF611632),
    secondary = BlushAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF0E4E9),
    onSecondaryContainer = Color(0xFF3C252F),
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
    surfaceContainerHigh = Color(0xFFEEE0E6),
    outline = Color(0xFFDFCAD3),
    outlineVariant = Color(0xFFEDE0E6),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val MintColorScheme = lightColorScheme(
    primary = MintAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFD4EFEA),
    onPrimaryContainer = Color(0xFF0A433E),
    secondary = MintAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDFECE7),
    onSecondaryContainer = Color(0xFF1F3832),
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
    surfaceContainerHigh = Color(0xFFDDECE6),
    outline = Color(0xFFBDD4CC),
    outlineVariant = Color(0xFFDAE8E2),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

fun themeSwatchColor(pref: ThemePreference): Color = when (pref) {
    ThemePreference.NIGHT -> Color(0xFF0F172A)
    ThemePreference.LIGHT -> Color(0xFFFFFFFF)
    ThemePreference.CREAM -> Color(0xFFF3E7D3)
    ThemePreference.BLUSH -> Color(0xFFF7D6E4)
    ThemePreference.MINT -> Color(0xFFC8EFE3)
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
            themeName = "Obsidian",
            bgStart = NightBgStart,
            bgMid = NightBgMid,
            bgEnd = NightBgEnd,
            orbPrimary = Color(0xFF3B82F6).copy(alpha = 0.20f),
            orbSecondary = Color(0xFF38BDF8).copy(alpha = 0.14f),
            glassFill = NightSurface,
            glassElevatedFill = NightSurfaceElevated,
            glassHighlight = Color.White.copy(alpha = 0.08f),
            glassBorderTop = Color.White.copy(alpha = 0.22f),
            glassBorderBottom = Color.White.copy(alpha = 0.07f),
            divider = Color.White.copy(alpha = 0.10f),
            hudFill = Color(0xBF0B1220),
            hudBorder = Color.White.copy(alpha = 0.20f),
            accentStart = NightAccentPrimary,
            accentEnd = NightAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.NIGHT)
        )

        ThemePreference.LIGHT -> DroidCamThemeTokens(
            isDark = false,
            themeName = "Pearl Glass",
            bgStart = LightBgStart,
            bgMid = LightBgMid,
            bgEnd = LightBgEnd,
            orbPrimary = Color(0xFF60A5FA).copy(alpha = 0.22f),
            orbSecondary = Color(0xFFA5B4FC).copy(alpha = 0.20f),
            glassFill = LightSurface,
            glassElevatedFill = LightSurfaceElevated,
            glassHighlight = Color.White.copy(alpha = 0.92f),
            glassBorderTop = Color.White.copy(alpha = 0.95f),
            glassBorderBottom = Color(0xFFCBD5E1).copy(alpha = 0.65f),
            divider = Color(0xFF0F172A).copy(alpha = 0.08f),
            hudFill = Color(0xB80F172A),
            hudBorder = Color.White.copy(alpha = 0.30f),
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
            orbPrimary = Color.White.copy(alpha = 0.35f),
            orbSecondary = CreamAccentPrimary.copy(alpha = 0.05f),
            glassFill = CreamSurface,
            glassElevatedFill = CreamSurfaceElevated,
            glassHighlight = CreamSurface,
            glassBorderTop = Color(0xFFDFD5C6),
            glassBorderBottom = Color(0xFFEAE2D4),
            divider = CreamTextPrimary.copy(alpha = 0.08f),
            hudFill = Color(0xCC211B16),
            hudBorder = Color(0xFFFFF8EC).copy(alpha = 0.22f),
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
            orbPrimary = Color.White.copy(alpha = 0.35f),
            orbSecondary = BlushAccentPrimary.copy(alpha = 0.05f),
            glassFill = BlushSurface,
            glassElevatedFill = BlushSurfaceElevated,
            glassHighlight = BlushSurface,
            glassBorderTop = Color(0xFFE3CED7),
            glassBorderBottom = Color(0xFFEDE0E6),
            divider = BlushTextPrimary.copy(alpha = 0.08f),
            hudFill = Color(0xCC26171E),
            hudBorder = Color.White.copy(alpha = 0.22f),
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
            orbPrimary = Color.White.copy(alpha = 0.35f),
            orbSecondary = MintAccentPrimary.copy(alpha = 0.05f),
            glassFill = MintSurface,
            glassElevatedFill = MintSurfaceElevated,
            glassHighlight = MintSurface,
            glassBorderTop = Color(0xFFC5DDD4),
            glassBorderBottom = Color(0xFFD9EAE3),
            divider = MintTextPrimary.copy(alpha = 0.08f),
            hudFill = Color(0xCC10221E),
            hudBorder = Color.White.copy(alpha = 0.22f),
            accentStart = MintAccentPrimary,
            accentEnd = MintAccentSecondary,
            swatchColor = themeSwatchColor(ThemePreference.MINT)
        )

        ThemePreference.SYSTEM -> buildThemeTokens(ThemePreference.LIGHT, systemDark)
    }
}

val DroidCamXShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(26.dp)
)

@Composable
fun DroidCamXTheme(
    themePreference: ThemePreference = ThemePreference.LIGHT,
    content: @Composable () -> Unit
) {
    val systemDark = isSystemInDarkTheme()
    val resolved = if (themePreference == ThemePreference.SYSTEM) {
        if (systemDark) ThemePreference.NIGHT else ThemePreference.LIGHT
    } else {
        themePreference
    }

    val tokens = remember(resolved, systemDark) {
        buildThemeTokens(resolved, systemDark)
    }

    val colorScheme = remember(resolved) {
        when (resolved) {
            ThemePreference.NIGHT -> NightColorScheme
            ThemePreference.LIGHT -> LightColorScheme
            ThemePreference.CREAM -> CreamColorScheme
            ThemePreference.BLUSH -> BlushColorScheme
            ThemePreference.MINT -> MintColorScheme
            ThemePreference.SYSTEM -> NightColorScheme
        }
    }

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !tokens.isDark
                    isAppearanceLightNavigationBars = !tokens.isDark
                }
            }
        }
    }

    CompositionLocalProvider(LocalDroidCamTokens provides tokens) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = DroidCamXTypography,
            shapes = DroidCamXShapes,
            content = content
        )
    }
}

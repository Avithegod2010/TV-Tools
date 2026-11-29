package com.tvtools.app.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.tvtools.app.data.Accent
import com.tvtools.app.data.AppSettings
import com.tvtools.app.data.ColorBlindMode
import com.tvtools.app.data.ThemeMode

val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalExpressiveShapes = staticCompositionLocalOf { true }

// ---------------- shared neutrals ----------------
private val Ink = Color(0xFF171B16)
private val InkDark = Color(0xFFE2E4DE)
private val Red40 = Color(0xFFBA1A1A)
private val Red90 = Color(0xFFFFDAD6)
private val Red80Dark = Color(0xFFFFB4AB)
private val Red30Dark = Color(0xFF93000A)

private fun lightScheme(
    primary: Color,
    onPrimary: Color = Color.White,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondaryContainer: Color,
    background: Color,
): ColorScheme = lightColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = lerp(Color(0xFF49544B), primary, 0.24f),
    onSecondary = Color.White,
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = lerp(Ink, onPrimaryContainer, 0.4f),
    tertiary = Color(0xFF39656B),
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFBCEBF1),
    onTertiaryContainer = Color(0xFF001F23),
    error = Red40,
    errorContainer = Red90,
    background = background,
    onBackground = Ink,
    surface = background,
    onSurface = Ink,
    surfaceVariant = lerp(background, primary, 0.14f),
    onSurfaceVariant = Color(0xFF43483F),
    outline = lerp(Color(0xFF73796F), primary, 0.19f),
    outlineVariant = lerp(background, primary, 0.25f),
    surfaceTint = primary,
    surfaceBright = background,
    surfaceDim = lerp(background, primary, 0.19f),
    surfaceContainerLowest = lerp(background, Color.White, 0.78f),
    surfaceContainerLow = lerp(background, primary, 0.035f),
    surfaceContainer = lerp(background, primary, 0.065f),
    surfaceContainerHigh = lerp(background, primary, 0.105f),
    surfaceContainerHighest = lerp(background, primary, 0.145f),
    inverseSurface = Color(0xFF2D322C),
    inverseOnSurface = Color(0xFFEEF2EA),
    inversePrimary = primaryContainer,
)

private fun darkScheme(
    primary: Color,
    onPrimary: Color,
    primaryContainer: Color,
    onPrimaryContainer: Color,
    secondaryContainer: Color,
    background: Color = Color(0xFF10140F),
): ColorScheme = darkColorScheme(
    primary = primary,
    onPrimary = onPrimary,
    primaryContainer = primaryContainer,
    onPrimaryContainer = onPrimaryContainer,
    secondary = lerp(Color(0xFFC3CCC0), primary, 0.3f),
    onSecondary = Color(0xFF243424),
    secondaryContainer = secondaryContainer,
    onSecondaryContainer = lerp(InkDark, onPrimaryContainer, 0.45f),
    tertiary = Color(0xFFA1CED4),
    onTertiary = Color(0xFF00363C),
    tertiaryContainer = Color(0xFF1F4D53),
    onTertiaryContainer = Color(0xFFBCEBF1),
    error = Red80Dark,
    errorContainer = Red30Dark,
    background = background,
    onBackground = InkDark,
    surface = background,
    onSurface = InkDark,
    surfaceVariant = lerp(background, primary, 0.21f),
    onSurfaceVariant = Color(0xFFC2C9BD),
    outline = lerp(Color(0xFF8C9389), primary, 0.12f),
    outlineVariant = lerp(background, primary, 0.31f),
    surfaceTint = primary,
    surfaceBright = lerp(background, primary, 0.18f),
    surfaceDim = background,
    surfaceContainerLowest = lerp(background, Color.Black, 0.32f),
    surfaceContainerLow = lerp(background, primary, 0.055f),
    surfaceContainer = lerp(background, primary, 0.085f),
    surfaceContainerHigh = lerp(background, primary, 0.12f),
    surfaceContainerHighest = lerp(background, primary, 0.165f),
    inverseSurface = InkDark,
    inverseOnSurface = Color(0xFF2D322C),
    inversePrimary = primary,
)

/** Build a palette from an arbitrary seed color (used by "Match TV colors"). */
private fun seedScheme(seedArgb: Int, dark: Boolean): ColorScheme {
    val hsv = FloatArray(3)
    android.graphics.Color.colorToHSV(seedArgb, hsv)
    fun hsvColor(h: Float, s: Float, v: Float) =
        Color(android.graphics.Color.HSVToColor(floatArrayOf(h, s.coerceIn(0f, 1f), v.coerceIn(0f, 1f))))

    return if (dark) darkScheme(
        primary = hsvColor(hsv[0], 0.45f, 0.95f),
        onPrimary = hsvColor(hsv[0], 0.8f, 0.15f),
        primaryContainer = hsvColor(hsv[0], 0.65f, 0.30f),
        onPrimaryContainer = hsvColor(hsv[0], 0.25f, 0.97f),
        secondaryContainer = hsvColor(hsv[0], 0.22f, 0.24f),
        background = Color(0xFF101410),
    ) else lightScheme(
        primary = hsvColor(hsv[0], 0.78f, 0.42f),
        primaryContainer = hsvColor(hsv[0], 0.42f, 0.92f),
        onPrimaryContainer = hsvColor(hsv[0], 0.85f, 0.18f),
        secondaryContainer = hsvColor(hsv[0], 0.22f, 0.91f),
        background = Color(0xFFF8FAF7),
    )
}

private fun accentScheme(
    accent: Accent,
    dark: Boolean,
    tvColor: Int,
): ColorScheme = when (accent) {
    Accent.TV -> seedScheme(tvColor, dark)

    Accent.DYNAMIC, Accent.GREEN -> if (dark) darkScheme(
        primary = Color(0xFF86DA96),
        onPrimary = Color(0xFF002106),
        primaryContainer = Color(0xFF0D5320),
        onPrimaryContainer = Color(0xFFA2F6B0),
        secondaryContainer = Color(0xFF3A4B39),
    ) else lightScheme(
        primary = Color(0xFF166D32),
        primaryContainer = Color(0xFFA2F6B0),
        onPrimaryContainer = Color(0xFF063911),
        secondaryContainer = Color(0xFFD4E8D0),
        background = Color(0xFFF6FBF1),
    )

    Accent.BLUE -> if (dark) darkScheme(
        primary = Color(0xFF9CCAFF),
        onPrimary = Color(0xFF003257),
        primaryContainer = Color(0xFF0E4C7E),
        onPrimaryContainer = Color(0xFFD1E4FF),
        secondaryContainer = Color(0xFF34465B),
        background = Color(0xFF101418),
    ) else lightScheme(
        primary = Color(0xFF1565C0),
        primaryContainer = Color(0xFFD1E4FF),
        onPrimaryContainer = Color(0xFF001D36),
        secondaryContainer = Color(0xFFDCE7F5),
        background = Color(0xFFF8FAFD),
    )

    Accent.VIOLET -> if (dark) darkScheme(
        primary = Color(0xFFCFBDFF),
        onPrimary = Color(0xFF36256E),
        primaryContainer = Color(0xFF4D3D86),
        onPrimaryContainer = Color(0xFFE9DDFF),
        secondaryContainer = Color(0xFF4A4458),
        background = Color(0xFF141218),
    ) else lightScheme(
        primary = Color(0xFF6A4CBF),
        primaryContainer = Color(0xFFE9DDFF),
        onPrimaryContainer = Color(0xFF22005D),
        secondaryContainer = Color(0xFFE8DEF8),
        background = Color(0xFFFBF8FF),
    )

    Accent.ORANGE -> if (dark) darkScheme(
        primary = Color(0xFFFFB77C),
        onPrimary = Color(0xFF552100),
        primaryContainer = Color(0xFF7C3E00),
        onPrimaryContainer = Color(0xFFFFDCC2),
        secondaryContainer = Color(0xFF564334),
        background = Color(0xFF17120E),
    ) else lightScheme(
        primary = Color(0xFFB45309),
        primaryContainer = Color(0xFFFFDCC2),
        onPrimaryContainer = Color(0xFF2D1600),
        secondaryContainer = Color(0xFFF5E0D0),
        background = Color(0xFFFFFBF8),
    )
}

private val AppTypography = androidx.compose.material3.Typography(
    headlineMedium = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 30.sp,
        lineHeight = 37.sp,
        letterSpacing = (-0.45).sp,
    ),
    headlineSmall = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 26.sp,
        lineHeight = 33.sp,
        letterSpacing = androidx.compose.ui.unit.TextUnit((-0.3f), androidx.compose.ui.unit.TextUnitType.Sp),
    ),
    titleLarge = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
        fontSize = 21.sp,
    ),
    titleMedium = androidx.compose.ui.text.TextStyle(
        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
        fontSize = 16.sp,
    ),
    labelSmall = androidx.compose.ui.text.TextStyle(
        fontSize = 11.sp,
        letterSpacing = androidx.compose.ui.unit.TextUnit((0.4f), androidx.compose.ui.unit.TextUnitType.Sp),
    ),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(15.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(30.dp),
)

@Composable
internal fun appearanceColorScheme(settings: AppSettings): ColorScheme {
    val dark = when (settings.themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK, ThemeMode.AMOLED -> true
        ThemeMode.AUTO -> {
            val hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY)
            hour < 7 || hour >= 19
        }
    }
    val context = LocalContext.current
    val selectedScheme = if (settings.accent == Accent.DYNAMIC && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        if (dark) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    } else {
        remember(settings.accent, settings.tvColor, dark) { accentScheme(settings.accent, dark, settings.tvColor) }
    }
    val baseScheme = if (settings.themeMode == ThemeMode.AMOLED) selectedScheme.copy(
        background = Color.Black,
        surface = Color.Black,
        surfaceDim = Color.Black,
        surfaceContainerLowest = Color.Black,
        surfaceBright = lerp(Color.Black, selectedScheme.primary, 0.18f),
        surfaceContainerLow = lerp(Color.Black, selectedScheme.primary, 0.06f),
        surfaceContainer = lerp(Color.Black, selectedScheme.primary, 0.09f),
        surfaceContainerHigh = lerp(Color.Black, selectedScheme.primary, 0.13f),
        surfaceContainerHighest = lerp(Color.Black, selectedScheme.primary, 0.17f),
    ) else selectedScheme
    val colorfulScheme = if (settings.colorBlind == ColorBlindMode.OFF) {
        baseScheme
    } else {
        // Blue/orange status colours remain distinguishable for the common
        // red-green colour-vision deficiencies.
        baseScheme.copy(
            error = if (dark) Color(0xFFFFB77C) else Color(0xFFB45309),
            errorContainer = if (dark) Color(0xFF7C3E00) else Color(0xFFFFDCC2),
            onErrorContainer = if (dark) Color(0xFFFFDCC2) else Color(0xFF2D1600),
        )
    }
    return if (settings.highContrast) {
        colorfulScheme.copy(
            outline = colorfulScheme.onSurface.copy(alpha = 0.9f),
            outlineVariant = colorfulScheme.onSurface.copy(alpha = 0.65f),
            onSurfaceVariant = colorfulScheme.onSurface,
        )
    } else colorfulScheme
}

@Composable
fun TvToolsTheme(
    settings: AppSettings = AppSettings(),
    content: @Composable () -> Unit,
) {
    val scheme = appearanceColorScheme(settings)
    val baseDensity = LocalDensity.current
    val scaledDensity = Density(
        density = baseDensity.density * settings.uiDensity.scale,
        fontScale = baseDensity.fontScale * settings.fontScale,
    )

    CompositionLocalProvider(
        LocalDensity provides scaledDensity,
        LocalReducedMotion provides settings.reducedMotion,
        LocalExpressiveShapes provides settings.expressiveShapes,
    ) {
        MaterialTheme(
            colorScheme = scheme,
            typography = AppTypography,
            shapes = if (settings.expressiveShapes) AppShapes else Shapes(),
            content = content,
        )
    }
}

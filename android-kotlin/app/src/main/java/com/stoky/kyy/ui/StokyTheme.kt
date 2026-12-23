package com.stoky.kyy.ui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Motion tokens selaras transitions-polish. */
object StokyMotion {
    const val QUICK = 150
    const val FAST = 250
    const val SLOW = 400
    val SmoothOut = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
}

@Immutable
data class StokySemanticColors(
    val success: Color,
    val successContainer: Color,
    val onSuccessContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val onWarningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val onDangerContainer: Color,
    val info: Color,
    val infoContainer: Color,
    val onInfoContainer: Color,
    val cardBorder: Color,
    val cardSurface: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color,
    val onHero: Color,
    val heroSub: Color,
    val btnGradStart: Color,
    val btnGradEnd: Color,
    val navPillStart: Color,
    val navPillEnd: Color,
    val gridLine: Color,
    val glowPrimary: Color,
    val glowSecondary: Color,
    val softAccentBg: Color,
    val softAccentBorder: Color,
    val navBarBg: Color,
    val brandStart: Color,
    val brandEnd: Color,
    val isDark: Boolean,
    val glassLevel: String,
    val accentHex: String,
    val wasAdjusted: Boolean,
)

val LocalStokyColors = staticCompositionLocalOf {
    buildSemanticColors(dark = true, accentHex = AccentPreset.CYBER.hex, glassLevel = "sedang")
}

private fun buildSemanticColors(dark: Boolean, accentHex: String, glassLevel: String): StokySemanticColors {
    val accent = ColorContrast.resolve(accentHex, dark)
    val baseCardAlpha = when (glassLevel) {
        "tinggi" -> if (dark) 0.72f else 0.78f
        "sedang" -> if (dark) 0.88f else 0.92f
        else -> 1f
    }
    val navAlpha = when (glassLevel) {
        "tinggi" -> if (dark) 0.86f else 0.88f
        "sedang" -> if (dark) 0.96f else 0.96f
        else -> 1f
    }
    val surfaceBase = if (dark) Color(0xFF0F1428) else Color(0xFFFFFFFF)
    return StokySemanticColors(
        success = if (dark) Color(0xFF22C55E) else Color(0xFF059669),
        successContainer = if (dark) Color(0x2222C55E) else Color(0x18059669),
        onSuccessContainer = if (dark) Color(0xFF4ADE80) else Color(0xFF047857),
        warning = if (dark) Color(0xFFF59E0B) else Color(0xFFB45309),
        warningContainer = if (dark) Color(0x22F59E0B) else Color(0x18B45309),
        onWarningContainer = if (dark) Color(0xFFFBBF24) else Color(0xFF92400E),
        danger = if (dark) Color(0xFFFB7185) else Color(0xFFBE123C),
        dangerContainer = if (dark) Color(0x22FB7185) else Color(0x18BE123C),
        onDangerContainer = if (dark) Color(0xFFFDA4AF) else Color(0xFF9F1239),
        info = accent.primary,
        infoContainer = accent.softContainer,
        onInfoContainer = accent.primaryStrong,
        cardBorder = if (glassLevel == "solid") {
            if (dark) Color(0xFF1F2847) else Color(0xFFDFE5F0)
        } else {
            if (dark) Color(0xFF253059) else accent.border
        },
        cardSurface = surfaceBase.copy(alpha = baseCardAlpha),
        heroStart = accent.heroStart,
        heroMid = accent.heroMid,
        heroEnd = accent.heroEnd,
        onHero = Color.White,
        heroSub = Color.White.copy(alpha = 0.82f),
        btnGradStart = accent.gradStart,
        btnGradEnd = accent.gradEnd,
        navPillStart = accent.gradStart,
        navPillEnd = accent.gradEnd,
        gridLine = if (dark) Color(0x0A60A5FA) else Color(0x0A2D4D7E),
        glowPrimary = if (dark) Color(0x2A38BDF8) else accent.primary.copy(alpha = 0.10f),
        glowSecondary = if (dark) Color(0x2E7C3AED) else accent.secondary.copy(alpha = 0.08f),
        softAccentBg = accent.softContainer,
        softAccentBorder = if (dark) Color(0x454F6EFF) else accent.border,
        navBarBg = (if (dark) Color(0xFF0B0F21) else Color(0xFFFFFFFF)).copy(alpha = navAlpha),
        brandStart = Color(0xFF38BDF8),
        brandEnd = Color(0xFF7C3AED),
        isDark = dark,
        glassLevel = glassLevel,
        accentHex = accent.adjustedHex,
        wasAdjusted = accent.wasAdjusted,
    )
}

private val StokyTypography = Typography(
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.5).sp),
    titleLarge = TextStyle(fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.3).sp),
    titleMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.15).sp),
    titleSmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
    bodyLarge = TextStyle(fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 17.sp, fontWeight = FontWeight.Normal),
    labelLarge = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.Bold),
    labelMedium = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 10.sp, lineHeight = 14.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
)

private val StokyShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

object StokyTheme {
    val colors: StokySemanticColors
        @Composable get() = LocalStokyColors.current
}

@Composable
fun StokyTheme(
    darkTheme: Boolean,
    accentHex: String = AccentPreset.CYBER.hex,
    glassLevel: String = "sedang",
    content: @Composable () -> Unit,
) {
    val semantic = buildSemanticColors(darkTheme, accentHex, glassLevel)
    val accent = ColorContrast.resolve(accentHex, darkTheme)
    val scheme = if (darkTheme) {
        darkColorScheme(
            primary = accent.primary,
            onPrimary = Color.White,
            primaryContainer = accent.softContainer,
            onPrimaryContainer = accent.primaryStrong,
            secondary = accent.secondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFF161D38),
            onSecondaryContainer = Color(0xFFC4CEF0),
            tertiary = Color(0xFF38BDF8),
            onTertiary = Color(0xFF070A16),
            tertiaryContainer = Color(0x2238BDF8),
            onTertiaryContainer = Color(0xFF7DD3FC),
            background = Color(0xFF070A16),
            onBackground = Color(0xFFF1F5FF),
            surface = Color(0xFF0C1022),
            onSurface = Color(0xFFF1F5FF),
            surfaceVariant = Color(0xFF141A33),
            onSurfaceVariant = Color(0xFF9AA8CC),
            surfaceContainerLowest = Color(0xFF070A16),
            surfaceContainerLow = Color(0xFF0C1022),
            surfaceContainer = Color(0xFF11162B),
            surfaceContainerHigh = Color(0xFF181F3B),
            surfaceContainerHighest = Color(0xFF212A4E),
            outline = Color(0xFF2E3A66),
            outlineVariant = Color(0xFF1E2646),
            error = Color(0xFFFB7185),
            onError = Color(0xFF070A16),
            errorContainer = Color(0x22FB7185),
            onErrorContainer = Color(0xFFFDA4AF),
        )
    } else {
        lightColorScheme(
            primary = accent.primary,
            onPrimary = accent.onPrimary,
            primaryContainer = accent.softContainer,
            onPrimaryContainer = accent.primaryStrong,
            secondary = accent.secondary,
            onSecondary = Color.White,
            secondaryContainer = Color(0xFFEDF3FA),
            onSecondaryContainer = accent.primaryStrong,
            tertiary = Color(0xFF875700),
            onTertiary = Color.White,
            tertiaryContainer = Color(0x1C9A6700),
            onTertiaryContainer = Color(0xFF875700),
            background = Color(0xFFF4F6FA),
            onBackground = Color(0xFF13243A),
            surface = Color.White,
            onSurface = Color(0xFF13243A),
            surfaceVariant = Color(0xFFF6F8FB),
            onSurfaceVariant = Color(0xFF465A73),
            surfaceContainerLowest = Color.White,
            surfaceContainerLow = Color(0xFFF8FAFC),
            surfaceContainer = Color.White,
            surfaceContainerHigh = Color(0xFFEDF3FA),
            surfaceContainerHighest = Color(0xFFDFE8F1),
            outline = Color(0xFFC8D6E5),
            outlineVariant = Color(0xFFDFE8F1),
            error = Color(0xFFB32F50),
            onError = Color.White,
            errorContainer = Color(0x18B32F50),
            onErrorContainer = Color(0xFFB32F50),
        )
    }
    CompositionLocalProvider(LocalStokyColors provides semantic) {
        MaterialTheme(
            colorScheme = scheme,
            typography = StokyTypography,
            shapes = StokyShapes,
            content = content,
        )
    }
}

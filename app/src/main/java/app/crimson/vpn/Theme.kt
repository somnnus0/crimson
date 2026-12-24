package app.crimson.vpn

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

val AppFontFamily = FontFamily(
    Font(R.font.geologica_regular, FontWeight.Normal),
    Font(R.font.geologica_medium, FontWeight.Medium),
    Font(R.font.geologica_bold, FontWeight.Bold),
)

val MRTTTypography = Typography(
    displayLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 21.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.2.sp),
    bodyMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.15.sp),
    bodySmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.25.sp),
    labelLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.35.sp),
    labelSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
)

data class CrimsonVisualConfig(
    val glassStyle: String = "liquid",  // "liquid", "frosted", "flat"
    val glowLevel: Int = 2,             // 0 = off, 1 = soft, 2 = bright, 3 = neon
    val orbStyle: String = "lens",      // "lens", "rings", "neon"
    val ambientParticles: Boolean = true,
) {
    val glowFactor: Float
        get() = when (glowLevel) {
            0 -> 0f
            1 -> 0.55f
            2 -> 1.0f
            else -> 1.45f
        }
}

val LocalCrimsonVisual = compositionLocalOf { CrimsonVisualConfig() }

data class CrimsonThemeOption(
    val id: String,
    val title: String,
    val swatch: Color,
    val bgSwatch: Color,
    val scheme: ColorScheme,
)

private val CrimsonClassicScheme = darkColorScheme(
    primary = Color(0xFFE50914),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A090F),
    onPrimaryContainer = Color(0xFFFFDAD8),
    secondary = Color(0xFFFF2E43),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF280C11),
    onSecondaryContainer = Color(0xFFFFDAD8),
    tertiary = Color(0xFFFFB74D),
    onTertiary = Color(0xFF241400),
    background = Color(0xFF070507),
    onBackground = Color(0xFFF6F5F8),
    surface = Color(0xFF110D10),
    onSurface = Color(0xFFF6F5F8),
    surfaceContainerLowest = Color(0xFF050406),
    surfaceContainerLow = Color(0xFF0C090C),
    surfaceContainer = Color(0xFF130F12),
    surfaceContainerHigh = Color(0xFF1A1418),
    surfaceContainerHighest = Color(0xFF231B20),
    surfaceVariant = Color(0xFF1B1317),
    onSurfaceVariant = Color(0xFF9A95A0),
    outline = Color(0xFF6E2A33),
    outlineVariant = Color(0xFF30181D),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val AmoledScheme = darkColorScheme(
    primary = Color(0xFFE50914),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2C060A),
    onPrimaryContainer = Color(0xFFFFDAD8),
    secondary = Color(0xFFFF3347),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1D070B),
    onSecondaryContainer = Color(0xFFFFDAD8),
    tertiary = Color(0xFFFFB74D),
    onTertiary = Color(0xFF241400),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF08080A),
    onSurface = Color(0xFFF5F5F7),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF060608),
    surfaceContainer = Color(0xFF0C0C0F),
    surfaceContainerHigh = Color(0xFF131318),
    surfaceContainerHighest = Color(0xFF1B1B22),
    surfaceVariant = Color(0xFF110D0F),
    onSurfaceVariant = Color(0xFF8E8E98),
    outline = Color(0xFF5D232A),
    outlineVariant = Color(0xFF241215),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val NeonRubyScheme = darkColorScheme(
    primary = Color(0xFFFF1744),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3D0614),
    onPrimaryContainer = Color(0xFFFFD8E1),
    secondary = Color(0xFFFF4D73),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2B0813),
    onSecondaryContainer = Color(0xFFFFD8E1),
    tertiary = Color(0xFFFF80AB),
    onTertiary = Color(0xFF2B0613),
    background = Color(0xFF090508),
    onBackground = Color(0xFFF7F2F5),
    surface = Color(0xFF140B10),
    onSurface = Color(0xFFF7F2F5),
    surfaceContainerLowest = Color(0xFF060305),
    surfaceContainerLow = Color(0xFF0F080C),
    surfaceContainer = Color(0xFF160D12),
    surfaceContainerHigh = Color(0xFF1F1219),
    surfaceContainerHighest = Color(0xFF291822),
    surfaceVariant = Color(0xFF1E1018),
    onSurfaceVariant = Color(0xFFA18E98),
    outline = Color(0xFF7A263D),
    outlineVariant = Color(0xFF361421),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val VioletPulseScheme = darkColorScheme(
    primary = Color(0xFF9333EA),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2B0F47),
    onPrimaryContainer = Color(0xFFEDD9FF),
    secondary = Color(0xFFC084FC),
    onSecondary = Color(0xFF1E0833),
    secondaryContainer = Color(0xFF200C36),
    onSecondaryContainer = Color(0xFFEDD9FF),
    tertiary = Color(0xFFF472B6),
    onTertiary = Color(0xFF2B081B),
    background = Color(0xFF07050C),
    onBackground = Color(0xFFF4F1FA),
    surface = Color(0xFF100C18),
    onSurface = Color(0xFFF4F1FA),
    surfaceContainerLowest = Color(0xFF050309),
    surfaceContainerLow = Color(0xFF0C0813),
    surfaceContainer = Color(0xFF130E1D),
    surfaceContainerHigh = Color(0xFF1B1429),
    surfaceContainerHighest = Color(0xFF241C35),
    surfaceVariant = Color(0xFF191326),
    onSurfaceVariant = Color(0xFF9890AA),
    outline = Color(0xFF56347A),
    outlineVariant = Color(0xFF29193D),
    error = Color(0xFFFF5C77),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val CyberCyanScheme = darkColorScheme(
    primary = Color(0xFF00C2FF),
    onPrimary = Color(0xFF001C26),
    primaryContainer = Color(0xFF062C3B),
    onPrimaryContainer = Color(0xFFD1F4FF),
    secondary = Color(0xFF38BDF8),
    onSecondary = Color(0xFF001C26),
    secondaryContainer = Color(0xFF08222E),
    onSecondaryContainer = Color(0xFFD1F4FF),
    tertiary = Color(0xFF34D399),
    onTertiary = Color(0xFF022418),
    background = Color(0xFF04080C),
    onBackground = Color(0xFFF0F7FA),
    surface = Color(0xFF0B1118),
    onSurface = Color(0xFFF0F7FA),
    surfaceContainerLowest = Color(0xFF020508),
    surfaceContainerLow = Color(0xFF080E14),
    surfaceContainer = Color(0xFF0E161F),
    surfaceContainerHigh = Color(0xFF15202B),
    surfaceContainerHighest = Color(0xFF1C2A38),
    surfaceVariant = Color(0xFF111C26),
    onSurfaceVariant = Color(0xFF8AA0B0),
    outline = Color(0xFF24576E),
    outlineVariant = Color(0xFF142C38),
    error = Color(0xFFFF5C77),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

val CrimsonThemes = listOf(
    CrimsonThemeOption("crimson", "CRIMSON", Color(0xFFE50914), Color(0xFF070507), CrimsonClassicScheme),
    CrimsonThemeOption("amoled", "AMOLED", Color(0xFFE50914), Color(0xFF000000), AmoledScheme),
    CrimsonThemeOption("ruby", "Neon Ruby", Color(0xFFFF1744), Color(0xFF090508), NeonRubyScheme),
    CrimsonThemeOption("violet", "Violet Pulse", Color(0xFF9333EA), Color(0xFF07050C), VioletPulseScheme),
    CrimsonThemeOption("cyan", "Cyber Cyan", Color(0xFF00C2FF), Color(0xFF04080C), CyberCyanScheme),
)

object MRTTColors {
    val connected = Color(0xFF4CAF50)
    val warning = Color(0xFFFFA726)
    val terminalBg = Color(0xFF110F13)
    val terminalBgDark = Color(0xFF08070A)
    val terminalText = Color(0xFFE4E4EA)
    val terminalGreen = Color(0xFF4CAF50)
    val terminalBlue = Color(0xFF42A5F5)
    val terminalRed = Color(0xFFFF4D5A)
    val terminalCounter = Color(0xFFE50914)
}

@Composable
fun CrimsonTheme(
    themeId: String = "crimson",
    visualConfig: CrimsonVisualConfig = CrimsonVisualConfig(),
    content: @Composable () -> Unit,
) {
    val option = CrimsonThemes.firstOrNull { it.id == themeId } ?: CrimsonThemes.first()
    val colorScheme = option.scheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view, themeId) {
            val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
            window.statusBarColor = Color.Transparent.toArgb()
            window.navigationBarColor = Color.Transparent.toArgb()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                window.isNavigationBarContrastEnforced = false
                window.isStatusBarContrastEnforced = false
            }
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = false
                isAppearanceLightNavigationBars = false
            }
        }
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = MRTTTypography,
        shapes = Shapes(
            extraSmall = RoundedCornerShape(14.dp),
            small = RoundedCornerShape(18.dp),
            medium = RoundedCornerShape(22.dp),
            large = RoundedCornerShape(26.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
        content = {
            CompositionLocalProvider(
                LocalContentColor provides colorScheme.onBackground,
                LocalCrimsonVisual provides visualConfig,
            ) {
                content()
            }
        },
    )
}

@Composable
fun MRTTTheme(
    themeMode: String = "dark",
    dynamicColor: Boolean = false,
    themePalette: String = "crimson",
    content: @Composable () -> Unit,
) = CrimsonTheme(themeId = themePalette, content = content)

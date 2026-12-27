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
    titleLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.5.sp, lineHeight = 22.sp, letterSpacing = 0.1.sp),
    titleSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.5.sp, lineHeight = 22.sp, letterSpacing = 0.15.sp),
    bodyMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodySmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.2.sp),
    labelLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.5.sp, lineHeight = 18.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 15.sp, letterSpacing = 0.35.sp),
)

data class CrimsonVisualConfig(
    val amoledBlack: Boolean = false,
    val glassStyle: String = "liquid",    // "liquid", "frosted", "flat"
    val glowLevel: Int = 1,               // 0 = off, 1 = subtle, 2 = medium, 3 = bright
    val orbStyle: String = "lens",        // "lens", "rings", "neon"
    val bgStyle: String = "halo",         // "clean", "halo", "aurora"
    val particleMode: String = "moving",  // "off", "static", "moving"
    val particleType: String = "sparks",  // "sparks", "snow"
    val particleDensity: Int = 1,         // 0 = 14, 1 = 24, 2 = 38
    val particleSpeed: Int = 1,           // 0 = slow, 1 = medium, 2 = fast
) {
    val glowFactor: Float
        get() = when (glowLevel) {
            0 -> 0f
            1 -> 0.55f
            2 -> 0.95f
            else -> 1.35f
        }

    val particleCount: Int
        get() = when (particleDensity) {
            0 -> 14
            2 -> 38
            else -> 24
        }

    val particleVelocity: Float
        get() = when (particleSpeed) {
            0 -> 0.50f
            2 -> 1.65f
            else -> 0.95f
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

// 1. HELIOS — Холодный пепел и титан (основная фирменная тема)
private val HeliosAshScheme = darkColorScheme(
    primary = Color(0xFFB8BFC9),
    onPrimary = Color(0xFF0B0C0E),
    primaryContainer = Color(0xFF20232A),
    onPrimaryContainer = Color(0xFFEDF0F5),
    secondary = Color(0xFFDDE2EA),
    onSecondary = Color(0xFF0B0C0E),
    secondaryContainer = Color(0xFF181B21),
    onSecondaryContainer = Color(0xFFEDF0F5),
    tertiary = Color(0xFF8C95A3),
    onTertiary = Color(0xFF0E1014),
    background = Color(0xFF0A0B0D),
    onBackground = Color(0xFFEDF0F5),
    surface = Color(0xFF121418),
    onSurface = Color(0xFFEDF0F5),
    surfaceContainerLowest = Color(0xFF07080A),
    surfaceContainerLow = Color(0xFF0E1014),
    surfaceContainer = Color(0xFF15171C),
    surfaceContainerHigh = Color(0xFF1D2027),
    surfaceContainerHighest = Color(0xFF262A33),
    surfaceVariant = Color(0xFF1A1D24),
    onSurfaceVariant = Color(0xFF8D939F),
    outline = Color(0xFF474D59),
    outlineVariant = Color(0xFF262A33),
    error = Color(0xFFE06C75),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

// 2. CRIMSON — Благородный алый (классический красный стиль)
private val CrimsonRefinedScheme = darkColorScheme(
    primary = Color(0xFFC41E30),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2D0D12),
    onPrimaryContainer = Color(0xFFF6DADF),
    secondary = Color(0xFFDF384A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF210B0F),
    onSecondaryContainer = Color(0xFFF6DADF),
    tertiary = Color(0xFFD6A86E),
    onTertiary = Color(0xFF211404),
    background = Color(0xFF0A090B),
    onBackground = Color(0xFFF2F2F5),
    surface = Color(0xFF121115),
    onSurface = Color(0xFFF2F2F5),
    surfaceContainerLowest = Color(0xFF070608),
    surfaceContainerLow = Color(0xFF0F0E12),
    surfaceContainer = Color(0xFF151419),
    surfaceContainerHigh = Color(0xFF1C1B21),
    surfaceContainerHighest = Color(0xFF24232A),
    surfaceVariant = Color(0xFF1A171B),
    onSurfaceVariant = Color(0xFF8E8D96),
    outline = Color(0xFF4F2B30),
    outlineVariant = Color(0xFF282226),
    error = Color(0xFFE55353),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

// 3. Графит — Строгий тёмный монохром
private val GraphiteMonoScheme = darkColorScheme(
    primary = Color(0xFF91969F),
    onPrimary = Color(0xFF0A0B0D),
    primaryContainer = Color(0xFF1B1D21),
    onPrimaryContainer = Color(0xFFE6E8EC),
    secondary = Color(0xFFC5C9D0),
    onSecondary = Color(0xFF0A0B0D),
    secondaryContainer = Color(0xFF15171A),
    onSecondaryContainer = Color(0xFFE6E8EC),
    tertiary = Color(0xFF757A84),
    onTertiary = Color(0xFF0D0E10),
    background = Color(0xFF08090B),
    onBackground = Color(0xFFE9EBEE),
    surface = Color(0xFF101114),
    onSurface = Color(0xFFE9EBEE),
    surfaceContainerLowest = Color(0xFF050607),
    surfaceContainerLow = Color(0xFF0C0D10),
    surfaceContainer = Color(0xFF131518),
    surfaceContainerHigh = Color(0xFF1B1D21),
    surfaceContainerHighest = Color(0xFF23262B),
    surfaceVariant = Color(0xFF181A1E),
    onSurfaceVariant = Color(0xFF848892),
    outline = Color(0xFF3E424A),
    outlineVariant = Color(0xFF22252A),
    error = Color(0xFFE06C75),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

// 4. Холодная сталь (серо-синий минимализм)
private val SlateSteelScheme = darkColorScheme(
    primary = Color(0xFF7B93B2),
    onPrimary = Color(0xFF091019),
    primaryContainer = Color(0xFF1B2430),
    onPrimaryContainer = Color(0xFFE1EAF5),
    secondary = Color(0xFF9CB4D4),
    onSecondary = Color(0xFF091019),
    secondaryContainer = Color(0xFF151C26),
    onSecondaryContainer = Color(0xFFE1EAF5),
    tertiary = Color(0xFF80B3A8),
    onTertiary = Color(0xFF081915),
    background = Color(0xFF090B0E),
    onBackground = Color(0xFFEDF1F7),
    surface = Color(0xFF11151B),
    onSurface = Color(0xFFEDF1F7),
    surfaceContainerLowest = Color(0xFF06080B),
    surfaceContainerLow = Color(0xFF0E1218),
    surfaceContainer = Color(0xFF141921),
    surfaceContainerHigh = Color(0xFF1B212B),
    surfaceContainerHighest = Color(0xFF232A36),
    surfaceVariant = Color(0xFF181E27),
    onSurfaceVariant = Color(0xFF8893A3),
    outline = Color(0xFF3E4C5E),
    outlineVariant = Color(0xFF232B36),
    error = Color(0xFFE06C75),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

// 5. Глубокий винный рубин
private val VelvetRubyScheme = darkColorScheme(
    primary = Color(0xFFAD2048),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2E0D18),
    onPrimaryContainer = Color(0xFFF7DBE4),
    secondary = Color(0xFFD43F6A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF220A13),
    onSecondaryContainer = Color(0xFFF7DBE4),
    tertiary = Color(0xFFD69CB0),
    onTertiary = Color(0xFF240C15),
    background = Color(0xFF0B080A),
    onBackground = Color(0xFFF4EFF2),
    surface = Color(0xFF140F12),
    onSurface = Color(0xFFF4EFF2),
    surfaceContainerLowest = Color(0xFF080507),
    surfaceContainerLow = Color(0xFF100B0E),
    surfaceContainer = Color(0xFF171115),
    surfaceContainerHigh = Color(0xFF1F171C),
    surfaceContainerHighest = Color(0xFF281E24),
    surfaceVariant = Color(0xFF1C1419),
    onSurfaceVariant = Color(0xFF948990),
    outline = Color(0xFF522D3A),
    outlineVariant = Color(0xFF2C1E24),
    error = Color(0xFFE55353),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

// 6. Дымчатый аметист
private val SmokedAmethystScheme = darkColorScheme(
    primary = Color(0xFF8A63D2),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF231838),
    onPrimaryContainer = Color(0xFFEBE3FA),
    secondary = Color(0xFFA786E6),
    onSecondary = Color(0xFF160D26),
    secondaryContainer = Color(0xFF1A122B),
    onSecondaryContainer = Color(0xFFEBE3FA),
    tertiary = Color(0xFFC492B8),
    onTertiary = Color(0xFF240E1F),
    background = Color(0xFF0A090D),
    onBackground = Color(0xFFF2F0F7),
    surface = Color(0xFF121018),
    onSurface = Color(0xFFF2F0F7),
    surfaceContainerLowest = Color(0xFF07060A),
    surfaceContainerLow = Color(0xFF0F0D14),
    surfaceContainer = Color(0xFF15131C),
    surfaceContainerHigh = Color(0xFF1D1A26),
    surfaceContainerHighest = Color(0xFF262230),
    surfaceVariant = Color(0xFF1A1722),
    onSurfaceVariant = Color(0xFF918CA0),
    outline = Color(0xFF493D63),
    outlineVariant = Color(0xFF282333),
    error = Color(0xFFE55353),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

val CrimsonThemes = listOf(
    CrimsonThemeOption("helios", "HELIOS · Пепел", Color(0xFFB8BFC9), Color(0xFF0A0B0D), HeliosAshScheme),
    CrimsonThemeOption("crimson", "CRIMSON · Алый", Color(0xFFC41E30), Color(0xFF0A090B), CrimsonRefinedScheme),
    CrimsonThemeOption("graphite", "Графит", Color(0xFF91969F), Color(0xFF08090B), GraphiteMonoScheme),
    CrimsonThemeOption("slate", "Сталь", Color(0xFF7B93B2), Color(0xFF090B0E), SlateSteelScheme),
    CrimsonThemeOption("ruby", "Рубин", Color(0xFFAD2048), Color(0xFF0B080A), VelvetRubyScheme),
    CrimsonThemeOption("amethyst", "Аметист", Color(0xFF8A63D2), Color(0xFF0A090D), SmokedAmethystScheme),
)

/**
 * Умный AMOLED: превращает тёмно-серый фон и подложки в настоящий #000000,
 * но сохраняет выбранную палитру акцентов, свечение, стекло и обводки!
 */
private fun ColorScheme.withSmartAmoled(enabled: Boolean): ColorScheme {
    if (!enabled) return this
    return copy(
        background = Color.Black,
        surface = Color(0xFF050507),
        surfaceContainerLowest = Color.Black,
        surfaceContainerLow = Color(0xFF040406),
        surfaceContainer = Color(0xFF08080A),
        surfaceContainerHigh = Color(0xFF0F0F12),
        surfaceContainerHighest = Color(0xFF16161B),
    )
}

object MRTTColors {
    val connected = Color(0xFF4CAF50)
    val warning = Color(0xFFFFA726)
    val terminalBg = Color(0xFF101115)
    val terminalBgDark = Color(0xFF07080A)
    val terminalText = Color(0xFFE6E8EE)
    val terminalGreen = Color(0xFF4CAF50)
    val terminalBlue = Color(0xFF64B5F6)
    val terminalRed = Color(0xFFE05260)
    val terminalCounter = Color(0xFFB8BFC9)
}

@Composable
fun CrimsonTheme(
    themeId: String = "helios",
    visualConfig: CrimsonVisualConfig = CrimsonVisualConfig(),
    content: @Composable () -> Unit,
) {
    val normalizedId = if (themeId == "ash") "helios" else themeId
    val option = CrimsonThemes.firstOrNull { it.id == normalizedId } ?: CrimsonThemes.first()
    val colorScheme = option.scheme.withSmartAmoled(visualConfig.amoledBlack)
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view, normalizedId, visualConfig.amoledBlack) {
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
    themePalette: String = "helios",
    content: @Composable () -> Unit,
) = CrimsonTheme(themeId = themePalette, content = content)

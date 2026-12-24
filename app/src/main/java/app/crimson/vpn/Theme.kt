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

// Строгая антиква Cinzel (OFL) для логотипа CRIMSON и готического акцента
val CinzelFontFamily = FontFamily(
    Font(R.font.cinzel_bold, FontWeight.Bold),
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

data class CrimsonThemeOption(
    val id: String,
    val title: String,
    val swatch: Color,
    val bgSwatch: Color,
    val scheme: ColorScheme,
)

private val CrimsonGothicScheme = darkColorScheme(
    primary = Color(0xFFB81122),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF34080E),
    onPrimaryContainer = Color(0xFFFFD9DC),
    secondary = Color(0xFFE61E32),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF260B10),
    onSecondaryContainer = Color(0xFFFFD9DC),
    tertiary = Color(0xFFC9A67A),
    onTertiary = Color(0xFF1E1308),
    background = Color(0xFF060608),
    onBackground = Color(0xFFF2F1F4),
    surface = Color(0xFF0E0D11),
    onSurface = Color(0xFFF2F1F4),
    surfaceContainerLowest = Color(0xFF040406),
    surfaceContainerLow = Color(0xFF0B0A0E),
    surfaceContainer = Color(0xFF111015),
    surfaceContainerHigh = Color(0xFF17151C),
    surfaceContainerHighest = Color(0xFF1F1C24),
    surfaceVariant = Color(0xFF171215),
    onSurfaceVariant = Color(0xFF8F8C96),
    outline = Color(0xFF5D272E),
    outlineVariant = Color(0xFF281418),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val AmoledScheme = darkColorScheme(
    primary = Color(0xFFD91426),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2A070B),
    onPrimaryContainer = Color(0xFFFFD9DC),
    secondary = Color(0xFFFF2B3E),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1E080B),
    onSecondaryContainer = Color(0xFFFFD9DC),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF5F5F7),
    surface = Color(0xFF070709),
    onSurface = Color(0xFFF5F5F7),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF050507),
    surfaceContainer = Color(0xFF0B0B0E),
    surfaceContainerHigh = Color(0xFF121216),
    surfaceContainerHighest = Color(0xFF19191F),
    surfaceVariant = Color(0xFF100C0E),
    onSurfaceVariant = Color(0xFF8C8C96),
    outline = Color(0xFF5A2228),
    outlineVariant = Color(0xFF221114),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val BordeauxScheme = darkColorScheme(
    primary = Color(0xFF9E1432),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF330916),
    onPrimaryContainer = Color(0xFFFFD9E2),
    secondary = Color(0xFFD92B52),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF260A13),
    onSecondaryContainer = Color(0xFFFFD9E2),
    background = Color(0xFF090507),
    onBackground = Color(0xFFF4EFF1),
    surface = Color(0xFF120B0E),
    onSurface = Color(0xFFF4EFF1),
    surfaceContainerLowest = Color(0xFF060305),
    surfaceContainerLow = Color(0xFF0E080B),
    surfaceContainer = Color(0xFF150D11),
    surfaceContainerHigh = Color(0xFF1D1318),
    surfaceContainerHighest = Color(0xFF261A20),
    surfaceVariant = Color(0xFF1C1116),
    onSurfaceVariant = Color(0xFF9A8B91),
    outline = Color(0xFF612838),
    outlineVariant = Color(0xFF2E141D),
    error = Color(0xFFFF5A6E),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val ObsidianScheme = darkColorScheme(
    primary = Color(0xFFC81D2B),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2C1216),
    onPrimaryContainer = Color(0xFFFFDADF),
    secondary = Color(0xFFFF3B4A),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF201216),
    onSecondaryContainer = Color(0xFFFFDADF),
    background = Color(0xFF0B0C10),
    onBackground = Color(0xFFECEEF2),
    surface = Color(0xFF13151B),
    onSurface = Color(0xFFECEEF2),
    surfaceContainerLowest = Color(0xFF07080B),
    surfaceContainerLow = Color(0xFF101217),
    surfaceContainer = Color(0xFF161920),
    surfaceContainerHigh = Color(0xFF1D2029),
    surfaceContainerHighest = Color(0xFF252933),
    surfaceVariant = Color(0xFF1B1D24),
    onSurfaceVariant = Color(0xFF8E93A2),
    outline = Color(0xFF4F343A),
    outlineVariant = Color(0xFF262228),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

private val EmberScheme = darkColorScheme(
    primary = Color(0xFFD13415),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF38120A),
    onPrimaryContainer = Color(0xFFFFDFD6),
    secondary = Color(0xFFFF5722),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2A100A),
    onSecondaryContainer = Color(0xFFFFDFD6),
    background = Color(0xFF090706),
    onBackground = Color(0xFFF4EFEA),
    surface = Color(0xFF130F0D),
    onSurface = Color(0xFFF4EFEA),
    surfaceContainerLowest = Color(0xFF060403),
    surfaceContainerLow = Color(0xFF0F0B0A),
    surfaceContainer = Color(0xFF16110F),
    surfaceContainerHigh = Color(0xFF1F1815),
    surfaceContainerHighest = Color(0xFF28201C),
    surfaceVariant = Color(0xFF1D1512),
    onSurfaceVariant = Color(0xFF9C8F88),
    outline = Color(0xFF663425),
    outlineVariant = Color(0xFF301A13),
    error = Color(0xFFFF5252),
    onError = Color.White,
    surfaceTint = Color.Transparent,
)

val CrimsonThemes = listOf(
    CrimsonThemeOption("gothic", "Crimson Gothic", Color(0xFFB81122), Color(0xFF060608), CrimsonGothicScheme),
    CrimsonThemeOption("amoled", "AMOLED", Color(0xFFD91426), Color(0xFF000000), AmoledScheme),
    CrimsonThemeOption("bordeaux", "Bordeaux", Color(0xFF9E1432), Color(0xFF090507), BordeauxScheme),
    CrimsonThemeOption("obsidian", "Obsidian", Color(0xFFC81D2B), Color(0xFF0B0C10), ObsidianScheme),
    CrimsonThemeOption("ember", "Ember", Color(0xFFD13415), Color(0xFF090706), EmberScheme),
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
    val terminalCounter = Color(0xFFB81122)
}

@Composable
fun CrimsonTheme(
    themeId: String = "gothic",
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
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
                content()
            }
        },
    )
}

@Composable
fun MRTTTheme(
    themeMode: String = "dark",
    dynamicColor: Boolean = false,
    themePalette: String = "gothic",
    content: @Composable () -> Unit,
) = CrimsonTheme(themeId = themePalette, content = content)

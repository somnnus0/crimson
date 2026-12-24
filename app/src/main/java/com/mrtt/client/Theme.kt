package com.mrtt.client

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.shape.RoundedCornerShape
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

val MRTTTypography = Typography(
    displayLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 57.sp, lineHeight = 64.sp),
    displayMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 45.sp, lineHeight = 52.sp),
    displaySmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Bold, fontSize = 36.sp, lineHeight = 44.sp),
    headlineLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 32.sp, lineHeight = 40.sp),
    headlineMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 28.sp, lineHeight = 36.sp),
    headlineSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 24.sp, lineHeight = 32.sp),
    titleLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 22.sp, lineHeight = 28.sp),
    titleMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.15.sp),
    titleSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    bodyLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp, letterSpacing = 0.25.sp),
    bodyMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.2.sp),
    bodySmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.3.sp),
    labelLarge = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 14.sp, lineHeight = 20.sp, letterSpacing = 0.1.sp),
    labelMedium = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 12.sp, lineHeight = 16.sp, letterSpacing = 0.35.sp),
    labelSmall = TextStyle(fontFamily = AppFontFamily, fontWeight = FontWeight.Medium, fontSize = 11.sp, lineHeight = 16.sp, letterSpacing = 0.4.sp),
)

// Единственная фирменная чёрно-алая тёмная палитра CRIMSON (светлая тема полностью удалена)
private val CrimsonDarkColorScheme = darkColorScheme(
    primary = Color(0xFFE50914),
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3A0A0F),
    onPrimaryContainer = Color(0xFFFFDAD8),
    secondary = Color(0xFFFF2A3B),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF2B0E12),
    onSecondaryContainer = Color(0xFFFFDAD8),
    tertiary = Color(0xFFFF6B6B),
    onTertiary = Color(0xFF2A0507),
    tertiaryContainer = Color(0xFF4A1216),
    onTertiaryContainer = Color(0xFFFFDAD8),
    background = Color(0xFF08080A),
    onBackground = Color(0xFFF4F4F7),
    surface = Color(0xFF111115),
    onSurface = Color(0xFFF4F4F7),
    surfaceContainerLowest = Color(0xFF050507),
    surfaceContainerLow = Color(0xFF0D0D11),
    surfaceContainer = Color(0xFF131318),
    surfaceContainerHigh = Color(0xFF1A1A21),
    surfaceContainerHighest = Color(0xFF22222A),
    surfaceVariant = Color(0xFF1A1417),
    onSurfaceVariant = Color(0xFF9696A2),
    outline = Color(0xFF6B3238),
    outlineVariant = Color(0xFF2B171B),
    error = Color(0xFFFF5252),
    onError = Color.White,
    errorContainer = Color(0xFF4D0B10),
    onErrorContainer = Color(0xFFFFDAD8),
    surfaceTint = Color.Transparent,
)

object MRTTColors {
    val connected = Color(0xFF4CAF50)
    val warning = Color(0xFFFFA726)
    val terminalBg = Color(0xFF121014)
    val terminalBgDark = Color(0xFF0A090C)
    val terminalText = Color(0xFFE4E4EA)
    val terminalGreen = Color(0xFF4CAF50)
    val terminalBlue = Color(0xFF42A5F5)
    val terminalRed = Color(0xFFFF4D5A)
    val terminalCounter = Color(0xFFE50914)
}

@Composable
fun MRTTTheme(
    themeMode: String = "dark",
    dynamicColor: Boolean = false,
    themePalette: String = "crimson",
    content: @Composable () -> Unit,
) {
    val colorScheme = CrimsonDarkColorScheme
    val view = LocalView.current
    if (!view.isInEditMode) {
        LaunchedEffect(view) {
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
            large = RoundedCornerShape(28.dp),
            extraLarge = RoundedCornerShape(28.dp),
        ),
        content = {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onBackground) {
                content()
            }
        },
    )
}

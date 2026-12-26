package com.example.ui.theme

import android.app.Activity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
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

private val DarkColorScheme = darkColorScheme(
    primary = LsCobaltDark,
    onPrimary = Color(0xFF061530),
    primaryContainer = LsCobaltContainerDark,
    onPrimaryContainer = Color(0xFFDCE8FF),
    secondary = LsTextSecondaryDark,
    onSecondary = Color(0xFF0E131D),
    secondaryContainer = LsSurfaceVariantDark,
    onSecondaryContainer = LsTextPrimaryDark,
    tertiary = LsEmeraldTextDark,
    onTertiary = Color(0xFF04261B),
    background = LsBackgroundDark,
    onBackground = LsTextPrimaryDark,
    surface = LsSurfaceDark,
    onSurface = LsTextPrimaryDark,
    surfaceVariant = LsSurfaceVariantDark,
    onSurfaceVariant = LsTextSecondaryDark,
    surfaceContainerLowest = Color(0xFF05070C),
    surfaceContainerLow = LsBackgroundDark,
    surfaceContainer = LsSurfaceDark,
    surfaceContainerHigh = LsSurfaceVariantDark,
    surfaceContainerHighest = Color(0xFF232B3D),
    outline = LsOutlineDark,
    outlineVariant = LsOutlineVariantDark,
    error = LsRoseTextDark,
    onError = Color(0xFF2B0A0D),
    errorContainer = LsRoseContainerDark,
    onErrorContainer = Color(0xFFFFC2C2),
)

private val LightColorScheme = lightColorScheme(
    primary = LsCobalt,
    onPrimary = Color.White,
    primaryContainer = LsCobaltContainerLight,
    onPrimaryContainer = Color(0xFF023994),
    secondary = LsTextSecondaryLight,
    onSecondary = Color.White,
    secondaryContainer = LsSurfaceVariantLight,
    onSecondaryContainer = LsTextPrimaryLight,
    tertiary = LsEmeraldTextLight,
    onTertiary = Color.White,
    background = LsBackgroundLight,
    onBackground = LsTextPrimaryLight,
    surface = LsSurfaceLight,
    onSurface = LsTextPrimaryLight,
    surfaceVariant = LsSurfaceVariantLight,
    onSurfaceVariant = LsTextSecondaryLight,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFFAFBFD),
    surfaceContainer = LsSurfaceLight,
    surfaceContainerHigh = LsSurfaceVariantLight,
    surfaceContainerHighest = Color(0xFFE1E6EE),
    outline = LsOutlineLight,
    outlineVariant = LsOutlineVariantLight,
    error = LsRoseTextLight,
    onError = Color.White,
    errorContainer = LsRoseContainerLight,
    onErrorContainer = Color(0xFF8A1818),
)

@Immutable
data class SemanticColors(
    val success: Color,
    val successContainer: Color,
    val warning: Color,
    val warningContainer: Color,
    val danger: Color,
    val dangerContainer: Color,
    val dangerSolid: Color,
    val info: Color,
    val infoContainer: Color,
    val isDark: Boolean,
)

private val LightSemanticColors = SemanticColors(
    success = LsEmeraldTextLight,
    successContainer = LsEmeraldContainerLight,
    warning = LsAmberTextLight,
    warningContainer = LsAmberContainerLight,
    danger = LsRoseTextLight,
    dangerContainer = LsRoseContainerLight,
    dangerSolid = LsRose, // #DC2626 -> 4.83:1 with white text on solid Stop button
    info = LsCobalt,
    infoContainer = LsCobaltContainerLight,
    isDark = false,
)

private val DarkSemanticColors = SemanticColors(
    success = LsEmeraldTextDark,
    successContainer = LsEmeraldContainerDark,
    warning = LsAmberTextDark,
    warningContainer = LsAmberContainerDark,
    danger = LsRoseTextDark,
    dangerContainer = LsRoseContainerDark,
    dangerSolid = Color(0xFFB91C1C), // 6.47:1 with white text on solid Stop button
    info = LsCobaltDark,
    infoContainer = LsCobaltContainerDark,
    isDark = true,
)

val LocalSemanticColors = staticCompositionLocalOf { LightSemanticColors }

private val LocalShareShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

@Composable
fun LocalShareTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit,
) {
    val colorScheme = if (darkTheme) DarkColorScheme else LightColorScheme
    val semanticColors = if (darkTheme) DarkSemanticColors else LightSemanticColors

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !darkTheme
                    isAppearanceLightNavigationBars = !darkTheme
                }
            }
        }
    }

    CompositionLocalProvider(
        LocalSemanticColors provides semanticColors,
        LocalContentColor provides colorScheme.onBackground,
    ) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = LocalShareTypography,
            shapes = LocalShareShapes,
            content = content,
        )
    }
}

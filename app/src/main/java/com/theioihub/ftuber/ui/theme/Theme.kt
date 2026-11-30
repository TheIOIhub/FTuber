package com.theioihub.ftuber.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.theioihub.ftuber.domain.model.ThemeMode

val FTuberDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = FTuberGreen,
        onPrimary = FTuberBackground,
        secondary = FTuberGreen,
        onSecondary = FTuberBackground,
        background = FTuberBackground,
        onBackground = Color.White,
        surface = FTuberBackground,
        onSurface = Color.White,
        surfaceVariant = FTuberSurfaceMuted,
        onSurfaceVariant = FTuberMutedText,
        error = Color(0xFFFF6B6B),
        onError = FTuberBackground,
    )

val FTuberLightColorScheme: ColorScheme =
    lightColorScheme(
        primary = FTuberGreenDeep,
        onPrimary = Color.White,
        secondary = FTuberGreenDeep,
        onSecondary = Color.White,
        background = FTuberLightBackground,
        onBackground = Color(0xFF161616),
        surface = FTuberLightSurface,
        onSurface = Color(0xFF161616),
        surfaceVariant = Color(0xFFE7E7E7),
        onSurfaceVariant = FTuberLightMutedText,
    )

/** Dark is the default; light is opt-in via an explicit [FTuberTheme] override. */
const val FTUBER_DARK_DEFAULT = true

internal fun colorSchemeFor(darkTheme: Boolean): ColorScheme = if (darkTheme) FTuberDarkColorScheme else FTuberLightColorScheme

/** Pure mapping so the three modes can be pinned without a Compose test rule. */
internal fun darkThemeFor(
    themeMode: ThemeMode,
    systemInDarkTheme: Boolean,
): Boolean =
    when (themeMode) {
        ThemeMode.SYSTEM -> systemInDarkTheme
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        // Unblocking only: Task 10 owns the full BLACK/AMOLED color behavior.
        ThemeMode.BLACK -> true
    }

@Composable
@Suppress("FunctionName")
fun FTuberTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    content: @Composable () -> Unit,
) {
    val colorScheme = colorSchemeFor(darkThemeFor(themeMode, isSystemInDarkTheme()))
    MaterialTheme(
        colorScheme = colorScheme,
        typography = FTuberTypography,
        content = content,
    )
}

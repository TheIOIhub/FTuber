package com.theioihub.ftuber.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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

@Composable
@Suppress("FunctionName")
fun FTuberTheme(
    darkTheme: Boolean = FTUBER_DARK_DEFAULT,
    content: @Composable () -> Unit,
) {
    val colorScheme = colorSchemeFor(darkTheme)
    MaterialTheme(
        colorScheme = colorScheme,
        typography = FTuberTypography,
        content = content,
    )
}

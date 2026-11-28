package com.theioihub.ftuber.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

val FTuberGreen = Color(0xFF35D07F)
val FTuberBackground = Color(0xFF0F0F0F)

/** Minimal dark-by-default scheme; Task 7 expands this into the full theme. */
val FTuberDarkColorScheme: ColorScheme =
    darkColorScheme(
        primary = FTuberGreen,
        onPrimary = FTuberBackground,
        surface = FTuberBackground,
        onSurface = Color.White,
        background = FTuberBackground,
        onBackground = Color.White,
    )

@Composable
@Suppress("FunctionName")
fun FTuberTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = FTuberDarkColorScheme, content = content)
}

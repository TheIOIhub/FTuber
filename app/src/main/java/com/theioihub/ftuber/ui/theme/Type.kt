package com.theioihub.ftuber.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.theioihub.ftuber.R

/** PT Serif (SIL OFL 1.1), bundled under app/src/main/assets/licenses. */
private val PtSerif =
    FontFamily(
        Font(R.font.pt_serif_regular, FontWeight.Normal),
        Font(R.font.pt_serif_italic, FontWeight.Normal, FontStyle.Italic),
        Font(R.font.pt_serif_bold, FontWeight.Bold),
        Font(R.font.pt_serif_bold_italic, FontWeight.Bold, FontStyle.Italic),
    )

val FTuberTypography =
    Typography(
        displayLarge =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 34.sp,
            ),
        headlineMedium =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 24.sp,
            ),
        titleLarge =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 22.sp,
            ),
        titleMedium =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Bold,
                fontSize = 17.sp,
            ),
        titleSmall =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
            ),
        bodyLarge =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 16.sp,
            ),
        bodyMedium =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 14.sp,
            ),
        bodySmall =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Normal,
                fontSize = 13.sp,
            ),
        labelLarge =
            TextStyle(
                fontFamily = PtSerif,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
            ),
    )

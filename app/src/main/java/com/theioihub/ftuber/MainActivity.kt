package com.theioihub.ftuber

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.theioihub.ftuber.navigation.AppNavHost
import com.theioihub.ftuber.ui.theme.FTuberTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            FTuberTheme {
                AppNavHost()
            }
        }
    }
}

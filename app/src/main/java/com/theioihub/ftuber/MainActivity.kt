package com.theioihub.ftuber

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.theioihub.ftuber.domain.model.ThemeMode
import com.theioihub.ftuber.domain.repository.SettingsRepository
import com.theioihub.ftuber.navigation.AppNavHost
import com.theioihub.ftuber.ui.theme.FTuberTheme
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var settings: SettingsRepository

    private val themeMode = MutableStateFlow(ThemeMode.DARK)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                settings.settings.collect { themeMode.value = it.themeMode }
            }
        }
        setContent {
            val mode by themeMode.collectAsState()
            FTuberTheme(themeMode = mode) {
                AppNavHost()
            }
        }
    }
}

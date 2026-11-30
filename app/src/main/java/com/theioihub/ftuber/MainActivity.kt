package com.theioihub.ftuber

import android.content.Context
import android.os.Bundle
import android.widget.Toast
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
import com.theioihub.ftuber.util.AppLocaleHelper
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {
    @Inject
    lateinit var settings: SettingsRepository

    private val themeMode = MutableStateFlow(ThemeMode.DARK)
    private val tabletMode = MutableStateFlow("AUTO")
    private var appliedLanguage: String = AppLocaleHelper.SYSTEM

    override fun attachBaseContext(newBase: Context) {
        appliedLanguage = AppLocaleHelper.storedLanguage(newBase)
        super.attachBaseContext(AppLocaleHelper(newBase).apply(appliedLanguage))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                settings.settings.collect { current ->
                    themeMode.value = current.themeMode
                    tabletMode.value = current.tabletMode
                    if (current.appLanguage != appliedLanguage) {
                        appliedLanguage = current.appLanguage
                        AppLocaleHelper.storeLanguage(applicationContext, current.appLanguage)
                        val localized = AppLocaleHelper(applicationContext).apply(current.appLanguage)
                        Toast.makeText(localized, R.string.settings_language_changed, Toast.LENGTH_SHORT).show()
                        recreate()
                    }
                }
            }
        }
        setContent {
            val mode by themeMode.collectAsState()
            val tablet by tabletMode.collectAsState()
            FTuberTheme(themeMode = mode) {
                AppNavHost(tabletMode = tablet)
            }
        }
    }
}

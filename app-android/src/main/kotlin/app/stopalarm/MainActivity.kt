package app.stopalarm

import android.Manifest
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.stopalarm.ui.StopAlarmScreen
import app.stopalarm.ui.StopAlarmTheme
import app.stopalarm.ui.ThemeMode
import app.stopalarm.ui.ThemePreference
import app.stopalarm.ui.isDark
import stopalarm.android.platform.KernelOwner
import stopalarm.core.Subscription

class MainActivity : ComponentActivity() {
    private val kernel get() = (application as KernelOwner).kernel
    private val themePreference by lazy { ThemePreference(this) }

    /** Bumped on every kernel event; the UI rereads its data when it changes. */
    private var revision by mutableIntStateOf(0)
    private var themeMode by mutableStateOf(ThemeMode.SYSTEM)
    private var subscription: Subscription? = null

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        themeMode = themePreference.mode
        applySystemBars(dark = isDarkOutsideCompose(themeMode))
        subscription = kernel.events.subscribe({ true }) { revision++ }
        requestNotificationPermission()
        setContent {
            val dark = themeMode.isDark()
            DisposableEffect(dark) {
                applySystemBars(dark)
                onDispose {}
            }
            StopAlarmTheme(dark) {
                StopAlarmScreen(
                    kernel = kernel,
                    revision = revision,
                    themeMode = themeMode,
                    onThemeModeChange = { mode ->
                        themePreference.mode = mode
                        themeMode = mode
                    },
                )
            }
        }
    }

    override fun onDestroy() {
        subscription?.cancel()
        super.onDestroy()
    }

    /** Transparent status and navigation bars: the app's own background shows behind them. */
    private fun applySystemBars(dark: Boolean) {
        val style = if (dark) {
            SystemBarStyle.dark(Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
        }
        enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
    }

    /** Same answer as [isDark], for the first frame before Compose runs. */
    private fun isDarkOutsideCompose(mode: ThemeMode): Boolean = when (mode) {
        ThemeMode.SYSTEM -> resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

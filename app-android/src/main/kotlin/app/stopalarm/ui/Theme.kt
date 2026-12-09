package app.stopalarm.ui

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable

/** Light or dark look chosen by the user; [SYSTEM] follows the phone setting. */
enum class ThemeMode(val label: String) {
    SYSTEM("Система"),
    LIGHT("Светлая"),
    DARK("Тёмная"),
}

@Composable
fun ThemeMode.isDark(): Boolean = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

/** The Material 3 baseline palette in its light and dark variants; no dynamic colors. */
@Composable
fun StopAlarmTheme(dark: Boolean, content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (dark) darkColorScheme() else lightColorScheme(),
        content = content,
    )
}

/** A shell preference, not a module setting: it changes only how the app looks. */
class ThemePreference(context: Context) {
    private val preferences = context.getSharedPreferences("ui", Context.MODE_PRIVATE)

    var mode: ThemeMode
        get() = preferences.getString(KEY, null)
            ?.let { saved -> ThemeMode.entries.firstOrNull { it.name == saved } }
            ?: ThemeMode.SYSTEM
        set(value) = preferences.edit().putString(KEY, value.name).apply()

    private companion object {
        const val KEY = "themeMode"
    }
}

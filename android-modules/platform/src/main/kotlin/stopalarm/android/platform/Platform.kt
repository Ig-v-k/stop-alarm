package stopalarm.android.platform

import android.content.Context
import stopalarm.core.Kernel
import stopalarm.core.SettingsStore

/** Implemented by the Application, so receivers and services reach the one kernel. */
interface KernelOwner {
    val kernel: Kernel
}

internal val Context.kernel: Kernel get() = (applicationContext as KernelOwner).kernel

class SharedPreferencesSettingsStore(context: Context) : SettingsStore {
    private val preferences = context.getSharedPreferences("stop-alarm", Context.MODE_PRIVATE)

    override fun get(key: String): String? = preferences.getString(key, null)

    override fun put(key: String, value: String?) {
        // commit, not apply: the process may die right after the alarm is set
        preferences.edit().apply { if (value == null) remove(key) else putString(key, value) }.commit()
    }
}

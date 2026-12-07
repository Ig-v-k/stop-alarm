package app.stopalarm

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import app.stopalarm.ui.StopAlarmScreen
import stopalarm.android.platform.KernelOwner
import stopalarm.core.Subscription

class MainActivity : ComponentActivity() {
    private val kernel get() = (application as KernelOwner).kernel

    /** Bumped on every kernel event; the UI rereads its data when it changes. */
    private var revision by mutableIntStateOf(0)
    private var subscription: Subscription? = null

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        subscription = kernel.events.subscribe({ true }) { revision++ }
        requestNotificationPermission()
        setContent {
            MaterialTheme {
                StopAlarmScreen(kernel, revision)
            }
        }
    }

    override fun onDestroy() {
        subscription?.cancel()
        super.onDestroy()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        if (checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) return
        notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
}

package stopalarm.android.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat

/** The OS alarm went off: hand over to the foreground service, which may run longer than a receiver. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val serviceIntent = Intent(context, AlarmService::class.java)
            .setAction(AlarmService.ACTION_FIRE)
            .putExtra(AlarmService.EXTRA_TRIP_ID, intent.getStringExtra(AlarmService.EXTRA_TRIP_ID))
        ContextCompat.startForegroundService(context, serviceIntent)
    }
}

/** A reboot wipes OS alarms. Touching the kernel starts it, and the timer sets the active trip's alarm again. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Intent.ACTION_BOOT_COMPLETED) context.kernel
    }
}

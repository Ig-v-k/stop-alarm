package stopalarm.android.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import stopalarm.core.AlarmDue
import stopalarm.core.AlarmStopped
import stopalarm.core.Points
import stopalarm.core.Subscription
import stopalarm.core.TripCancelled

/**
 * Keeps the process alive while the alarm rings and shows the "Stop" notification.
 * It only publishes [AlarmDue]; the sound and vibration come from the notifier modules.
 */
class AlarmService : Service() {
    private var subscription: Subscription? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        subscription = kernel.events.subscribe({ it is AlarmStopped || it is TripCancelled }) { stopRinging() }
    }

    override fun onDestroy() {
        subscription?.cancel()
        super.onDestroy()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_FIRE -> fire(intent.getStringExtra(EXTRA_TRIP_ID))
            ACTION_STOP -> {
                kernel.extensions.first(Points.TRIP_CONTROL)?.stopAlarm()
                stopRinging()
            }
            else -> stopRinging()
        }
        return START_NOT_STICKY
    }

    private fun fire(tripId: String?) {
        val control = kernel.extensions.first(Points.TRIP_CONTROL)
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            ringingNotification(control?.activeTrip?.profile?.name),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK else 0,
        )
        if (tripId != null) kernel.events.publish(AlarmDue(tripId))
        // A stale alarm (trip already cancelled or stopped) must not leave the notification behind.
        if (control?.activeTrip?.ringing != true) stopRinging()
    }

    private fun stopRinging() {
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ringingNotification(routeName: String?): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Будильник остановки", NotificationManager.IMPORTANCE_HIGH).apply {
                // Sound and vibration belong to the notifier modules, the channel stays silent.
                setSound(null, null)
                enableVibration(false)
            },
        )
        val stopIntent = PendingIntent.getService(
            this,
            0,
            Intent(this, AlarmService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val openIntent = packageManager.getLaunchIntentForPackage(packageName)?.let {
            PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("Пора выходить!")
            .setContentText(routeName?.let { "Остановка: $it" } ?: "Ваша остановка")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .addAction(0, "Стоп", stopIntent)
            .build()
    }

    companion object {
        const val ACTION_FIRE = "stopalarm.action.FIRE"
        const val ACTION_STOP = "stopalarm.action.STOP"
        const val EXTRA_TRIP_ID = "tripId"
        private const val CHANNEL_ID = "alarm"
        private const val NOTIFICATION_ID = 1
    }
}

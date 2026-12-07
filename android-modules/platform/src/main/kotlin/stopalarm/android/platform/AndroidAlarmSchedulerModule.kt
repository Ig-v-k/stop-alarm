package stopalarm.android.platform

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import stopalarm.core.AlarmScheduler
import stopalarm.core.Capabilities
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points

/** Hands the alarm time to Android, so it fires even when the app is closed or the phone sleeps. */
class AndroidAlarmSchedulerModule(private val appContext: Context) : Module {
    override val id = ModuleId("scheduler-android")
    override val title = "Системный будильник Android"
    override val description = "Передаёт время сигнала системе: сработает, даже если приложение закрыто."
    override val provides = setOf(Capabilities.ALARM_SCHEDULER)
    override val alwaysOn = true

    override fun onEnable(context: ModuleContext) {
        context.contribute(Points.ALARM_SCHEDULER, AndroidAlarmScheduler(appContext))
    }
}

internal class AndroidAlarmScheduler(private val context: Context) : AlarmScheduler {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(tripId: String, atMillis: Long) {
        val operation = operation(tripId)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (exactAllowed) {
            alarmManager.setAlarmClock(AlarmManager.AlarmClockInfo(atMillis, openAppIntent()), operation)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        }
    }

    override fun cancel(tripId: String) {
        alarmManager.cancel(operation(tripId))
    }

    // One active trip at a time, so one request code; a new alarm replaces the old one.
    private fun operation(tripId: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        REQUEST_CODE,
        Intent(context, AlarmReceiver::class.java).putExtra(AlarmService.EXTRA_TRIP_ID, tripId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun openAppIntent(): PendingIntent? {
        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return null
        return PendingIntent.getActivity(context, REQUEST_CODE, launchIntent, PendingIntent.FLAG_IMMUTABLE)
    }

    private companion object {
        const val REQUEST_CODE = 1
    }
}

package stopalarm.android.notifyreminder

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import stopalarm.core.Capabilities
import stopalarm.core.EventBus
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Notice
import stopalarm.core.NoticeAction
import stopalarm.core.NoticeActionChosen
import stopalarm.core.NoticePoster
import stopalarm.core.Points
import stopalarm.core.Suggestion
import stopalarm.core.SuggestionSource
import stopalarm.core.SuggestionsChanged
import stopalarm.core.WakeupDue
import stopalarm.core.WakeupScheduler

/**
 * Timed wakeups and soft notifications for modules that remind about trips.
 * Does nothing on its own: it only acts when a reminder module schedules or posts something.
 */
class ReminderPlatformModule(private val appContext: Context) : Module {
    override val id = ModuleId("reminder-android")
    override val title = "Уведомления-напоминания Android"
    override val description = "Тихие уведомления с кнопками и пробуждение приложения по времени для модулей-напоминаний."
    override val provides = setOf(Capabilities.WAKEUP_SCHEDULER, Capabilities.NOTICES)
    override val alwaysOn = true

    override fun onEnable(context: ModuleContext) {
        // Receivers run after Application.onCreate, which starts the kernel and enables this module.
        events = context.events
        val hint = BlockedNoticesHint(appContext, context)
        context.contribute(Points.WAKEUP_SCHEDULER, AndroidWakeups(appContext))
        context.contribute(Points.NOTICE_POSTER, AndroidNotices(appContext, onBlocked = hint::noticeLost))
        context.contribute(Points.SUGGESTIONS, hint)
    }

    override fun onDisable() {
        events = null
    }

    internal companion object {
        @Volatile
        var events: EventBus? = null
        const val EXTRA_KEY = "key"
        const val EXTRA_ACTION = "action"
    }
}

internal class AndroidWakeups(private val context: Context) : WakeupScheduler {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)

    override fun schedule(key: String, atMillis: Long) {
        val operation = operation(key)
        val exactAllowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (exactAllowed) {
            alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        } else {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMillis, operation)
        }
    }

    override fun cancel(key: String) {
        alarmManager.cancel(operation(key))
    }

    private fun operation(key: String): PendingIntent = PendingIntent.getBroadcast(
        context,
        key.hashCode(),
        Intent(context, WakeupReceiver::class.java).putExtra(ReminderPlatformModule.EXTRA_KEY, key),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal class AndroidNotices(private val context: Context, private val onBlocked: () -> Unit) : NoticePoster {
    @SuppressLint("MissingPermission") // checked in canPost
    override fun post(notice: Notice) {
        if (!canPost(context)) {
            onBlocked()
            return
        }
        ensureChannel()
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(notice.text))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
        context.packageManager.getLaunchIntentForPackage(context.packageName)?.let {
            builder.setContentIntent(PendingIntent.getActivity(context, notice.key.hashCode(), it, PendingIntent.FLAG_IMMUTABLE))
        }
        notice.actions.forEachIndexed { index, action ->
            val intent = Intent(context, NoticeActionReceiver::class.java)
                .putExtra(ReminderPlatformModule.EXTRA_KEY, notice.key)
                .putExtra(ReminderPlatformModule.EXTRA_ACTION, action.id)
            val pending = PendingIntent.getBroadcast(
                context,
                notice.key.hashCode() * 31 + index,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.addAction(0, action.label, pending)
        }
        NotificationManagerCompat.from(context).notify(notice.key.hashCode(), builder.build())
    }

    override fun dismiss(key: String) {
        NotificationManagerCompat.from(context).cancel(key.hashCode())
    }

    private fun ensureChannel() {
        // Default importance: one gentle sound, no vibration, no full screen. The stop alarm uses its own loud channel.
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Напоминания о поездках", NotificationManager.IMPORTANCE_DEFAULT).apply {
                enableVibration(false)
            },
        )
    }

    private companion object {
        const val CHANNEL_ID = "reminders"
    }
}

internal fun canPost(context: Context): Boolean {
    val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    return granted && NotificationManagerCompat.from(context).areNotificationsEnabled()
}

/** In-app hint after a reminder could not be shown because notifications are off for the app. */
internal class BlockedNoticesHint(private val appContext: Context, private val context: ModuleContext) : SuggestionSource {
    fun noticeLost() {
        context.settings.putString(LOST_KEY, "true")
        context.events.publish(SuggestionsChanged)
    }

    override fun suggestions(): List<Suggestion> {
        if (context.settings.string(LOST_KEY) == null) return emptyList()
        if (canPost(appContext)) {
            context.settings.putString(LOST_KEY, null)
            return emptyList()
        }
        return listOf(
            Suggestion(
                id = HINT_ID,
                title = "Напоминание не показано",
                text = "Уведомления для приложения выключены, поэтому подсказка о поездке не пришла.",
                actions = listOf(NoticeAction(ACTION_OPEN, "Разрешить уведомления"), NoticeAction(ACTION_HIDE, "Скрыть")),
            ),
        )
    }

    override fun choose(suggestionId: String, actionId: String) {
        if (suggestionId != HINT_ID) return
        when (actionId) {
            ACTION_OPEN -> appContext.startActivity(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, appContext.packageName)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            ACTION_HIDE -> context.settings.putString(LOST_KEY, null)
        }
        context.events.publish(SuggestionsChanged)
    }

    private companion object {
        const val HINT_ID = "notices-blocked"
        const val ACTION_OPEN = "open"
        const val ACTION_HIDE = "hide"
        const val LOST_KEY = "noticeLost"
    }
}

/** A wakeup is due: let the reminder modules decide what to do. */
class WakeupReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(ReminderPlatformModule.EXTRA_KEY) ?: return
        kernelEvents(context)?.publish(WakeupDue(key))
    }
}

/** The user tapped a notice button. */
class NoticeActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val key = intent.getStringExtra(ReminderPlatformModule.EXTRA_KEY) ?: return
        val action = intent.getStringExtra(ReminderPlatformModule.EXTRA_ACTION) ?: return
        NotificationManagerCompat.from(context).cancel(key.hashCode())
        kernelEvents(context)?.publish(NoticeActionChosen(key, action))
    }
}

/** Application.onCreate (which starts the kernel) always runs before a receiver, so the bus is set by now. */
@Suppress("UNUSED_PARAMETER")
private fun kernelEvents(context: Context): EventBus? = ReminderPlatformModule.events

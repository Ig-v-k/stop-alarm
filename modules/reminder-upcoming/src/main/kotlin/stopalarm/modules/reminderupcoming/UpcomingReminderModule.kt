package stopalarm.modules.reminderupcoming

import stopalarm.core.Capabilities
import stopalarm.core.FieldCodec
import stopalarm.core.LocalTime
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.ModulesChanged
import stopalarm.core.Notice
import stopalarm.core.NoticeAction
import stopalarm.core.NoticeActionChosen
import stopalarm.core.PlannedTrip
import stopalarm.core.Points
import stopalarm.core.ProfilesChanged
import stopalarm.core.SchedulesChanged
import stopalarm.core.StartOptions
import stopalarm.core.TripStarted
import stopalarm.core.WakeupDue
import stopalarm.core.on
import stopalarm.core.plannedTrips

/** A few minutes before a planned departure: a soft notice with the expected alarm time and a "Start" button. */
class UpcomingReminderModule : Module {
    override val id = ModuleId("reminder-upcoming")
    override val title = "Напоминание о поездке"
    override val description =
        "За 5 минут до отправления по расписанию — тихое уведомление с временем будильника и кнопкой «Старт»."
    override val requires = setOf(
        Capabilities.TRIP_CONTROL,
        Capabilities.TRIP_SCHEDULE,
        Capabilities.WAKEUP_SCHEDULER,
        Capabilities.NOTICES,
    )

    private var reminder: UpcomingReminder? = null

    override fun onEnable(context: ModuleContext) {
        val reminder = UpcomingReminder(context).also { this.reminder = it }
        context.on<WakeupDue> { if (it.key == UpcomingReminder.KEY) reminder.check() }
        context.on<NoticeActionChosen> { if (it.noticeKey == UpcomingReminder.KEY) reminder.onAction(it.actionId) }
        context.on<TripStarted> { reminder.onTripStarted() }
        context.on<SchedulesChanged> { reminder.check() }
        context.on<ProfilesChanged> { reminder.check() }
        context.on<ModulesChanged> { reminder.check() }
        reminder.check()
    }

    override fun onDisable() {
        reminder?.shutDown()
        reminder = null
    }
}

internal class UpcomingReminder(private val context: ModuleContext) {
    private val settings get() = context.settings
    private val leadMillis get() = settings.int(LEAD_MINUTES_KEY, DEFAULT_LEAD_MINUTES) * LocalTime.MINUTE_MILLIS

    /** Posts the notice if a departure is close, then sets the wakeup for the next one. */
    fun check() {
        val now = context.clock.nowMillis()
        val due = context.extensions.plannedTrips(now, now + leadMillis + LocalTime.MINUTE_MILLIS)
            .firstOrNull { idOf(it) != settings.string(NOTIFIED_KEY) }
        if (due != null && context.extensions.first(Points.TRIP_CONTROL)?.activeTrip == null) post(due)
        scheduleNext(now)
    }

    fun onAction(actionId: String) {
        val pending = settings.string(PENDING_KEY)?.let(FieldCodec::decode) ?: return
        val departure = pending.getOrNull(1)?.toLongOrNull() ?: return
        dismiss()
        when (actionId) {
            ACTION_START -> {
                count(STARTED_KEY)
                context.extensions.first(Points.TRIP_CONTROL)
                    ?.start(pending[0], StartOptions(startedAtMillis = departure))
            }
            ACTION_SKIP -> count(SKIPPED_KEY)
        }
    }

    fun onTripStarted() = dismiss()

    fun shutDown() {
        context.extensions.first(Points.WAKEUP_SCHEDULER)?.cancel(KEY)
        dismiss()
    }

    private fun post(trip: PlannedTrip) {
        val profile = context.extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }
            .firstOrNull { it.id == trip.profileId } ?: return
        val control = context.extensions.first(Points.TRIP_CONTROL) ?: return
        val clock = context.clock
        val alarm = control.previewAlarm(profile.id, trip.departureMillis)
        val poster = context.extensions.first(Points.NOTICE_POSTER) ?: return
        poster.post(
            Notice(
                key = KEY,
                title = "Скоро поездка: ${profile.name}",
                text = "Отправление в ${LocalTime.format(clock, trip.departureMillis)}, " +
                    "будильник в ${LocalTime.format(clock, alarm)}. Время будильника можно изменить в приложении.",
                actions = listOf(NoticeAction(ACTION_START, "Старт"), NoticeAction(ACTION_SKIP, "Не сегодня")),
            ),
        )
        settings.putString(NOTIFIED_KEY, idOf(trip))
        settings.putString(PENDING_KEY, FieldCodec.encode(listOf(trip.profileId, trip.departureMillis.toString())))
        count(POSTED_KEY)
    }

    private fun scheduleNext(now: Long) {
        val wakeups = context.extensions.first(Points.WAKEUP_SCHEDULER) ?: return
        val next = context.extensions.plannedTrips(now, now + HORIZON_MILLIS)
            .firstOrNull { it.departureMillis - leadMillis > now && idOf(it) != settings.string(NOTIFIED_KEY) }
        if (next == null) wakeups.cancel(KEY) else wakeups.schedule(KEY, next.departureMillis - leadMillis)
    }

    private fun dismiss() {
        if (settings.string(PENDING_KEY) == null) return
        settings.putString(PENDING_KEY, null)
        context.extensions.first(Points.NOTICE_POSTER)?.dismiss(KEY)
    }

    private fun count(key: String) = settings.putInt(key, settings.int(key, 0) + 1)

    private fun idOf(trip: PlannedTrip) = "${trip.profileId}@${trip.departureMillis}"

    companion object {
        const val KEY = "reminder-upcoming"
        const val ACTION_START = "start"
        const val ACTION_SKIP = "skip"
        const val DEFAULT_LEAD_MINUTES = 5
        const val LEAD_MINUTES_KEY = "leadMinutes"
        /** Metric counters: notices shown, trips started from them, notices declined. */
        const val POSTED_KEY = "stats.posted"
        const val STARTED_KEY = "stats.started"
        const val SKIPPED_KEY = "stats.skipped"
        private const val NOTIFIED_KEY = "notified"
        private const val PENDING_KEY = "pending"
        private const val HORIZON_MILLIS = 8 * LocalTime.DAY_MILLIS
    }
}

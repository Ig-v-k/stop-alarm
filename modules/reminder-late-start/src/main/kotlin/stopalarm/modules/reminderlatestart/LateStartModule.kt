package stopalarm.modules.reminderlatestart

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

/**
 * The user boarded but forgot to tap "Start": a few minutes after a planned departure with no trip,
 * offer to start it as of the departure, so the alarm still rings at the right stop.
 */
class LateStartModule : Module {
    override val id = ModuleId("reminder-late-start")
    override val title = "Забыли нажать «Старт»"
    override val description =
        "Через 3 минуты после отправления по расписанию, если поездка не начата, предложит старт задним числом: " +
            "будильник считается от времени отправления."
    override val requires = setOf(
        Capabilities.TRIP_CONTROL,
        Capabilities.TRIP_SCHEDULE,
        Capabilities.WAKEUP_SCHEDULER,
        Capabilities.NOTICES,
    )

    private var watcher: LateStartWatcher? = null

    override fun onEnable(context: ModuleContext) {
        val watcher = LateStartWatcher(context).also { this.watcher = it }
        context.on<WakeupDue> { if (it.key == LateStartWatcher.KEY) watcher.check() }
        context.on<NoticeActionChosen> { if (it.noticeKey == LateStartWatcher.KEY) watcher.onAction(it.actionId) }
        context.on<TripStarted> { watcher.onTripStarted(it.trip.startedAtMillis) }
        context.on<SchedulesChanged> { watcher.check() }
        context.on<ProfilesChanged> { watcher.check() }
        context.on<ModulesChanged> { watcher.check() }
        watcher.check()
    }

    override fun onDisable() {
        watcher?.shutDown()
        watcher = null
    }
}

internal class LateStartWatcher(private val context: ModuleContext) {
    private val settings get() = context.settings
    private val graceMillis get() = settings.int(GRACE_MINUTES_KEY, DEFAULT_GRACE_MINUTES) * LocalTime.MINUTE_MILLIS

    /** Looks at the latest departure whose grace period is over, then sets the wakeup for the next one. */
    fun check() {
        val now = context.clock.nowMillis()
        context.extensions.plannedTrips(now - LOOK_BACK_MILLIS, now - graceMillis + TOLERANCE_MILLIS)
            .lastOrNull { idOf(it) != settings.string(CHECKED_KEY) }
            ?.let { examine(it, now) }
        scheduleNext(now)
    }

    fun onAction(actionId: String) {
        val pending = settings.string(PENDING_KEY)?.let(FieldCodec::decode) ?: return
        val departure = pending.getOrNull(1)?.toLongOrNull() ?: return
        dismiss()
        when (actionId) {
            ACTION_START -> {
                count(RESCUED_KEY)
                context.extensions.first(Points.TRIP_CONTROL)
                    ?.start(pending[0], StartOptions(startedAtMillis = departure))
            }
            ACTION_SKIP -> count(DECLINED_KEY)
        }
    }

    fun onTripStarted(startedAtMillis: Long) {
        settings.putString(LAST_START_KEY, startedAtMillis.toString())
        dismiss()
    }

    fun shutDown() {
        context.extensions.first(Points.WAKEUP_SCHEDULER)?.cancel(KEY)
        dismiss()
    }

    private fun examine(trip: PlannedTrip, now: Long) {
        settings.putString(CHECKED_KEY, idOf(trip))
        val control = context.extensions.first(Points.TRIP_CONTROL) ?: return
        if (control.activeTrip != null) return
        val lastStart = settings.string(LAST_START_KEY)?.toLongOrNull() ?: Long.MIN_VALUE
        if (lastStart >= trip.departureMillis - ALREADY_RODE_MILLIS) return
        val profile = context.extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }
            .firstOrNull { it.id == trip.profileId } ?: return
        val alarm = control.previewAlarm(profile.id, trip.departureMillis)
        // Too late to help: the alarm would ring right away, the stop is about now.
        if (alarm - now < LocalTime.MINUTE_MILLIS) return
        val clock = context.clock
        val minutesAgo = (now - trip.departureMillis) / LocalTime.MINUTE_MILLIS
        val poster = context.extensions.first(Points.NOTICE_POSTER) ?: return
        poster.post(
            Notice(
                key = KEY,
                title = "Вы уже едете? ${profile.name}",
                text = "Отправление было в ${LocalTime.format(clock, trip.departureMillis)} ($minutesAgo мин назад), " +
                    "«Старт» не нажат. Будильник будет в ${LocalTime.format(clock, alarm)}.",
                actions = listOf(
                    NoticeAction(ACTION_START, "Старт с ${LocalTime.format(clock, trip.departureMillis)}"),
                    NoticeAction(ACTION_SKIP, "Я не еду"),
                ),
            ),
        )
        settings.putString(PENDING_KEY, FieldCodec.encode(listOf(trip.profileId, trip.departureMillis.toString())))
        count(POSTED_KEY)
    }

    private fun scheduleNext(now: Long) {
        val wakeups = context.extensions.first(Points.WAKEUP_SCHEDULER) ?: return
        val next = context.extensions.plannedTrips(now - graceMillis, now + HORIZON_MILLIS)
            .firstOrNull { it.departureMillis + graceMillis > now && idOf(it) != settings.string(CHECKED_KEY) }
        if (next == null) wakeups.cancel(KEY) else wakeups.schedule(KEY, next.departureMillis + graceMillis)
    }

    private fun dismiss() {
        if (settings.string(PENDING_KEY) == null) return
        settings.putString(PENDING_KEY, null)
        context.extensions.first(Points.NOTICE_POSTER)?.dismiss(KEY)
    }

    private fun count(key: String) = settings.putInt(key, settings.int(key, 0) + 1)

    private fun idOf(trip: PlannedTrip) = "${trip.profileId}@${trip.departureMillis}"

    companion object {
        const val KEY = "reminder-late-start"
        const val ACTION_START = "start"
        const val ACTION_SKIP = "skip"
        const val DEFAULT_GRACE_MINUTES = 3
        const val GRACE_MINUTES_KEY = "graceMinutes"
        /** Metric counters: notices shown, trips rescued by a late start, notices declined. */
        const val POSTED_KEY = "stats.posted"
        const val RESCUED_KEY = "stats.rescued"
        const val DECLINED_KEY = "stats.declined"
        private const val CHECKED_KEY = "checked"
        private const val PENDING_KEY = "pending"
        private const val LAST_START_KEY = "lastStart"
        /** A trip started this long before the departure counts as that ride. */
        private const val ALREADY_RODE_MILLIS = 30 * LocalTime.MINUTE_MILLIS
        private const val LOOK_BACK_MILLIS = 2 * 60 * LocalTime.MINUTE_MILLIS
        /** OS wakeups may come a little early. */
        private const val TOLERANCE_MILLIS = 30_000L
        private const val HORIZON_MILLIS = 8 * LocalTime.DAY_MILLIS
    }
}

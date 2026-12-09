package stopalarm.core.testing

import stopalarm.core.AlarmScheduler
import stopalarm.core.Capabilities
import stopalarm.core.Clock
import stopalarm.core.Event
import stopalarm.core.Kernel
import stopalarm.core.Module
import stopalarm.core.Notice
import stopalarm.core.NoticePoster
import stopalarm.core.PlannedTrip
import stopalarm.core.TripScheduleSource
import stopalarm.core.WakeupScheduler
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.TripProfileSource
import kotlin.time.Duration

class FakeClock(var currentMillis: Long = 1_000_000L, var offsetMillis: Long = 0L) : Clock {
    override fun nowMillis() = currentMillis

    override fun utcOffsetMillis(atMillis: Long) = offsetMillis

    fun advance(duration: Duration) {
        currentMillis += duration.inWholeMilliseconds
    }
}

class RecordingAlarmScheduler : AlarmScheduler {
    val scheduled = linkedMapOf<String, Long>()
    val cancelled = mutableListOf<String>()

    override fun schedule(tripId: String, atMillis: Long) {
        scheduled[tripId] = atMillis
    }

    override fun cancel(tripId: String) {
        scheduled.remove(tripId)
        cancelled += tripId
    }
}

/** Stands in for the Android alarm module. */
class FakeSchedulerModule(val scheduler: RecordingAlarmScheduler = RecordingAlarmScheduler()) : Module {
    override val id = ModuleId("fake-scheduler")
    override val title = "Fake scheduler"
    override val description = "Records scheduled alarms"
    override val provides = setOf(Capabilities.ALARM_SCHEDULER)
    override val alwaysOn = true

    override fun onEnable(context: ModuleContext) {
        context.contribute(Points.ALARM_SCHEDULER, scheduler)
    }
}

/** Fixed profiles, so module tests do not depend on profiles-manual. */
class StaticProfilesModule(private vararg val profiles: TripProfile) : Module {
    override val id = ModuleId("static-profiles")
    override val title = "Static profiles"
    override val description = "Fixed profiles for tests"
    override val provides = setOf(Capabilities.TRIP_PROFILES)
    override val alwaysOn = true

    override fun onEnable(context: ModuleContext) {
        context.contribute(Points.TRIP_PROFILES, TripProfileSource { profiles.toList() })
    }
}

/** Every event published on the kernel's bus from now on. */
fun Kernel.recordEvents(): List<Event> {
    val recorded = mutableListOf<Event>()
    events.subscribe({ true }) { recorded += it }
    return recorded
}

/** Records wakeups by key, standing in for the platform's timed wakeups. */
class RecordingWakeups : WakeupScheduler {
    val scheduled = linkedMapOf<String, Long>()

    override fun schedule(key: String, atMillis: Long) {
        scheduled[key] = atMillis
    }

    override fun cancel(key: String) {
        scheduled.remove(key)
    }
}

/** Keeps the notices currently shown, standing in for the platform's notifications. */
class RecordingNotices : NoticePoster {
    val shown = linkedMapOf<String, Notice>()
    var postedCount = 0

    override fun post(notice: Notice) {
        shown[notice.key] = notice
        postedCount++
    }

    override fun dismiss(key: String) {
        shown.remove(key)
    }
}

/** Platform wakeups and notices for tests. */
class FakeNotificationsModule(
    val wakeups: RecordingWakeups = RecordingWakeups(),
    val notices: RecordingNotices = RecordingNotices(),
) : Module {
    override val id = ModuleId("fake-notifications")
    override val title = "Fake notifications"
    override val description = "Records wakeups and notices"
    override val provides = setOf(Capabilities.WAKEUP_SCHEDULER, Capabilities.NOTICES)
    override val alwaysOn = true

    override fun onEnable(context: ModuleContext) {
        context.contribute(Points.WAKEUP_SCHEDULER, wakeups)
        context.contribute(Points.NOTICE_POSTER, notices)
    }
}

/** Fixed planned departures, so reminder tests do not depend on a schedule module. */
class StaticScheduleModule(var trips: List<PlannedTrip> = emptyList()) : Module {
    override val id = ModuleId("static-schedule")
    override val title = "Static schedule"
    override val description = "Fixed departures for tests"
    override val provides = setOf(Capabilities.TRIP_SCHEDULE)
    override val alwaysOn = true

    override fun onEnable(context: ModuleContext) {
        context.contribute(Points.TRIP_SCHEDULES, TripScheduleSource { from, until ->
            trips.filter { it.departureMillis in from..until }
        })
    }
}

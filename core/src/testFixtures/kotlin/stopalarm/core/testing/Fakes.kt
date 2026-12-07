package stopalarm.core.testing

import stopalarm.core.AlarmScheduler
import stopalarm.core.Capabilities
import stopalarm.core.Clock
import stopalarm.core.Event
import stopalarm.core.Kernel
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.TripProfileSource
import kotlin.time.Duration

class FakeClock(var currentMillis: Long = 1_000_000L) : Clock {
    override fun nowMillis() = currentMillis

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

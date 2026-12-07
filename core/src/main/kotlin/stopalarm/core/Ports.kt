package stopalarm.core

import kotlin.time.Duration

/** Capabilities shared between modules. A module names these in provides/requires instead of naming another module. */
object Capabilities {
    val ALARM_SCHEDULER = Capability("alarm-scheduler")
    val TRIP_PROFILES = Capability("trip-profiles")
    val TRIP_CONTROL = Capability("trip-control")
}

/** All extension points. Adding a new kind of module usually starts with a new point here. */
object Points {
    val TRIP_PROFILES = ExtensionPoint<TripProfileSource>("trip-profiles")
    val PROFILE_EDITOR = ExtensionPoint<ProfileEditor>("profile-editor")
    val DURATION_ESTIMATORS = ExtensionPoint<DurationEstimator>("duration-estimators")
    val SCHEDULE_TRANSFORMERS = ExtensionPoint<ScheduleTransformer>("schedule-transformers")
    val ALARM_SCHEDULER = ExtensionPoint<AlarmScheduler>("alarm-scheduler")
    val TRIP_CONTROL = ExtensionPoint<TripControl>("trip-control")
    val IN_APP_START = ExtensionPoint<InAppStart>("in-app-start")
}

fun interface TripProfileSource {
    fun profiles(): List<TripProfile>
}

interface ProfileEditor {
    fun save(profile: TripProfile)

    fun remove(profileId: String)
}

/** One link in the chain that turns a profile's base travel time into the expected one (history, time of day...). */
interface DurationEstimator {
    /** Lower runs first. */
    val order: Int get() = 0

    fun estimate(current: Duration, profile: TripProfile, startMillis: Long): Duration
}

/** Technical change of the delay before it reaches the OS, e.g. time warp for testing. */
fun interface ScheduleTransformer {
    fun transform(delay: Duration): Duration
}

/** Port to the OS alarm. When it fires, the platform publishes [AlarmDue]. */
interface AlarmScheduler {
    fun schedule(tripId: String, atMillis: Long)

    fun cancel(tripId: String)
}

/** Lifecycle of the single active trip. */
interface TripControl {
    val activeTrip: Trip?

    fun start(profileId: String): Trip

    fun cancel()

    fun stopAlarm()
}

/** Present when some launcher allows starting a trip from inside the app. */
fun interface InAppStart {
    fun start(profileId: String)
}

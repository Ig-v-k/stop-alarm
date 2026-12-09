package stopalarm.core

import kotlin.time.Duration

/** Capabilities shared between modules. A module names these in provides/requires instead of naming another module. */
object Capabilities {
    val ALARM_SCHEDULER = Capability("alarm-scheduler")
    val TRIP_PROFILES = Capability("trip-profiles")
    val TRIP_CONTROL = Capability("trip-control")
    val TRIP_SCHEDULE = Capability("trip-schedule")
    val WAKEUP_SCHEDULER = Capability("wakeup-scheduler")
    val NOTICES = Capability("notices")
    val SCHEDULE_EDITOR = Capability("schedule-editor")
    val PROFILE_EDITOR = Capability("profile-editor")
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
    val TRIP_SCHEDULES = ExtensionPoint<TripScheduleSource>("trip-schedules")
    val SCHEDULE_EDITOR = ExtensionPoint<ScheduleEditor>("schedule-editor")
    val WAKEUP_SCHEDULER = ExtensionPoint<WakeupScheduler>("wakeup-scheduler")
    val NOTICE_POSTER = ExtensionPoint<NoticePoster>("notice-poster")
    val SUGGESTIONS = ExtensionPoint<SuggestionSource>("suggestions")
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

/**
 * How a trip starts. [startedAtMillis] backdates (or postdates) the start, e.g. the user boarded
 * at the planned departure but forgot to tap "Start". [alarmAtMillis] is an alarm time the user chose;
 * without it the timer computes one from the start.
 */
data class StartOptions(val startedAtMillis: Long? = null, val alarmAtMillis: Long? = null)

/** Lifecycle of the single active trip. */
interface TripControl {
    val activeTrip: Trip?

    fun start(profileId: String, options: StartOptions = StartOptions()): Trip

    /** The alarm time a trip of [profileId] starting at [startMillis] would get, before technical transformers. */
    fun previewAlarm(profileId: String, startMillis: Long): Long

    /** Moves the alarm of the running, not yet ringing trip to a time the user chose. */
    fun moveAlarm(atMillis: Long)

    fun cancel()

    fun stopAlarm()
}

/** Present when some launcher allows starting a trip from inside the app. */
fun interface InAppStart {
    fun start(profileId: String)
}

/** One expected departure of a route, from a schedule the user typed or one learned from habits. */
data class PlannedTrip(val profileId: String, val departureMillis: Long, val source: String)

/** Planned departures in a time window. Several sources may plan the same ride: see [mergePlanned]. */
fun interface TripScheduleSource {
    fun planned(fromMillis: Long, untilMillis: Long): List<PlannedTrip>
}

/**
 * Departures of all sources in the window, sorted, with near-duplicates of one route merged into the earliest.
 * Only routes that still exist: a schedule may outlive its deleted route, and such a ride cannot start.
 */
fun Extensions.plannedTrips(fromMillis: Long, untilMillis: Long, mergeWithinMillis: Long = 20 * 60_000L): List<PlannedTrip> {
    val routes = all(Points.TRIP_PROFILES).flatMap { it.profiles() }.map { it.id }.toSet()
    val planned = all(Points.TRIP_SCHEDULES).flatMap { it.planned(fromMillis, untilMillis) }.filter { it.profileId in routes }
    return mergePlanned(planned, mergeWithinMillis)
}

fun mergePlanned(trips: List<PlannedTrip>, mergeWithinMillis: Long): List<PlannedTrip> {
    val merged = mutableListOf<PlannedTrip>()
    for (trip in trips.sortedBy { it.departureMillis }) {
        val duplicate = merged.any {
            it.profileId == trip.profileId && trip.departureMillis - it.departureMillis <= mergeWithinMillis
        }
        if (!duplicate) merged += trip
    }
    return merged
}

/** A weekly departure: on [weekdays] (Monday = 0) at [minuteOfDay] local time. */
data class WeeklySlot(val weekdays: Set<Int>, val minuteOfDay: Int)

/** Edits the weekly departures of routes. */
interface ScheduleEditor {
    fun slots(profileId: String): List<WeeklySlot>

    fun save(profileId: String, slots: List<WeeklySlot>)
}

/** Port to a timed wakeup of the app, independent of the trip alarm. When due, the platform publishes [WakeupDue]. */
interface WakeupScheduler {
    /** One wakeup per key; scheduling again moves it. */
    fun schedule(key: String, atMillis: Long)

    fun cancel(key: String)
}

/** A soft notification with buttons. A tap publishes [NoticeActionChosen]. */
data class Notice(val key: String, val title: String, val text: String, val actions: List<NoticeAction>)

data class NoticeAction(val id: String, val label: String)

/** Port to the platform's notifications. One notice per key; posting again replaces it. */
interface NoticePoster {
    fun post(notice: Notice)

    fun dismiss(key: String)
}

/**
 * An in-app hint the user may accept or wave away: the app never changes routes or schedules on its own.
 * Actions reuse [NoticeAction]; the source handles the choice in [SuggestionSource.choose].
 */
data class Suggestion(val id: String, val title: String, val text: String, val actions: List<NoticeAction>)

/** Hints of one module, shown on the trip screen. After a choice the source publishes [SuggestionsChanged]. */
interface SuggestionSource {
    fun suggestions(): List<Suggestion>

    fun choose(suggestionId: String, actionId: String)
}

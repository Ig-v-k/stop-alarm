package stopalarm.modules.timer

import stopalarm.core.AlarmFired
import stopalarm.core.AlarmMoved
import stopalarm.core.AlarmStopped
import stopalarm.core.ModuleContext
import stopalarm.core.Points
import stopalarm.core.StartOptions
import stopalarm.core.Trip
import stopalarm.core.TripCancelled
import stopalarm.core.TripCodec
import stopalarm.core.TripControl
import stopalarm.core.TripProfile
import stopalarm.core.TripStarted
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds

internal class TimerController(private val context: ModuleContext) : TripControl {
    override var activeTrip: Trip? = context.settings.string(ACTIVE_TRIP_KEY)?.let(TripCodec::decodeTrip)
        private set

    override fun start(profileId: String, options: StartOptions): Trip {
        val profile = profile(profileId)
        cancel()
        val now = context.clock.nowMillis()
        val startedAt = options.startedAtMillis ?: now
        val plannedAlarm = maxOf(options.alarmAtMillis ?: alarmFor(profile, startedAt), now)
        val delay = context.extensions.all(Points.SCHEDULE_TRANSFORMERS)
            .fold((plannedAlarm - now).milliseconds) { current, transformer -> transformer.transform(current) }
        val trip = Trip(
            id = "trip-$now",
            profile = profile,
            startedAtMillis = startedAt,
            alarmAtMillis = now + delay.inWholeMilliseconds,
            alarmChosen = options.alarmAtMillis != null,
        )
        save(trip)
        scheduler().schedule(trip.id, trip.alarmAtMillis)
        context.events.publish(TripStarted(trip))
        return trip
    }

    override fun previewAlarm(profileId: String, startMillis: Long): Long = alarmFor(profile(profileId), startMillis)

    override fun moveAlarm(atMillis: Long) {
        val trip = activeTrip?.takeIf { !it.ringing } ?: return
        val moved = trip.copy(alarmAtMillis = maxOf(atMillis, context.clock.nowMillis()), alarmChosen = true)
        save(moved)
        scheduler().schedule(moved.id, moved.alarmAtMillis)
        context.events.publish(AlarmMoved(moved))
    }

    private fun alarmFor(profile: TripProfile, startMillis: Long): Long {
        val travelTime = context.extensions.all(Points.DURATION_ESTIMATORS)
            .sortedBy { it.order }
            .fold(profile.travelTime) { current, estimator -> estimator.estimate(current, profile, startMillis) }
        return startMillis + (travelTime - profile.warningLead).coerceAtLeast(Duration.ZERO).inWholeMilliseconds
    }

    private fun profile(profileId: String): TripProfile = context.extensions.all(Points.TRIP_PROFILES)
        .flatMap { it.profiles() }
        .firstOrNull { it.id == profileId }
        ?: throw IllegalArgumentException("Маршрут не найден: $profileId")

    override fun cancel() {
        val trip = activeTrip ?: return
        context.extensions.first(Points.ALARM_SCHEDULER)?.cancel(trip.id)
        save(null)
        context.events.publish(TripCancelled(trip))
    }

    override fun stopAlarm() {
        val trip = activeTrip?.takeIf { it.ringing } ?: return
        save(null)
        context.events.publish(AlarmStopped(trip))
    }

    fun onAlarmDue(tripId: String) {
        val trip = activeTrip?.takeIf { it.id == tripId && !it.ringing } ?: return
        val ringingTrip = trip.copy(ringing = true)
        save(ringingTrip)
        context.events.publish(AlarmFired(ringingTrip))
    }

    /** After an app restart or reboot the OS may have lost the alarm: set it again, at once if it is overdue. */
    fun restoreSchedule() {
        val trip = activeTrip?.takeIf { !it.ringing } ?: return
        scheduler().schedule(trip.id, maxOf(trip.alarmAtMillis, context.clock.nowMillis()))
    }

    private fun scheduler() = context.extensions.first(Points.ALARM_SCHEDULER)
        ?: throw IllegalStateException("Нет системного будильника")

    private fun save(trip: Trip?) {
        activeTrip = trip
        context.settings.putString(ACTIVE_TRIP_KEY, trip?.let(TripCodec::encodeTrip))
    }

    private companion object {
        const val ACTIVE_TRIP_KEY = "activeTrip"
    }
}

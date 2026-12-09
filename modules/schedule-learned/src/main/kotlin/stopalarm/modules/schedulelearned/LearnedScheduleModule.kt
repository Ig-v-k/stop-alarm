package stopalarm.modules.schedulelearned

import stopalarm.core.Capabilities
import stopalarm.core.FieldCodec
import stopalarm.core.Habits
import stopalarm.core.LocalTime
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.PlannedTrip
import stopalarm.core.Points
import stopalarm.core.SchedulesChanged
import stopalarm.core.TripScheduleSource
import stopalarm.core.TripStarted
import stopalarm.core.on

/**
 * Predicts departures from habits: a route started on the same weekday at about the same time
 * at least [Habits.MIN_OCCURRENCES] times in the last weeks is expected again.
 */
class LearnedScheduleModule : Module {
    override val id = ModuleId("schedule-learned")
    override val title = "Расписание по привычкам"
    override val description =
        "Запоминает, когда вы обычно едете (3 раза в тот же день недели примерно в то же время), и ждёт поездку снова."
    override val provides = setOf(Capabilities.TRIP_SCHEDULE)

    override fun onEnable(context: ModuleContext) {
        val schedule = LearnedSchedule(context)
        context.contribute(Points.TRIP_SCHEDULES, schedule)
        context.on<TripStarted> { schedule.record(it.trip.profile.id, it.trip.startedAtMillis) }
    }
}

internal class LearnedSchedule(private val context: ModuleContext) : TripScheduleSource {
    private data class Start(val profileId: String, val atMillis: Long)

    fun record(profileId: String, atMillis: Long) {
        val horizon = atMillis - KEEP_DAYS * LocalTime.DAY_MILLIS
        val kept = starts().filter { it.atMillis >= horizon } + Start(profileId, atMillis)
        context.settings.putString(
            STARTS_KEY,
            FieldCodec.encodeRows(kept.takeLast(MAX_RECORDS).map { listOf(it.profileId, it.atMillis.toString()) }),
        )
        context.events.publish(SchedulesChanged)
    }

    override fun planned(fromMillis: Long, untilMillis: Long): List<PlannedTrip> {
        val clock = context.clock
        val startsByProfile = starts().groupBy({ it.profileId }, { it.atMillis })
        val firstDay = LocalTime.dayIndex(clock, fromMillis)
        val lastDay = LocalTime.dayIndex(clock, untilMillis)
        return (firstDay..lastDay).flatMap { day ->
            startsByProfile.mapNotNull { (profileId, starts) ->
                Habits.usualMinute(clock, starts, day)?.let { PlannedTrip(profileId, LocalTime.at(clock, day, it), SOURCE) }
            }
        }.filter { it.departureMillis in fromMillis..untilMillis }.sortedBy { it.departureMillis }
    }

    private fun starts(): List<Start> =
        FieldCodec.decodeRows(context.settings.string(STARTS_KEY).orEmpty()).mapNotNull { fields ->
            val atMillis = fields.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            Start(fields[0], atMillis)
        }

    companion object {
        const val SOURCE = "schedule-learned"
        private const val KEEP_DAYS = 35
        private const val MAX_RECORDS = 200
        private const val STARTS_KEY = "starts"
    }
}

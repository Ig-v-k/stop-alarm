package stopalarm.modules.scheduleweekly

import stopalarm.core.Capabilities
import stopalarm.core.FieldCodec
import stopalarm.core.LocalTime
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.NoticeAction
import stopalarm.core.PlannedTrip
import stopalarm.core.Points
import stopalarm.core.ScheduleEditor
import stopalarm.core.SchedulesChanged
import stopalarm.core.Suggestion
import stopalarm.core.SuggestionSource
import stopalarm.core.SuggestionsChanged
import stopalarm.core.TripScheduleSource
import stopalarm.core.WeeklySlot

/** Departures the user types in: route, weekdays, time. Works offline, like a printed timetable. */
class WeeklyScheduleModule : Module {
    override val id = ModuleId("schedule-weekly")
    override val title = "Расписание поездок"
    override val description = "Дни недели и время отправления для маршрута. По нему приложение напоминает о поездке."
    override val provides = setOf(Capabilities.TRIP_SCHEDULE, Capabilities.SCHEDULE_EDITOR)

    override fun onEnable(context: ModuleContext) {
        val store = WeeklyScheduleStore(context)
        context.contribute(Points.TRIP_SCHEDULES, store)
        context.contribute(Points.SCHEDULE_EDITOR, store)
        context.contribute(Points.SUGGESTIONS, store)
    }
}

internal class WeeklyScheduleStore(private val context: ModuleContext) : TripScheduleSource, ScheduleEditor, SuggestionSource {
    override fun slots(profileId: String): List<WeeklySlot> = rows().filter { it.first == profileId }.map { it.second }

    override fun save(profileId: String, slots: List<WeeklySlot>) {
        val kept = rows().filterNot { it.first == profileId }
        val added = slots.filter { it.weekdays.isNotEmpty() && it.minuteOfDay in 0 until LocalTime.DAY_MINUTES }
            .map { profileId to it }
        val encoded = (kept + added).map { (id, slot) -> listOf(id, mask(slot.weekdays).toString(), slot.minuteOfDay.toString()) }
        context.settings.putString(SLOTS_KEY, FieldCodec.encodeRows(encoded))
        // Once there is a schedule, the "empty schedule" hint may come back if it is emptied again.
        if (encoded.isNotEmpty()) context.settings.putString(EMPTY_HINT_HIDDEN_KEY, null)
        context.events.publish(SchedulesChanged)
    }

    /** Hint while the schedule is empty: without it the reminders and the "planned" card have nothing to show. */
    override fun suggestions(): List<Suggestion> {
        if (rows().isNotEmpty() || context.settings.string(EMPTY_HINT_HIDDEN_KEY) != null) return emptyList()
        return listOf(
            Suggestion(
                id = EMPTY_HINT_ID,
                title = "Расписание пока пустое",
                text = "Добавьте маршруту дни и время отправления на вкладке «Маршруты». " +
                    "Тогда приложение подскажет о поездке заранее.",
                actions = listOf(NoticeAction(ACTION_HIDE, "Скрыть")),
            ),
        )
    }

    override fun choose(suggestionId: String, actionId: String) {
        if (suggestionId != EMPTY_HINT_ID || actionId != ACTION_HIDE) return
        context.settings.putString(EMPTY_HINT_HIDDEN_KEY, "true")
        context.events.publish(SuggestionsChanged)
    }

    override fun planned(fromMillis: Long, untilMillis: Long): List<PlannedTrip> {
        val clock = context.clock
        val rows = rows()
        val firstDay = LocalTime.dayIndex(clock, fromMillis)
        val lastDay = LocalTime.dayIndex(clock, untilMillis)
        return (firstDay..lastDay).flatMap { day ->
            val weekday = LocalTime.weekdayOfDay(day)
            rows.filter { weekday in it.second.weekdays }
                .map { (profileId, slot) -> PlannedTrip(profileId, LocalTime.at(clock, day, slot.minuteOfDay), SOURCE) }
        }.filter { it.departureMillis in fromMillis..untilMillis }.sortedBy { it.departureMillis }
    }

    private fun rows(): List<Pair<String, WeeklySlot>> =
        FieldCodec.decodeRows(context.settings.string(SLOTS_KEY).orEmpty()).mapNotNull { fields ->
            if (fields.size != 3) return@mapNotNull null
            val mask = fields[1].toIntOrNull() ?: return@mapNotNull null
            val minute = fields[2].toIntOrNull() ?: return@mapNotNull null
            fields[0] to WeeklySlot((0..6).filter { mask and (1 shl it) != 0 }.toSet(), minute)
        }

    private fun mask(weekdays: Set<Int>) = weekdays.filter { it in 0..6 }.fold(0) { acc, day -> acc or (1 shl day) }

    companion object {
        const val SOURCE = "schedule-weekly"
        const val EMPTY_HINT_ID = "schedule-empty"
        const val ACTION_HIDE = "hide"
        private const val SLOTS_KEY = "slots"
        private const val EMPTY_HINT_HIDDEN_KEY = "emptyHintHidden"
    }
}

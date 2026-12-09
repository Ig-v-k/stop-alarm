package stopalarm.modules.schedulesuggest

import stopalarm.core.Capabilities
import stopalarm.core.FieldCodec
import stopalarm.core.Habits
import stopalarm.core.LocalTime
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.NoticeAction
import stopalarm.core.Points
import stopalarm.core.Suggestion
import stopalarm.core.SuggestionSource
import stopalarm.core.SuggestionsChanged
import stopalarm.core.TripStarted
import stopalarm.core.WeeklySlot
import stopalarm.core.on
import kotlin.math.abs

/**
 * Notices habits (same weekday, about the same time, 3 times) and offers to put them into the schedule.
 * Nothing changes until the user taps "Add": the schedule stays the user's own.
 */
class ScheduleSuggestModule : Module {
    override val id = ModuleId("schedule-suggest")
    override val title = "Подсказки для расписания"
    override val description =
        "Замечает, когда вы обычно ездите, и предлагает добавить это время в расписание. Сам ничего не меняет."
    override val requires = setOf(Capabilities.SCHEDULE_EDITOR, Capabilities.TRIP_PROFILES)

    override fun onEnable(context: ModuleContext) {
        val advisor = ScheduleAdvisor(context)
        context.contribute(Points.SUGGESTIONS, advisor)
        context.on<TripStarted> { advisor.record(it.trip.profile.id, it.trip.startedAtMillis) }
    }
}

internal class ScheduleAdvisor(private val context: ModuleContext) : SuggestionSource {
    private data class Start(val profileId: String, val atMillis: Long)

    private data class Offer(val profileId: String, val slot: WeeklySlot) {
        val id = "${profileId}|${slot.weekdays.sorted().joinToString(",")}|${slot.minuteOfDay}"
    }

    fun record(profileId: String, atMillis: Long) {
        val horizon = atMillis - KEEP_DAYS * LocalTime.DAY_MILLIS
        val kept = starts().filter { it.atMillis >= horizon } + Start(profileId, atMillis)
        context.settings.putString(
            STARTS_KEY,
            FieldCodec.encodeRows(kept.takeLast(MAX_RECORDS).map { listOf(it.profileId, it.atMillis.toString()) }),
        )
        context.events.publish(SuggestionsChanged)
    }

    override fun suggestions(): List<Suggestion> {
        val profiles = context.extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }.associateBy { it.id }
        return offers().mapNotNull { offer ->
            val profile = profiles[offer.profileId] ?: return@mapNotNull null
            val days = weekdaysText(offer.slot.weekdays)
            val time = LocalTime.formatMinute(offer.slot.minuteOfDay)
            Suggestion(
                id = offer.id,
                title = "Добавить в расписание: ${profile.name}?",
                text = "Вы несколько раз ездили по этому маршруту ($days) около $time. " +
                    "Если добавить, приложение будет подсказывать о поездке заранее.",
                actions = listOf(NoticeAction(ACTION_ADD, "Добавить: $days $time"), NoticeAction(ACTION_DISMISS, "Не надо")),
            )
        }
    }

    override fun choose(suggestionId: String, actionId: String) {
        val offer = offers().firstOrNull { it.id == suggestionId } ?: return
        when (actionId) {
            ACTION_ADD -> {
                val editor = context.extensions.first(Points.SCHEDULE_EDITOR) ?: return
                editor.save(offer.profileId, editor.slots(offer.profileId) + offer.slot)
                count(ADDED_KEY)
            }
            ACTION_DISMISS -> {
                val dismissed = dismissed() + offer.id
                context.settings.putString(DISMISSED_KEY, FieldCodec.encode(dismissed.takeLast(MAX_DISMISSED)))
                count(DISMISSED_COUNT_KEY)
            }
            else -> return
        }
        context.events.publish(SuggestionsChanged)
    }

    /** Habits not yet in the schedule and not waved away. Weekdays the schedule already covers are left out. */
    private fun offers(): List<Offer> {
        val editor = context.extensions.first(Points.SCHEDULE_EDITOR) ?: return emptyList()
        val clock = context.clock
        val today = LocalTime.dayIndex(clock, clock.nowMillis())
        val dismissed = dismissed().toSet()
        return starts().groupBy({ it.profileId }, { it.atMillis }).flatMap { (profileId, starts) ->
            val existing = editor.slots(profileId)
            Habits.weeklySlots(clock, starts, today).mapNotNull { habit ->
                val uncovered = habit.weekdays.filterNot { day ->
                    existing.any { day in it.weekdays && abs(it.minuteOfDay - habit.minuteOfDay) <= COVERED_MINUTES }
                }.toSet()
                if (uncovered.isEmpty()) null else Offer(profileId, habit.copy(weekdays = uncovered))
            }
        }.filterNot { it.id in dismissed }
    }

    private fun starts(): List<Start> =
        FieldCodec.decodeRows(context.settings.string(STARTS_KEY).orEmpty()).mapNotNull { fields ->
            val atMillis = fields.getOrNull(1)?.toLongOrNull() ?: return@mapNotNull null
            Start(fields[0], atMillis)
        }

    private fun dismissed(): List<String> =
        context.settings.string(DISMISSED_KEY)?.let(FieldCodec::decode)?.filter { it.isNotEmpty() }.orEmpty()

    private fun count(key: String) = context.settings.putInt(key, context.settings.int(key, 0) + 1)

    private fun weekdaysText(weekdays: Set<Int>): String = when (weekdays) {
        (0..6).toSet() -> "ежедневно"
        (0..4).toSet() -> "Пн–Пт"
        else -> weekdays.sorted().joinToString(", ") { WEEKDAY_NAMES[it] }
    }

    companion object {
        const val ACTION_ADD = "add"
        const val ACTION_DISMISS = "dismiss"
        /** Metric counters: suggestions accepted and waved away. */
        const val ADDED_KEY = "stats.added"
        const val DISMISSED_COUNT_KEY = "stats.dismissed"
        private const val COVERED_MINUTES = 20
        private const val KEEP_DAYS = 35
        private const val MAX_RECORDS = 200
        private const val MAX_DISMISSED = 50
        private const val STARTS_KEY = "starts"
        private const val DISMISSED_KEY = "dismissed"
        private val WEEKDAY_NAMES = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")
    }
}

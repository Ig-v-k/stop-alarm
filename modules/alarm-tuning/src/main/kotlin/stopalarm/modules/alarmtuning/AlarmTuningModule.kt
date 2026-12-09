package stopalarm.modules.alarmtuning

import stopalarm.core.AlarmMoved
import stopalarm.core.Capabilities
import stopalarm.core.FieldCodec
import stopalarm.core.LocalTime
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.NoticeAction
import stopalarm.core.Points
import stopalarm.core.Suggestion
import stopalarm.core.SuggestionSource
import stopalarm.core.SuggestionsChanged
import stopalarm.core.Trip
import stopalarm.core.TripStarted
import stopalarm.core.on
import kotlin.math.abs
import kotlin.math.roundToLong
import kotlin.time.Duration.Companion.minutes

/**
 * Compares the alarm the user chose with the computed one. When the user shifts it the same way
 * on the last trips of a route, offers to change the route's "wake before the stop" lead.
 */
class AlarmTuningModule : Module {
    override val id = ModuleId("alarm-tuning")
    override val title = "Подстройка будильника"
    override val description =
        "Если вы 3 поездки подряд сдвигаете будильник одинаково, предложит изменить запас маршрута. Сам ничего не меняет."
    override val requires = setOf(Capabilities.TRIP_CONTROL, Capabilities.PROFILE_EDITOR)

    override fun onEnable(context: ModuleContext) {
        val tuner = AlarmTuner(context)
        context.contribute(Points.SUGGESTIONS, tuner)
        context.on<TripStarted> { tuner.record(it.trip) }
        context.on<AlarmMoved> { tuner.record(it.trip) }
    }
}

internal class AlarmTuner(private val context: ModuleContext) : SuggestionSource {
    /** Minutes the user moved the alarm on one trip: negative = earlier. 0 = took the computed time. */
    private data class Shift(val profileId: String, val tripId: String, val minutes: Long)

    private data class Offer(val profileId: String, val shiftMinutes: Long, val newLeadMinutes: Long) {
        val id = "$profileId|$shiftMinutes"
    }

    fun record(trip: Trip) {
        // A time warp shifts every alarm: such trips say nothing about the user's choice.
        if (context.extensions.all(Points.SCHEDULE_TRANSFORMERS).isNotEmpty()) return
        val minutes = if (trip.alarmChosen) shiftOf(trip) ?: return else 0L
        val others = shifts().filterNot { it.tripId == trip.id }
        val ofRoute = (others.filter { it.profileId == trip.profile.id } + Shift(trip.profile.id, trip.id, minutes))
            .takeLast(KEEP_PER_ROUTE)
        save(others.filterNot { it.profileId == trip.profile.id } + ofRoute)
        context.events.publish(SuggestionsChanged)
    }

    override fun suggestions(): List<Suggestion> = offers().map { offer ->
        val profile = profile(offer.profileId)!!
        val direction = if (offer.shiftMinutes < 0) "раньше" else "позже"
        Suggestion(
            id = offer.id,
            title = "Будить на маршруте «${profile.name}» иначе?",
            text = "Последние $STREAK поездки вы сами сдвигали будильник на ${abs(offer.shiftMinutes)} мин $direction. " +
                "Сейчас будильник за ${profile.warningLead.inWholeMinutes} мин до остановки.",
            actions = listOf(
                NoticeAction(ACTION_APPLY, "Будить за ${offer.newLeadMinutes} мин"),
                NoticeAction(ACTION_KEEP, "Оставить"),
            ),
        )
    }

    override fun choose(suggestionId: String, actionId: String) {
        val offer = offers().firstOrNull { it.id == suggestionId } ?: return
        when (actionId) {
            ACTION_APPLY -> {
                val profile = profile(offer.profileId) ?: return
                val editor = context.extensions.first(Points.PROFILE_EDITOR) ?: return
                editor.save(profile.copy(warningLead = offer.newLeadMinutes.minutes))
                count(APPLIED_KEY)
            }
            ACTION_KEEP -> count(KEPT_KEY)
            else -> return
        }
        // Start counting afresh either way: the same streak is not offered twice.
        save(shifts().filterNot { it.profileId == offer.profileId })
        context.events.publish(SuggestionsChanged)
    }

    /** Routes whose last [STREAK] trips were shifted the same way, by about the same minutes. */
    private fun offers(): List<Offer> = shifts().groupBy { it.profileId }.mapNotNull { (profileId, routeShifts) ->
        val profile = profile(profileId) ?: return@mapNotNull null
        val last = routeShifts.takeLast(STREAK).map { it.minutes }
        if (last.size < STREAK || last.any { it == 0L }) return@mapNotNull null
        if (last.any { it < 0 } && last.any { it > 0 }) return@mapNotNull null
        if (last.max() - last.min() > TOLERANCE_MINUTES) return@mapNotNull null
        val shift = last.sorted()[last.size / 2]
        // Earlier alarm = longer lead before the stop.
        val newLead = profile.warningLead.inWholeMinutes - shift
        if (newLead < 0 || newLead >= profile.travelTime.inWholeMinutes) return@mapNotNull null
        Offer(profileId, shift, newLead)
    }

    private fun shiftOf(trip: Trip): Long? {
        val control = context.extensions.first(Points.TRIP_CONTROL) ?: return null
        val computed = runCatching { control.previewAlarm(trip.profile.id, trip.startedAtMillis) }.getOrNull() ?: return null
        return ((trip.alarmAtMillis - computed).toDouble() / LocalTime.MINUTE_MILLIS).roundToLong()
    }

    private fun profile(profileId: String) =
        context.extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }.firstOrNull { it.id == profileId }

    private fun shifts(): List<Shift> =
        FieldCodec.decodeRows(context.settings.string(SHIFTS_KEY).orEmpty()).mapNotNull { fields ->
            val minutes = fields.getOrNull(2)?.toLongOrNull() ?: return@mapNotNull null
            Shift(fields[0], fields[1], minutes)
        }

    private fun save(shifts: List<Shift>) {
        context.settings.putString(
            SHIFTS_KEY,
            FieldCodec.encodeRows(shifts.map { listOf(it.profileId, it.tripId, it.minutes.toString()) }),
        )
    }

    private fun count(key: String) = context.settings.putInt(key, context.settings.int(key, 0) + 1)

    companion object {
        const val ACTION_APPLY = "apply"
        const val ACTION_KEEP = "keep"
        const val STREAK = 3
        /** Metric counters: offers accepted and declined. */
        const val APPLIED_KEY = "stats.applied"
        const val KEPT_KEY = "stats.kept"
        private const val TOLERANCE_MINUTES = 1
        private const val KEEP_PER_ROUTE = 5
        private const val SHIFTS_KEY = "shifts"
    }
}

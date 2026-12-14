package stopalarm.modules.departureactual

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
import stopalarm.core.Suggestion
import stopalarm.core.SuggestionSource
import stopalarm.core.SuggestionsChanged
import stopalarm.core.Trip
import stopalarm.core.TripStarted
import stopalarm.core.WakeupDue
import stopalarm.core.on
import stopalarm.core.plannedTrips
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The bus rarely leaves exactly on time. At the planned departure the module shows a notice whose "Start"
 * counts from the moment of the tap, not from the timetable. Each such start is kept as a correction
 * of that departure (the timetable itself stays as typed); once the corrections agree, the module offers
 * to move the departure in the schedule to the smoothed time.
 */
class DepartureActualModule : Module {
    override val id = ModuleId("departure-actual")
    override val title = "Фактическое отправление"
    override val description =
        "В момент отправления по расписанию — уведомление «Старт сейчас»: будильник считается от нажатия. " +
            "Запоминает, во сколько вы реально уехали, и, если отправление стабильно другое, предложит поправить расписание."
    override val requires = setOf(
        Capabilities.TRIP_CONTROL,
        Capabilities.TRIP_SCHEDULE,
        Capabilities.WAKEUP_SCHEDULER,
        Capabilities.NOTICES,
    )

    private var watcher: DepartureWatcher? = null

    override fun onEnable(context: ModuleContext) {
        val watcher = DepartureWatcher(context).also { this.watcher = it }
        context.contribute(Points.SUGGESTIONS, watcher)
        context.on<WakeupDue> { if (it.key == DepartureWatcher.KEY) watcher.check() }
        context.on<NoticeActionChosen> { if (it.noticeKey == DepartureWatcher.KEY) watcher.onAction(it.actionId) }
        context.on<TripStarted> { watcher.onTripStarted(it.trip) }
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

/** One real start near a planned departure: [deltaMinutes] after the timetable's [plannedMinute] (negative = earlier). */
internal data class Correction(val profileId: String, val plannedMinute: Int, val startedAtMillis: Long, val deltaMinutes: Int) {
    val slotKey get() = "$profileId@$plannedMinute"
}

internal class DepartureWatcher(private val context: ModuleContext) : SuggestionSource {
    private val settings get() = context.settings

    /** Posts the notice when a departure is (about to be) due, drops an expired one, then sets the next wakeup. */
    fun check() {
        val now = context.clock.nowMillis()
        pendingDeparture()?.let { if (now >= it + EXPIRE_MILLIS) dismiss() }
        val due = context.extensions.plannedTrips(now - EXPIRE_MILLIS, now + MAX_EARLY_MILLIS + TOLERANCE_MILLIS)
            .firstOrNull { postAt(it) <= now + TOLERANCE_MILLIS && it.departureMillis + EXPIRE_MILLIS > now && idOf(it) != settings.string(NOTIFIED_KEY) }
        if (due != null && context.extensions.first(Points.TRIP_CONTROL)?.activeTrip == null) post(due)
        scheduleNext(now)
    }

    fun onAction(actionId: String) {
        val pending = settings.string(PENDING_KEY)?.let(FieldCodec::decode) ?: return
        dismiss()
        when (actionId) {
            ACTION_START_NOW -> {
                count(STARTED_KEY)
                // No backdating: the trip counts from the tap, when the user actually boarded.
                context.extensions.first(Points.TRIP_CONTROL)?.start(pending[0])
            }
            ACTION_SKIP -> count(SKIPPED_KEY)
        }
        check()
    }

    /** Any start of a route close to its planned departure is a correction of that departure. */
    fun onTripStarted(trip: Trip) {
        dismiss()
        record(trip)
        check()
    }

    fun shutDown() {
        context.extensions.first(Points.WAKEUP_SCHEDULER)?.cancel(KEY)
        dismiss()
    }

    override fun suggestions(): List<Suggestion> = offers().map { offer ->
        val profile = profile(offer.profileId)!!
        val planned = LocalTime.formatMinute(offer.plannedMinute)
        val smoothed = LocalTime.formatMinute(offer.smoothedMinute)
        val actual = offer.minutes.joinToString(", ") { ":" + (it % 60).toString().padStart(2, '0') }
        Suggestion(
            id = offer.id,
            title = "Отправление «${profile.name}» в $smoothed, а не в $planned?",
            text = "По расписанию $planned, а последние поездки начинались в $actual. Сглаженное время — $smoothed.",
            actions = listOf(
                NoticeAction(ACTION_APPLY, "Поставить $smoothed"),
                NoticeAction(ACTION_KEEP, "Оставить $planned"),
            ),
        )
    }

    override fun choose(suggestionId: String, actionId: String) {
        val offer = offers().firstOrNull { it.id == suggestionId } ?: return
        when (actionId) {
            ACTION_APPLY -> {
                val editor = context.extensions.first(Points.SCHEDULE_EDITOR) ?: return
                val slots = editor.slots(offer.profileId)
                editor.save(offer.profileId, slots.map { if (it.minuteOfDay == offer.plannedMinute) it.copy(minuteOfDay = offer.smoothedMinute) else it })
                count(APPLIED_KEY)
            }
            ACTION_KEEP -> count(KEPT_KEY)
            else -> return
        }
        // Start afresh either way: the same corrections are not offered twice.
        save(corrections().filterNot { it.slotKey == offer.slotKey })
        context.events.publish(SuggestionsChanged)
    }

    /** Smoothed departure: the timetable minute plus the median of the last corrections, once there are enough. */
    fun smoothedMinute(profileId: String, plannedMinute: Int): Int? {
        val deltas = corrections().filter { it.profileId == profileId && it.plannedMinute == plannedMinute }.map { it.deltaMinutes }
        if (deltas.size < MIN_CORRECTIONS) return null
        return plannedMinute + deltas.sorted()[deltas.size / 2]
    }

    private fun record(trip: Trip) {
        val planned = nearestPlanned(trip) ?: return
        // Started exactly at the timetable (a reminder's start or a late start): says nothing about the real departure.
        if (trip.startedAtMillis == planned.departureMillis) return
        val delta = ((trip.startedAtMillis - planned.departureMillis).toDouble() / LocalTime.MINUTE_MILLIS).roundToInt()
        val correction = Correction(planned.profileId, LocalTime.minuteOfDay(context.clock, planned.departureMillis), trip.startedAtMillis, delta)
        val others = corrections().filterNot { it.slotKey == correction.slotKey }
        val ofSlot = (corrections().filter { it.slotKey == correction.slotKey } + correction).takeLast(KEEP_PER_SLOT)
        save(others + ofSlot)
        count(RECORDED_KEY)
        context.events.publish(SuggestionsChanged)
    }

    private fun nearestPlanned(trip: Trip): PlannedTrip? =
        context.extensions.plannedTrips(trip.startedAtMillis - MATCH_AFTER_MILLIS, trip.startedAtMillis + MATCH_BEFORE_MILLIS)
            .filter { it.profileId == trip.profile.id }
            .minByOrNull { abs(it.departureMillis - trip.startedAtMillis) }

    private data class Offer(val profileId: String, val plannedMinute: Int, val smoothedMinute: Int, val minutes: List<Int>) {
        val slotKey = "$profileId@$plannedMinute"
        val id = "$slotKey|$smoothedMinute"
    }

    /** Departures of the typed schedule whose corrections agree on a time that differs enough from the timetable. */
    private fun offers(): List<Offer> {
        val editor = context.extensions.first(Points.SCHEDULE_EDITOR) ?: return emptyList()
        return corrections().groupBy { it.slotKey }.mapNotNull { (_, slotCorrections) ->
            val first = slotCorrections.first()
            if (profile(first.profileId) == null) return@mapNotNull null
            if (editor.slots(first.profileId).none { it.minuteOfDay == first.plannedMinute }) return@mapNotNull null
            val deltas = slotCorrections.map { it.deltaMinutes }
            if (deltas.size < MIN_CORRECTIONS || deltas.max() - deltas.min() > MAX_SPREAD_MINUTES) return@mapNotNull null
            val smoothed = smoothedMinute(first.profileId, first.plannedMinute) ?: return@mapNotNull null
            if (abs(smoothed - first.plannedMinute) < MIN_OFFER_MINUTES) return@mapNotNull null
            Offer(first.profileId, first.plannedMinute, smoothed, deltas.map { first.plannedMinute + it })
        }
    }

    private fun post(trip: PlannedTrip) {
        val profile = profile(trip.profileId) ?: return
        val poster = context.extensions.first(Points.NOTICE_POSTER) ?: return
        val plannedMinute = LocalTime.minuteOfDay(context.clock, trip.departureMillis)
        val usual = smoothedMinute(trip.profileId, plannedMinute)?.takeIf { it != plannedMinute }
            ?.let { " (обычно в ${LocalTime.formatMinute(it)})" }.orEmpty()
        poster.post(
            Notice(
                key = KEY,
                title = "Отправление: ${profile.name}",
                text = "По расписанию ${LocalTime.formatMinute(plannedMinute)}$usual. " +
                    "Нажмите «Старт сейчас», когда сядете: будильник посчитается от момента нажатия.",
                actions = listOf(NoticeAction(ACTION_START_NOW, "Старт сейчас"), NoticeAction(ACTION_SKIP, "Не сегодня")),
            ),
        )
        settings.putString(NOTIFIED_KEY, idOf(trip))
        settings.putString(PENDING_KEY, FieldCodec.encode(listOf(trip.profileId, trip.departureMillis.toString())))
        count(POSTED_KEY)
    }

    /** The notice comes at the departure, or earlier if the bus has come early on the last trips. */
    private fun postAt(trip: PlannedTrip): Long {
        val plannedMinute = LocalTime.minuteOfDay(context.clock, trip.departureMillis)
        val earliest = corrections().filter { it.profileId == trip.profileId && it.plannedMinute == plannedMinute }
            .minOfOrNull { it.deltaMinutes } ?: 0
        val early = (-earliest.coerceAtMost(0) * LocalTime.MINUTE_MILLIS).coerceAtMost(MAX_EARLY_MILLIS)
        return trip.departureMillis - early
    }

    private fun scheduleNext(now: Long) {
        val wakeups = context.extensions.first(Points.WAKEUP_SCHEDULER) ?: return
        val nextPost = context.extensions.plannedTrips(now, now + HORIZON_MILLIS)
            .filter { idOf(it) != settings.string(NOTIFIED_KEY) }
            .map { postAt(it) }
            .firstOrNull { it > now + TOLERANCE_MILLIS }
        val expiry = pendingDeparture()?.plus(EXPIRE_MILLIS)
        val next = listOfNotNull(nextPost, expiry).minOrNull()
        if (next == null) wakeups.cancel(KEY) else wakeups.schedule(KEY, next)
    }

    private fun pendingDeparture(): Long? =
        settings.string(PENDING_KEY)?.let(FieldCodec::decode)?.getOrNull(1)?.toLongOrNull()

    private fun dismiss() {
        if (settings.string(PENDING_KEY) == null) return
        settings.putString(PENDING_KEY, null)
        context.extensions.first(Points.NOTICE_POSTER)?.dismiss(KEY)
    }

    private fun profile(profileId: String) =
        context.extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }.firstOrNull { it.id == profileId }

    private fun corrections(): List<Correction> =
        FieldCodec.decodeRows(settings.string(CORRECTIONS_KEY).orEmpty()).mapNotNull { fields ->
            if (fields.size != 4) return@mapNotNull null
            Correction(
                profileId = fields[0],
                plannedMinute = fields[1].toIntOrNull() ?: return@mapNotNull null,
                startedAtMillis = fields[2].toLongOrNull() ?: return@mapNotNull null,
                deltaMinutes = fields[3].toIntOrNull() ?: return@mapNotNull null,
            )
        }

    private fun save(corrections: List<Correction>) {
        settings.putString(
            CORRECTIONS_KEY,
            FieldCodec.encodeRows(
                corrections.map { listOf(it.profileId, it.plannedMinute.toString(), it.startedAtMillis.toString(), it.deltaMinutes.toString()) },
            ),
        )
    }

    private fun count(key: String) = settings.putInt(key, settings.int(key, 0) + 1)

    private fun idOf(trip: PlannedTrip) = "${trip.profileId}@${trip.departureMillis}"

    companion object {
        const val KEY = "departure-actual"
        const val ACTION_START_NOW = "start-now"
        const val ACTION_SKIP = "skip"
        const val ACTION_APPLY = "apply"
        const val ACTION_KEEP = "keep"
        const val MIN_CORRECTIONS = 3
        /** Corrections further apart than this do not agree on one time: no offer. */
        const val MAX_SPREAD_MINUTES = 5
        /** Smaller differences are noise, not a wrong timetable. */
        const val MIN_OFFER_MINUTES = 2
        /** Metric counters: notices shown, trips started from them, notices declined, corrections kept, offers accepted / declined. */
        const val POSTED_KEY = "stats.posted"
        const val STARTED_KEY = "stats.started"
        const val SKIPPED_KEY = "stats.skipped"
        const val RECORDED_KEY = "stats.recorded"
        const val APPLIED_KEY = "stats.applied"
        const val KEPT_KEY = "stats.kept"
        private const val KEEP_PER_SLOT = 5
        private const val CORRECTIONS_KEY = "corrections"
        private const val NOTIFIED_KEY = "notified"
        private const val PENDING_KEY = "pending"
        /** The notice stays this long after the departure; a later start is not a correction of it. */
        private const val EXPIRE_MILLIS = 20 * LocalTime.MINUTE_MILLIS
        private const val MATCH_AFTER_MILLIS = EXPIRE_MILLIS
        /** A start this long before the departure still counts as that ride (the bus came early). */
        private const val MATCH_BEFORE_MILLIS = 10 * LocalTime.MINUTE_MILLIS
        private const val MAX_EARLY_MILLIS = 5 * LocalTime.MINUTE_MILLIS
        /** OS wakeups may come a little early. */
        private const val TOLERANCE_MILLIS = 30_000L
        private const val HORIZON_MILLIS = 8 * LocalTime.DAY_MILLIS
    }
}

package stopalarm.core

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** A route the user rides: how long it takes and how early to wake before the stop. */
data class TripProfile(
    val id: String,
    val name: String,
    val travelTime: Duration,
    val warningLead: Duration,
)

/**
 * One ride in progress. [ringing] is true from the alarm until the user stops it.
 * [alarmChosen] is true when the user set the alarm time instead of taking the computed one.
 */
data class Trip(
    val id: String,
    val profile: TripProfile,
    val startedAtMillis: Long,
    val alarmAtMillis: Long,
    val ringing: Boolean = false,
    val alarmChosen: Boolean = false,
)

/** Settings representation of profiles and trips, shared by the modules that store them. */
object TripCodec {
    fun profileFields(profile: TripProfile): List<String> = listOf(
        profile.id,
        profile.name,
        profile.travelTime.inWholeSeconds.toString(),
        profile.warningLead.inWholeSeconds.toString(),
    )

    fun profileFrom(fields: List<String>): TripProfile? {
        if (fields.size != 4) return null
        val travelSeconds = fields[2].toLongOrNull() ?: return null
        val leadSeconds = fields[3].toLongOrNull() ?: return null
        return TripProfile(fields[0], fields[1], travelSeconds.seconds, leadSeconds.seconds)
    }

    fun encodeTrip(trip: Trip): String = FieldCodec.encode(
        listOf(trip.id, trip.startedAtMillis.toString(), trip.alarmAtMillis.toString(), trip.ringing.toString()) +
            profileFields(trip.profile) + trip.alarmChosen.toString(),
    )

    fun decodeTrip(text: String): Trip? {
        val fields = FieldCodec.decode(text)
        // 8 fields: stored before alarmChosen existed.
        if (fields.size != 8 && fields.size != 9) return null
        val profile = profileFrom(fields.subList(4, 8)) ?: return null
        return Trip(
            id = fields[0],
            profile = profile,
            startedAtMillis = fields[1].toLongOrNull() ?: return null,
            alarmAtMillis = fields[2].toLongOrNull() ?: return null,
            ringing = fields[3].toBooleanStrictOrNull() ?: return null,
            alarmChosen = fields.getOrNull(8)?.toBooleanStrictOrNull() ?: false,
        )
    }
}

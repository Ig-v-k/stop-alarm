package stopalarm.core

import stopalarm.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

class HabitsTest {
    private val monday = 20794L
    private val clock = FakeClock()

    private fun at(day: Long, minute: Int) = LocalTime.at(clock, day, minute)

    @Test
    fun `given mondays and wednesdays at about eight when weekly slots are read then one merged slot comes out`() {
        // given
        val starts = (0..2).flatMap { week ->
            listOf(at(monday + 7 * week, 8 * 60 + 5 + week), at(monday + 2 + 7 * week, 8 * 60 + 10))
        }

        // when
        val slots = Habits.weeklySlots(clock, starts, today = monday + 20)

        // then
        assertEquals(listOf(WeeklySlot(setOf(0, 2), 8 * 60 + 10)), slots)
    }

    @Test
    fun `given habits far apart in the day when weekly slots are read then they stay separate`() {
        // given
        val starts = (0..2).flatMap { week -> listOf(at(monday + 7 * week, 7 * 60), at(monday + 7 * week, 17 * 60)) }

        // when
        val slots = Habits.weeklySlots(clock, starts, today = monday + 20)

        // then
        assertEquals(listOf(WeeklySlot(setOf(0), 7 * 60)), slots, "the evening group is as big but comes second")
    }

    @Test
    fun `given trip stored before alarm choice existed when decoded then it is read as computed alarm`() {
        // given
        val trip = Trip("trip-1", TripProfile("r", "Praca", 30.minutes, 3.minutes), 1L, 2L, alarmChosen = true)
        val oldFormat = FieldCodec.encode(FieldCodec.decode(TripCodec.encodeTrip(trip)).dropLast(1))

        // when
        val decoded = TripCodec.decodeTrip(oldFormat)

        // then
        assertEquals(trip.copy(alarmChosen = false), decoded)
        assertEquals(trip, TripCodec.decodeTrip(TripCodec.encodeTrip(trip)))
    }
}

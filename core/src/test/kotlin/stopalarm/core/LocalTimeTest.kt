package stopalarm.core

import stopalarm.core.testing.FakeClock
import kotlin.test.Test
import kotlin.test.assertEquals

class LocalTimeTest {
    // 2026-12-07 was a Monday: 20794 days after 1970-01-01.
    private val mondayDay = 20794L
    private val mondayMidnightUtc = mondayDay * LocalTime.DAY_MILLIS

    @Test
    fun `given known monday when weekday is computed then it is zero`() {
        // given
        val clock = FakeClock(mondayMidnightUtc)

        // when
        val weekday = LocalTime.weekday(clock, clock.nowMillis())

        // then
        assertEquals(0, weekday)
    }

    @Test
    fun `given utc plus one when local time is built then minute and day round trip`() {
        // given
        val clock = FakeClock(offsetMillis = 60 * LocalTime.MINUTE_MILLIS)

        // when
        val at = LocalTime.at(clock, mondayDay, 8 * 60 + 15)

        // then
        assertEquals(mondayMidnightUtc + (7 * 60 + 15) * LocalTime.MINUTE_MILLIS, at)
        assertEquals(8 * 60 + 15, LocalTime.minuteOfDay(clock, at))
        assertEquals(mondayDay, LocalTime.dayIndex(clock, at))
        assertEquals("08:15", LocalTime.format(clock, at))
    }

    @Test
    fun `given duplicates of one route when planned trips merge then earliest stays`() {
        // given
        val trips = listOf(
            PlannedTrip("a", 10 * LocalTime.MINUTE_MILLIS, "learned"),
            PlannedTrip("a", 0, "weekly"),
            PlannedTrip("b", 5 * LocalTime.MINUTE_MILLIS, "weekly"),
            PlannedTrip("a", 60 * LocalTime.MINUTE_MILLIS, "weekly"),
        )

        // when
        val merged = mergePlanned(trips, 20 * LocalTime.MINUTE_MILLIS)

        // then
        assertEquals(listOf("weekly", "weekly", "weekly"), merged.map { it.source })
        assertEquals(listOf(0L, 5 * LocalTime.MINUTE_MILLIS, 60 * LocalTime.MINUTE_MILLIS), merged.map { it.departureMillis })
    }
}

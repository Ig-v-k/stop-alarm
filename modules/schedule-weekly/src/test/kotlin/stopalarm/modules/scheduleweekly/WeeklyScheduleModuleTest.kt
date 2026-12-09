package stopalarm.modules.scheduleweekly

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.LocalTime
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.SchedulesChanged
import stopalarm.core.WeeklySlot
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.recordEvents
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WeeklyScheduleModuleTest {
    private val mondayMidnight = 20794L * LocalTime.DAY_MILLIS
    private val clock = FakeClock(mondayMidnight, offsetMillis = 60 * LocalTime.MINUTE_MILLIS)
    private val store = InMemorySettingsStore()

    private fun kernel() = Kernel(listOf(WeeklyScheduleModule()), store, clock).also {
        it.start()
        it.setSelected(ModuleId("schedule-weekly"), true)
    }

    @Test
    fun `given workday slot when week is planned then five local departures come out`() {
        // given
        val kernel = kernel()
        val events = kernel.recordEvents()
        kernel.extensions.first(Points.SCHEDULE_EDITOR)!!.save("route-1", listOf(WeeklySlot((0..4).toSet(), 8 * 60 + 15)))

        // when
        val planned = kernel.extensions.first(Points.TRIP_SCHEDULES)!!
            .planned(clock.nowMillis(), clock.nowMillis() + 7 * LocalTime.DAY_MILLIS)

        // then
        assertEquals(5, planned.size)
        assertTrue(planned.all { LocalTime.format(clock, it.departureMillis) == "08:15" })
        assertEquals((0..4).toList(), planned.map { LocalTime.weekday(clock, it.departureMillis) })
        assertTrue(SchedulesChanged in events)
    }

    @Test
    fun `given slots of two routes when one route is saved again then the other keeps its slots`() {
        // given
        val editor = kernel().extensions.first(Points.SCHEDULE_EDITOR)!!
        editor.save("route-1", listOf(WeeklySlot(setOf(0), 480)))
        editor.save("route-2", listOf(WeeklySlot(setOf(5, 6), 600)))

        // when
        editor.save("route-1", emptyList())

        // then
        assertEquals(emptyList(), editor.slots("route-1"))
        assertEquals(listOf(WeeklySlot(setOf(5, 6), 600)), editor.slots("route-2"))
    }

    @Test
    fun `given empty schedule when suggestions are read then a hint offers to add departures until hidden`() {
        // given
        val kernel = kernel()
        val hints = kernel.extensions.first(Points.SUGGESTIONS)!!
        assertEquals(listOf(WeeklyScheduleStore.EMPTY_HINT_ID), hints.suggestions().map { it.id })

        // when
        hints.choose(WeeklyScheduleStore.EMPTY_HINT_ID, WeeklyScheduleStore.ACTION_HIDE)

        // then
        assertEquals(emptyList(), hints.suggestions())
    }

    @Test
    fun `given hidden hint when schedule is filled and emptied again then the hint returns`() {
        // given
        val kernel = kernel()
        val hints = kernel.extensions.first(Points.SUGGESTIONS)!!
        val editor = kernel.extensions.first(Points.SCHEDULE_EDITOR)!!
        hints.choose(WeeklyScheduleStore.EMPTY_HINT_ID, WeeklyScheduleStore.ACTION_HIDE)
        editor.save("route-1", listOf(WeeklySlot(setOf(0), 480)))
        assertEquals(emptyList(), hints.suggestions())

        // when
        editor.save("route-1", emptyList())

        // then
        assertEquals(1, hints.suggestions().size)
    }
}

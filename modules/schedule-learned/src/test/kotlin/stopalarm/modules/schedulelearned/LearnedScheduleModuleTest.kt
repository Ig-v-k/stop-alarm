package stopalarm.modules.schedulelearned

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.LocalTime
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.core.testing.StaticProfilesModule
import stopalarm.modules.timer.TimerModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.minutes

class LearnedScheduleModuleTest {
    private val route = TripProfile("route-1", "Praca", 30.minutes, 3.minutes)
    private val firstMonday = 20794L
    private val testClock = FakeClock()

    private fun kernel() = Kernel(
        listOf(FakeSchedulerModule(), StaticProfilesModule(route), TimerModule(), LearnedScheduleModule()),
        InMemorySettingsStore(),
        testClock,
    ).also {
        it.start()
        it.setSelected(ModuleId("schedule-learned"), true)
    }

    private fun Kernel.rideOn(day: Long, minuteOfDay: Int) {
        testClock.currentMillis = LocalTime.at(testClock, day, minuteOfDay)
        val control = extensions.first(Points.TRIP_CONTROL)!!
        control.start(route.id)
        control.cancel()
    }

    private fun Kernel.plannedOn(day: Long) = extensions.first(Points.TRIP_SCHEDULES)!!
        .planned(LocalTime.at(testClock, day, 0), LocalTime.at(testClock, day + 1, 0) - 1)

    @Test
    fun `given three mondays at about eight when next monday is planned then median time is expected`() {
        // given
        val kernel = kernel()
        kernel.rideOn(firstMonday, 8 * 60 + 5)
        kernel.rideOn(firstMonday + 7, 8 * 60 + 12)
        kernel.rideOn(firstMonday + 14, 8 * 60 + 9)

        // when
        val planned = kernel.plannedOn(firstMonday + 21)

        // then
        assertEquals(listOf("08:09"), planned.map { LocalTime.format(testClock, it.departureMillis) })
        assertEquals(route.id, planned.single().profileId)
    }

    @Test
    fun `given only two rides or scattered times when day is planned then nothing is expected`() {
        // given
        val kernel = kernel()
        kernel.rideOn(firstMonday, 8 * 60)
        kernel.rideOn(firstMonday + 7, 8 * 60)
        kernel.rideOn(firstMonday + 14, 17 * 60)

        // when
        val planned = kernel.plannedOn(firstMonday + 21)

        // then
        assertEquals(emptyList(), planned)
        assertEquals(emptyList(), kernel.plannedOn(firstMonday + 22))
    }
}

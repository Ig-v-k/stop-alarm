package stopalarm.modules.debugtimewarp

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.core.testing.StaticProfilesModule
import stopalarm.modules.timer.TimerModule
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.test.Test
import kotlin.test.assertEquals

class TimeWarpModuleTest {
    private val route = TripProfile("route-1", "Trąbki Wielkie", travelTime = 40.minutes, warningLead = 5.minutes)
    private val clock = FakeClock()
    private val store = InMemorySettingsStore()
    private val timeWarp = TimeWarpModule()

    private fun startKernel() = Kernel(
        listOf(FakeSchedulerModule(), StaticProfilesModule(route), TimerModule(), timeWarp),
        store,
        clock,
    ).also { it.start() }

    @Test
    fun `given time warp on when 40 minute trip starts then alarm comes after 35 seconds`() {
        // given
        val kernel = startKernel()
        kernel.setSelected(timeWarp.id, true)

        // when
        val trip = kernel.extensions.first(Points.TRIP_CONTROL)!!.start(route.id)

        // then
        assertEquals(clock.currentMillis + 35.seconds.inWholeMilliseconds, trip.alarmAtMillis)
    }

    @Test
    fun `given custom factor in settings when trip starts then that factor is used`() {
        // given
        store.put("module.debug-time-warp.${TimeWarpModule.FACTOR_KEY}", "7")
        val kernel = startKernel()
        kernel.setSelected(timeWarp.id, true)

        // when
        val trip = kernel.extensions.first(Points.TRIP_CONTROL)!!.start(route.id)

        // then
        assertEquals(clock.currentMillis + 5.minutes.inWholeMilliseconds, trip.alarmAtMillis)
    }
}

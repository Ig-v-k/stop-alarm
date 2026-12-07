package stopalarm.modules.launchermanual

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.core.testing.StaticProfilesModule
import stopalarm.modules.timer.TimerModule
import kotlin.time.Duration.Companion.minutes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ManualLauncherModuleTest {
    private val route = TripProfile("route-1", "Trąbki Wielkie", travelTime = 40.minutes, warningLead = 5.minutes)
    private val timer = TimerModule()
    private val kernel = Kernel(
        listOf(FakeSchedulerModule(), StaticProfilesModule(route), timer, ManualLauncherModule()),
        InMemorySettingsStore(),
        FakeClock(),
    ).also { it.start() }

    @Test
    fun `given timer running when start is pressed then trip begins`() {
        // given
        val inAppStart = kernel.extensions.first(Points.IN_APP_START)!!

        // when
        inAppStart.start(route.id)

        // then
        assertEquals(route, kernel.extensions.first(Points.TRIP_CONTROL)!!.activeTrip!!.profile)
    }

    @Test
    fun `given timer switched off when ui looks for start button then there is none`() {
        // when
        kernel.setSelected(timer.id, false)

        // then
        assertNull(kernel.extensions.first(Points.IN_APP_START))
    }
}

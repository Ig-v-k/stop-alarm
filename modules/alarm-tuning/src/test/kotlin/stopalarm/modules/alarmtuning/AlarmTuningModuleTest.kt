package stopalarm.modules.alarmtuning

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.SuggestionSource
import stopalarm.core.TripProfile
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.modules.profilesmanual.ManualProfilesModule
import stopalarm.modules.timer.TimerModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class AlarmTuningModuleTest {
    private val route = TripProfile("route-1", "Praca", travelTime = 40.minutes, warningLead = 5.minutes)
    private val testClock = FakeClock()

    private fun kernel() = Kernel(
        listOf(FakeSchedulerModule(), ManualProfilesModule(), TimerModule(), AlarmTuningModule()),
        InMemorySettingsStore(),
        testClock,
    ).also { kernel ->
        kernel.start()
        kernel.setSelected(ModuleId("alarm-tuning"), true)
        kernel.extensions.first(Points.PROFILE_EDITOR)!!.save(route)
    }

    /** One trip where the user moves the alarm by [shiftMinutes] (0 = keeps the computed one). */
    private fun Kernel.ride(shiftMinutes: Long) {
        val control = extensions.first(Points.TRIP_CONTROL)!!
        val trip = control.start(route.id)
        if (shiftMinutes != 0L) control.moveAlarm(trip.alarmAtMillis + shiftMinutes.minutes.inWholeMilliseconds)
        control.cancel()
        testClock.advance(60.minutes)
    }

    private fun Kernel.tuner(): SuggestionSource = extensions.first(Points.SUGGESTIONS)!!

    private fun Kernel.lead() = extensions.all(Points.TRIP_PROFILES).flatMap { it.profiles() }.single().warningLead

    @Test
    fun `given three trips woken two minutes earlier when suggestions are read then longer lead is offered`() {
        // given
        val kernel = kernel()

        // when
        repeat(3) { kernel.ride(-2) }

        // then
        val suggestion = kernel.tuner().suggestions().single()
        assertEquals("Будить за 7 мин", suggestion.actions.first().label)
    }

    @Test
    fun `given offer when user applies it then route lead changes and offer disappears`() {
        // given
        val kernel = kernel()
        repeat(3) { kernel.ride(-2) }

        // when
        kernel.tuner().choose(kernel.tuner().suggestions().single().id, "apply")

        // then
        assertEquals(7.minutes, kernel.lead())
        assertEquals(emptyList(), kernel.tuner().suggestions())
    }

    @Test
    fun `given offer when user keeps the lead then nothing changes and the streak starts again`() {
        // given
        val kernel = kernel()
        repeat(3) { kernel.ride(-2) }

        // when
        kernel.tuner().choose(kernel.tuner().suggestions().single().id, "keep")

        // then
        assertEquals(5.minutes, kernel.lead())
        assertEquals(emptyList(), kernel.tuner().suggestions())
    }

    @Test
    fun `given streak broken by a trip without shift or mixed shifts when suggestions are read then nothing is offered`() {
        // given
        val kernel = kernel()

        // when
        kernel.ride(-2)
        kernel.ride(0)
        kernel.ride(-2)
        kernel.ride(+3)

        // then
        assertTrue(kernel.tuner().suggestions().isEmpty())
    }
}

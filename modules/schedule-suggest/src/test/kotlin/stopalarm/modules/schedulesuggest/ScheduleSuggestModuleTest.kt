package stopalarm.modules.schedulesuggest

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.LocalTime
import stopalarm.core.ModuleId
import stopalarm.core.ModuleStatus
import stopalarm.core.Points
import stopalarm.core.SuggestionSource
import stopalarm.core.TripProfile
import stopalarm.core.WeeklySlot
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.modules.profilesmanual.ManualProfilesModule
import stopalarm.modules.scheduleweekly.WeeklyScheduleModule
import stopalarm.modules.timer.TimerModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class ScheduleSuggestModuleTest {
    private val route = TripProfile("route-1", "Praca", 30.minutes, 3.minutes)
    private val monday = 20794L
    private val testClock = FakeClock()
    private val suggestId = ModuleId("schedule-suggest")

    private fun kernel(withSchedule: Boolean = true) = Kernel(
        listOf(FakeSchedulerModule(), ManualProfilesModule(), TimerModule(), WeeklyScheduleModule(), ScheduleSuggestModule()),
        InMemorySettingsStore(),
        testClock,
    ).also { kernel ->
        kernel.start()
        if (withSchedule) kernel.setSelected(ModuleId("schedule-weekly"), true)
        kernel.setSelected(suggestId, true)
        kernel.extensions.first(Points.PROFILE_EDITOR)!!.save(route)
    }

    private fun Kernel.rideMondays(minute: Int, weeks: Int = 3) {
        val control = extensions.first(Points.TRIP_CONTROL)!!
        repeat(weeks) { week ->
            testClock.currentMillis = LocalTime.at(testClock, monday + 7 * week, minute)
            control.start(route.id)
            control.cancel()
        }
    }

    /** Suggestions of this module only: the weekly schedule adds its own "empty schedule" hint. */
    private fun Kernel.advisor(): SuggestionSource = extensions.all(Points.SUGGESTIONS).single { it is ScheduleAdvisor }

    @Test
    fun `given three mondays at eight when suggestions are read then adding monday eight is offered`() {
        // given
        val kernel = kernel()

        // when
        kernel.rideMondays(8 * 60)

        // then
        val suggestion = kernel.advisor().suggestions().single()
        assertTrue("Praca" in suggestion.title)
        assertEquals(listOf("add", "dismiss"), suggestion.actions.map { it.id })
    }

    @Test
    fun `given offer when user adds it then schedule gets the slot and offer disappears`() {
        // given
        val kernel = kernel()
        kernel.rideMondays(8 * 60)
        val suggestion = kernel.advisor().suggestions().single()

        // when
        kernel.advisor().choose(suggestion.id, "add")

        // then
        assertEquals(listOf(WeeklySlot(setOf(0), 8 * 60)), kernel.extensions.first(Points.SCHEDULE_EDITOR)!!.slots(route.id))
        assertEquals(emptyList(), kernel.advisor().suggestions())
    }

    @Test
    fun `given offer when user waves it away then it is not offered again`() {
        // given
        val kernel = kernel()
        kernel.rideMondays(8 * 60)
        val suggestion = kernel.advisor().suggestions().single()

        // when
        kernel.advisor().choose(suggestion.id, "dismiss")

        // then
        assertEquals(emptyList(), kernel.advisor().suggestions())
        assertTrue(kernel.extensions.first(Points.SCHEDULE_EDITOR)!!.slots(route.id).isEmpty())
    }

    @Test
    fun `given two rides only when suggestions are read then nothing is offered`() {
        // given
        val kernel = kernel()

        // when
        kernel.rideMondays(8 * 60, weeks = 2)

        // then
        assertEquals(emptyList(), kernel.advisor().suggestions())
    }

    @Test
    fun `given no schedule module when suggest is selected then it is blocked`() {
        // when
        val kernel = kernel(withSchedule = false)

        // then
        assertTrue(kernel.status(suggestId) is ModuleStatus.Blocked)
    }
}

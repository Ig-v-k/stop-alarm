package stopalarm.modules.reminderlatestart

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.ModuleId
import stopalarm.core.NoticeActionChosen
import stopalarm.core.PlannedTrip
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.WakeupDue
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeNotificationsModule
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.core.testing.StaticProfilesModule
import stopalarm.core.testing.StaticScheduleModule
import stopalarm.modules.timer.TimerModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class LateStartModuleTest {
    private val route = TripProfile("route-1", "Praca", travelTime = 40.minutes, warningLead = 5.minutes)
    private val testClock = FakeClock()
    private val departure = testClock.currentMillis + 10.minutes.inWholeMilliseconds
    private val notifications = FakeNotificationsModule()
    private val schedule = StaticScheduleModule(listOf(PlannedTrip(route.id, departure, "test")))

    private fun kernel(travel: TripProfile = route) = Kernel(
        listOf(FakeSchedulerModule(), StaticProfilesModule(travel), TimerModule(), notifications, schedule, LateStartModule()),
        InMemorySettingsStore(),
        testClock,
    ).also {
        it.start()
        it.setSelected(ModuleId("reminder-late-start"), true)
    }

    private fun Kernel.wakeAfterDeparture() {
        testClock.currentMillis = notifications.wakeups.scheduled.getValue(LateStartWatcher.KEY)
        events.publish(WakeupDue(LateStartWatcher.KEY))
    }

    @Test
    fun `given planned departure when module starts then wakeup is set three minutes after it`() {
        // when
        kernel()

        // then
        assertEquals(departure + 3.minutes.inWholeMilliseconds, notifications.wakeups.scheduled[LateStartWatcher.KEY])
    }

    @Test
    fun `given no trip after departure when wakeup is due then late start is offered and starts from departure`() {
        // given
        val kernel = kernel()
        kernel.wakeAfterDeparture()
        assertTrue(LateStartWatcher.KEY in notifications.notices.shown)

        // when
        kernel.events.publish(NoticeActionChosen(LateStartWatcher.KEY, "start"))

        // then
        val trip = kernel.extensions.first(Points.TRIP_CONTROL)!!.activeTrip!!
        assertEquals(departure, trip.startedAtMillis)
        assertEquals(departure + 35.minutes.inWholeMilliseconds, trip.alarmAtMillis)
        assertTrue(notifications.notices.shown.isEmpty())
    }

    @Test
    fun `given trip started near departure and cancelled when wakeup is due then nothing is offered`() {
        // given
        val kernel = kernel()
        val control = kernel.extensions.first(Points.TRIP_CONTROL)!!
        control.start(route.id)
        control.cancel()

        // when
        kernel.wakeAfterDeparture()

        // then
        assertEquals(0, notifications.notices.postedCount)
    }

    @Test
    fun `given ride shorter than the delay when wakeup is due then it is too late to offer`() {
        // given
        val kernel = kernel(route.copy(travelTime = 6.minutes))

        // when
        kernel.wakeAfterDeparture()

        // then
        assertEquals(0, notifications.notices.postedCount)
    }
}

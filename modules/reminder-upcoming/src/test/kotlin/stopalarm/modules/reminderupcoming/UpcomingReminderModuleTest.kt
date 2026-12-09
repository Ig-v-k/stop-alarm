package stopalarm.modules.reminderupcoming

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.ModuleId
import stopalarm.core.ModuleStatus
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
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class UpcomingReminderModuleTest {
    private val route = TripProfile("route-1", "Praca", travelTime = 40.minutes, warningLead = 5.minutes)
    private val testClock = FakeClock()
    private val departure = testClock.currentMillis + 30.minutes.inWholeMilliseconds
    private val notifications = FakeNotificationsModule()
    private val schedule = StaticScheduleModule(listOf(PlannedTrip(route.id, departure, "test")))
    private val reminderId = ModuleId("reminder-upcoming")

    private fun kernel() = Kernel(
        listOf(FakeSchedulerModule(), StaticProfilesModule(route), TimerModule(), notifications, schedule, UpcomingReminderModule()),
        InMemorySettingsStore(),
        testClock,
    ).also {
        it.start()
        it.setSelected(reminderId, true)
    }

    private fun Kernel.wakeAtReminderTime() {
        testClock.currentMillis = notifications.wakeups.scheduled.getValue(UpcomingReminder.KEY)
        events.publish(WakeupDue(UpcomingReminder.KEY))
    }

    @Test
    fun `given planned departure when module starts then wakeup is set five minutes before it`() {
        // when
        kernel()

        // then
        assertEquals(departure - 5.minutes.inWholeMilliseconds, notifications.wakeups.scheduled[UpcomingReminder.KEY])
        assertTrue(notifications.notices.shown.isEmpty())
    }

    @Test
    fun `given wakeup is due when reminder fires then notice shows departure and alarm time`() {
        // given
        val kernel = kernel()

        // when
        kernel.wakeAtReminderTime()

        // then
        val notice = notifications.notices.shown.getValue(UpcomingReminder.KEY)
        assertTrue("Praca" in notice.title)
        assertEquals(listOf("start", "skip"), notice.actions.map { it.id })
        assertEquals(1, notifications.notices.postedCount)
        assertNull(notifications.wakeups.scheduled[UpcomingReminder.KEY], "no further departures planned")
    }

    @Test
    fun `given notice when user taps start then trip counts from planned departure`() {
        // given
        val kernel = kernel()
        kernel.wakeAtReminderTime()

        // when
        kernel.events.publish(NoticeActionChosen(UpcomingReminder.KEY, "start"))

        // then
        val trip = kernel.extensions.first(Points.TRIP_CONTROL)!!.activeTrip!!
        assertEquals(departure, trip.startedAtMillis)
        assertEquals(departure + 35.minutes.inWholeMilliseconds, trip.alarmAtMillis)
        assertTrue(notifications.notices.shown.isEmpty())
    }

    @Test
    fun `given notice when user taps not today then no trip starts and notice goes away`() {
        // given
        val kernel = kernel()
        kernel.wakeAtReminderTime()

        // when
        kernel.events.publish(NoticeActionChosen(UpcomingReminder.KEY, "skip"))

        // then
        assertNull(kernel.extensions.first(Points.TRIP_CONTROL)!!.activeTrip)
        assertTrue(notifications.notices.shown.isEmpty())
    }

    @Test
    fun `given trip already running when reminder fires then no notice is shown`() {
        // given
        val kernel = kernel()
        kernel.extensions.first(Points.TRIP_CONTROL)!!.start(route.id)

        // when
        kernel.wakeAtReminderTime()

        // then
        assertEquals(0, notifications.notices.postedCount)
    }

    @Test
    fun `given no schedule module when reminder is selected then it is blocked and timer still works`() {
        // given
        val kernel = Kernel(
            listOf(FakeSchedulerModule(), StaticProfilesModule(route), TimerModule(), notifications, UpcomingReminderModule()),
            InMemorySettingsStore(),
            testClock,
        ).also { it.start() }

        // when
        kernel.setSelected(reminderId, true)

        // then
        assertTrue(kernel.status(reminderId) is ModuleStatus.Blocked)
        assertEquals(testClock.currentMillis + 35.minutes.inWholeMilliseconds, kernel.extensions.first(Points.TRIP_CONTROL)!!.start(route.id).alarmAtMillis)
    }

    @Test
    fun `given schedule of a deleted route when module starts then no wakeup is set for it`() {
        // given
        schedule.trips = listOf(PlannedTrip("deleted-route", departure, "test"))

        // when
        kernel()

        // then
        assertNull(notifications.wakeups.scheduled[UpcomingReminder.KEY])
    }
}

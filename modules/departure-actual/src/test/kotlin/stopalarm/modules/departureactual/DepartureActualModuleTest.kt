package stopalarm.modules.departureactual

import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.LocalTime
import stopalarm.core.ModuleId
import stopalarm.core.NoticeActionChosen
import stopalarm.core.Points
import stopalarm.core.TripProfile
import stopalarm.core.WakeupDue
import stopalarm.core.WeeklySlot
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeNotificationsModule
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.core.testing.StaticProfilesModule
import stopalarm.modules.scheduleweekly.WeeklyScheduleModule
import stopalarm.modules.timer.TimerModule
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes

class DepartureActualModuleTest {
    private val route = TripProfile("route-1", "Praca", travelTime = 40.minutes, warningLead = 5.minutes)
    private val departureMinute = 8 * 60 + 45

    /** Monday 2026-12-14 00:00 UTC; the fake clock has no offset, so local = UTC. */
    private val monday = 20_801L
    private val testClock = FakeClock(LocalTime.at(FakeClock(), monday, 7 * 60))
    private val notifications = FakeNotificationsModule()
    private val kernel = Kernel(
        listOf(
            FakeSchedulerModule(), StaticProfilesModule(route), TimerModule(), notifications,
            WeeklyScheduleModule(), DepartureActualModule(),
        ),
        InMemorySettingsStore(),
        testClock,
    ).also {
        it.start()
        it.setSelected(ModuleId("schedule-weekly"), true)
        it.setSelected(ModuleId("departure-actual"), true)
        it.extensions.first(Points.SCHEDULE_EDITOR)!!.save(route.id, listOf(WeeklySlot((0..6).toSet(), departureMinute)))
    }
    private val control get() = kernel.extensions.first(Points.TRIP_CONTROL)!!
    private val watcher get() = kernel.extensions.all(Points.SUGGESTIONS).filterIsInstance<DepartureWatcher>().single()

    private fun at(day: Long, minute: Int) = LocalTime.at(testClock, day, minute)

    private fun wake() {
        testClock.currentMillis = notifications.wakeups.scheduled.getValue(DepartureWatcher.KEY)
        kernel.events.publish(WakeupDue(DepartureWatcher.KEY))
    }

    /** Rides on [day], tapping "Start now" in the departure notice at [minute]. */
    private fun rideFromNotice(day: Long, minute: Int) {
        testClock.currentMillis = at(day, 6 * 60)
        kernel.events.publish(WakeupDue(DepartureWatcher.KEY))
        wake()
        testClock.currentMillis = at(day, minute)
        kernel.events.publish(NoticeActionChosen(DepartureWatcher.KEY, DepartureWatcher.ACTION_START_NOW))
        control.cancel()
    }

    @Test
    fun `given planned departure when module starts then wakeup is set at the departure`() {
        assertEquals(at(monday, departureMinute), notifications.wakeups.scheduled[DepartureWatcher.KEY])
    }

    @Test
    fun `given late bus when start now is tapped then the trip counts from the tap and the timetable stays`() {
        // given
        wake()
        assertTrue(DepartureWatcher.KEY in notifications.notices.shown)

        // when: the bus came 4 minutes late
        testClock.currentMillis = at(monday, departureMinute + 4)
        kernel.events.publish(NoticeActionChosen(DepartureWatcher.KEY, DepartureWatcher.ACTION_START_NOW))

        // then
        val trip = control.activeTrip!!
        assertEquals(at(monday, departureMinute + 4), trip.startedAtMillis)
        assertEquals(at(monday, departureMinute + 4 + 35), trip.alarmAtMillis)
        assertTrue(notifications.notices.shown.isEmpty())
        assertEquals(listOf(departureMinute), kernel.extensions.first(Points.SCHEDULE_EDITOR)!!.slots(route.id).map { it.minuteOfDay })
    }

    @Test
    fun `given notice not tapped when twenty minutes pass then it is dismissed`() {
        // given
        wake()

        // when
        wake()

        // then
        assertEquals(at(monday, departureMinute + 20), testClock.currentMillis)
        assertTrue(notifications.notices.shown.isEmpty())
    }

    @Test
    fun `given starts at 44, 47 and 48 when they are smoothed then 08 47 is offered and applied on tap`() {
        // given
        rideFromNotice(monday, departureMinute - 1)
        rideFromNotice(monday + 1, departureMinute + 2)
        assertTrue(watcher.suggestions().isEmpty())
        rideFromNotice(monday + 2, departureMinute + 3)

        // when
        val offer = watcher.suggestions().single()
        watcher.choose(offer.id, DepartureWatcher.ACTION_APPLY)

        // then
        assertEquals("Поставить 08:47", offer.actions.first().label)
        assertEquals(listOf(departureMinute + 2), kernel.extensions.first(Points.SCHEDULE_EDITOR)!!.slots(route.id).map { it.minuteOfDay })
        assertTrue(watcher.suggestions().isEmpty())
    }

    @Test
    fun `given the bus came early when the next departure comes then the notice is posted that much earlier`() {
        // when
        rideFromNotice(monday, departureMinute - 3)
        testClock.currentMillis = at(monday + 1, 6 * 60)
        kernel.events.publish(WakeupDue(DepartureWatcher.KEY))

        // then
        assertEquals(at(monday + 1, departureMinute - 3), notifications.wakeups.scheduled[DepartureWatcher.KEY])
    }

    @Test
    fun `given corrections far apart when smoothed then nothing is offered`() {
        // when
        rideFromNotice(monday, departureMinute - 2)
        rideFromNotice(monday + 1, departureMinute + 6)
        rideFromNotice(monday + 2, departureMinute + 3)

        // then
        assertTrue(watcher.suggestions().isEmpty())
        assertEquals(departureMinute + 3, watcher.smoothedMinute(route.id, departureMinute))
    }

    @Test
    fun `given start exactly at the timetable when recorded then it is not a correction`() {
        // when: a reminder or a late start begins the trip as of the departure
        control.start(route.id, stopalarm.core.StartOptions(startedAtMillis = at(monday, departureMinute)))

        // then
        assertNull(watcher.smoothedMinute(route.id, departureMinute))
        control.cancel()
        rideFromNotice(monday + 1, departureMinute + 2)
        rideFromNotice(monday + 2, departureMinute + 2)
        assertNull(watcher.smoothedMinute(route.id, departureMinute))
    }
}

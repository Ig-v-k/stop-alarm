package stopalarm.modules.timer

import stopalarm.core.AlarmDue
import stopalarm.core.AlarmFired
import stopalarm.core.AlarmMoved
import stopalarm.core.AlarmStopped
import stopalarm.core.DurationEstimator
import stopalarm.core.InMemorySettingsStore
import stopalarm.core.Kernel
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.ScheduleTransformer
import stopalarm.core.SettingsStore
import stopalarm.core.StartOptions
import stopalarm.core.TripCancelled
import stopalarm.core.TripControl
import stopalarm.core.TripProfile
import stopalarm.core.TripStarted
import stopalarm.core.testing.FakeClock
import stopalarm.core.testing.FakeSchedulerModule
import stopalarm.core.testing.StaticProfilesModule
import stopalarm.core.testing.recordEvents
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TimerModuleTest {
    private val route = TripProfile("route-1", "Trąbki Wielkie", travelTime = 40.minutes, warningLead = 5.minutes)
    private val clock = FakeClock()
    private val schedulerModule = FakeSchedulerModule()
    private val store = InMemorySettingsStore()

    private fun kernelWith(vararg extra: Module, settings: SettingsStore = store) = Kernel(
        listOf(schedulerModule, StaticProfilesModule(route), TimerModule()) + extra,
        settings,
        clock,
    ).also { it.start() }

    private fun Kernel.control(): TripControl = extensions.first(Points.TRIP_CONTROL)!!

    private class ContributingModule(name: String, private val contribute: (ModuleContext) -> Unit) : Module {
        override val id = ModuleId(name)
        override val title = name
        override val description = name
        override val enabledByDefault = true

        override fun onEnable(context: ModuleContext) = contribute(context)
    }

    @Test
    fun `given route when trip starts then alarm is set to travel time minus lead`() {
        // given
        val kernel = kernelWith()
        val events = kernel.recordEvents()

        // when
        val trip = kernel.control().start(route.id)

        // then
        assertEquals(clock.currentMillis + 35.minutes.inWholeMilliseconds, trip.alarmAtMillis)
        assertEquals(mapOf(trip.id to trip.alarmAtMillis), schedulerModule.scheduler.scheduled)
        assertEquals(listOf(TripStarted(trip)), events.filterIsInstance<TripStarted>())
    }

    @Test
    fun `given estimators and transformer when trip starts then they shape the delay in order`() {
        // given
        val addTen = ContributingModule("add-ten") {
            it.contribute(Points.DURATION_ESTIMATORS, object : DurationEstimator {
                override val order = 2
                override fun estimate(current: Duration, profile: TripProfile, startMillis: Long) = current + 10.minutes
            })
        }
        val double = ContributingModule("double") {
            it.contribute(Points.DURATION_ESTIMATORS, object : DurationEstimator {
                override val order = 1
                override fun estimate(current: Duration, profile: TripProfile, startMillis: Long) = current * 2
            })
        }
        val halve = ContributingModule("halve") {
            it.contribute(Points.SCHEDULE_TRANSFORMERS, ScheduleTransformer { delay -> delay / 2 })
        }
        val kernel = kernelWith(addTen, double, halve)

        // when
        val trip = kernel.control().start(route.id)

        // then: (40 * 2 + 10 - 5) / 2 = 42.5 minutes
        assertEquals(clock.currentMillis + 42.5.minutes.inWholeMilliseconds, trip.alarmAtMillis)
    }

    @Test
    fun `given lead longer than travel when trip starts then alarm is due immediately`() {
        // given
        val shortRoute = route.copy(id = "short", travelTime = 2.minutes)
        val kernel = Kernel(listOf(schedulerModule, StaticProfilesModule(shortRoute), TimerModule()), store, clock)
        kernel.start()

        // when
        val trip = kernel.control().start(shortRoute.id)

        // then
        assertEquals(clock.currentMillis, trip.alarmAtMillis)
    }

    @Test
    fun `given active trip when its alarm is due then alarm fires once`() {
        // given
        val kernel = kernelWith()
        val trip = kernel.control().start(route.id)
        val events = kernel.recordEvents()

        // when
        kernel.events.publish(AlarmDue("other-trip"))
        kernel.events.publish(AlarmDue(trip.id))
        kernel.events.publish(AlarmDue(trip.id))

        // then
        assertEquals(listOf(AlarmFired(trip.copy(ringing = true))), events.filterIsInstance<AlarmFired>())
        assertTrue(kernel.control().activeTrip!!.ringing)
    }

    @Test
    fun `given ringing alarm when user stops it then trip ends`() {
        // given
        val kernel = kernelWith()
        val trip = kernel.control().start(route.id)
        kernel.events.publish(AlarmDue(trip.id))
        val events = kernel.recordEvents()

        // when
        kernel.control().stopAlarm()

        // then
        assertNull(kernel.control().activeTrip)
        assertEquals(listOf(AlarmStopped(trip.copy(ringing = true))), events.filterIsInstance<AlarmStopped>())
    }

    @Test
    fun `given active trip when user cancels then os alarm is cancelled`() {
        // given
        val kernel = kernelWith()
        val trip = kernel.control().start(route.id)
        val events = kernel.recordEvents()

        // when
        kernel.control().cancel()

        // then
        assertEquals(listOf(trip.id), schedulerModule.scheduler.cancelled)
        assertEquals(listOf(TripCancelled(trip)), events.filterIsInstance<TripCancelled>())
        assertNull(kernel.control().activeTrip)
    }

    @Test
    fun `given active trip when app restarts after alarm time then alarm is set again at once`() {
        // given
        val trip = kernelWith().control().start(route.id)
        schedulerModule.scheduler.scheduled.clear()
        clock.advance(50.minutes)

        // when
        val restarted = kernelWith()

        // then
        assertEquals(trip, restarted.control().activeTrip)
        assertEquals(mapOf(trip.id to clock.currentMillis), schedulerModule.scheduler.scheduled)
    }

    @Test
    fun `given backdated start when trip starts then alarm counts from the planned departure`() {
        // given
        val kernel = kernelWith()
        val departure = clock.currentMillis - 10.minutes.inWholeMilliseconds

        // when
        val trip = kernel.control().start(route.id, StartOptions(startedAtMillis = departure))

        // then
        assertEquals(departure, trip.startedAtMillis)
        assertEquals(departure + 35.minutes.inWholeMilliseconds, trip.alarmAtMillis)
        assertEquals(trip.alarmAtMillis, kernel.control().previewAlarm(route.id, departure))
    }

    @Test
    fun `given alarm time chosen by user when trip starts then it wins over the computed one`() {
        // given
        val kernel = kernelWith()
        val chosen = clock.currentMillis + 20.minutes.inWholeMilliseconds

        // when
        val trip = kernel.control().start(route.id, StartOptions(alarmAtMillis = chosen))

        // then
        assertEquals(chosen, trip.alarmAtMillis)
        assertEquals(mapOf(trip.id to chosen), schedulerModule.scheduler.scheduled)
    }

    @Test
    fun `given start so late that alarm is overdue when trip starts then alarm rings now`() {
        // given
        val kernel = kernelWith()

        // when
        val trip = kernel.control().start(route.id, StartOptions(startedAtMillis = clock.currentMillis - 60.minutes.inWholeMilliseconds))

        // then
        assertEquals(clock.currentMillis, trip.alarmAtMillis)
    }

    @Test
    fun `given running trip when user moves alarm then os alarm moves and trip is marked as chosen`() {
        // given
        val kernel = kernelWith()
        val trip = kernel.control().start(route.id)
        val events = kernel.recordEvents()
        val earlier = trip.alarmAtMillis - 2.minutes.inWholeMilliseconds

        // when
        kernel.control().moveAlarm(earlier)

        // then
        val moved = kernel.control().activeTrip!!
        assertEquals(earlier, moved.alarmAtMillis)
        assertTrue(moved.alarmChosen)
        assertEquals(mapOf(trip.id to earlier), schedulerModule.scheduler.scheduled)
        assertEquals(listOf(AlarmMoved(moved)), events.filterIsInstance<AlarmMoved>())
    }

    @Test
    fun `given chosen alarm when trip survives restart then the choice is kept`() {
        // given
        kernelWith().control().start(route.id, StartOptions(alarmAtMillis = clock.currentMillis + 20.minutes.inWholeMilliseconds))

        // when
        val restored = kernelWith().control().activeTrip!!

        // then
        assertTrue(restored.alarmChosen)
    }
}

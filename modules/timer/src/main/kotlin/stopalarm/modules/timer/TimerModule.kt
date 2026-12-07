package stopalarm.modules.timer

import stopalarm.core.AlarmDue
import stopalarm.core.Capabilities
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.on

/** The heart of a trip: start, alarm time, ringing, stop. Everything else plugs around it. */
class TimerModule : Module {
    override val id = ModuleId("timer")
    override val title = "Таймер поездки"
    override val description = "Ставит будильник на время поездки минус запас. Основа приложения."
    override val provides = setOf(Capabilities.TRIP_CONTROL)
    override val requires = setOf(Capabilities.ALARM_SCHEDULER, Capabilities.TRIP_PROFILES)
    override val enabledByDefault = true

    override fun onEnable(context: ModuleContext) {
        val controller = TimerController(context)
        context.contribute(Points.TRIP_CONTROL, controller)
        context.on<AlarmDue> { controller.onAlarmDue(it.tripId) }
        controller.restoreSchedule()
    }
}

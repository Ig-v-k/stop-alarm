package stopalarm.modules.debugtimewarp

import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points
import stopalarm.core.ScheduleTransformer

/** Testing without riding the bus: every minute of the trip passes in one second (factor from settings). */
class TimeWarpModule : Module {
    override val id = ModuleId("debug-time-warp")
    override val title = "Ускорение времени (тест)"
    override val description = "Для проверки без поездки: время идёт в $DEFAULT_FACTOR раз быстрее, минута поездки проходит за секунду."

    override fun onEnable(context: ModuleContext) {
        val factor = context.settings.int(FACTOR_KEY, DEFAULT_FACTOR).coerceAtLeast(1)
        context.contribute(Points.SCHEDULE_TRANSFORMERS, ScheduleTransformer { delay -> delay / factor })
    }

    companion object {
        const val FACTOR_KEY = "factor"
        const val DEFAULT_FACTOR = 60
    }
}

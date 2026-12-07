package stopalarm.modules.launchermanual

import stopalarm.core.Capabilities
import stopalarm.core.InAppStart
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.Points

/** Simple start: the user opens the app and taps "Start" next to a route. */
class ManualLauncherModule : Module {
    override val id = ModuleId("launcher-manual")
    override val title = "Простой запуск"
    override val description = "Кнопка «Старт» у маршрута на главном экране приложения."
    override val requires = setOf(Capabilities.TRIP_CONTROL)
    override val enabledByDefault = true

    override fun onEnable(context: ModuleContext) {
        context.contribute(Points.IN_APP_START, InAppStart { profileId ->
            val control = context.extensions.first(Points.TRIP_CONTROL)
                ?: throw IllegalStateException("Таймер поездки выключен")
            control.start(profileId)
        })
    }
}

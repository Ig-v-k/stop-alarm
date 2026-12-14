package app.stopalarm

import android.app.Application
import android.content.Context
import android.util.Log
import stopalarm.android.notifyreminder.ReminderPlatformModule
import stopalarm.android.notifysound.SoundNotifierModule
import stopalarm.android.notifyvibration.VibrationNotifierModule
import stopalarm.android.platform.AndroidAlarmSchedulerModule
import stopalarm.android.platform.KernelOwner
import stopalarm.android.platform.SharedPreferencesSettingsStore
import stopalarm.core.Clock
import stopalarm.core.Kernel
import stopalarm.core.Module
import stopalarm.modules.alarmtuning.AlarmTuningModule
import stopalarm.modules.debugtimewarp.TimeWarpModule
import stopalarm.modules.departureactual.DepartureActualModule
import stopalarm.modules.launchermanual.ManualLauncherModule
import stopalarm.modules.profilesmanual.ManualProfilesModule
import stopalarm.modules.reminderlatestart.LateStartModule
import stopalarm.modules.reminderupcoming.UpcomingReminderModule
import stopalarm.modules.schedulelearned.LearnedScheduleModule
import stopalarm.modules.schedulesuggest.ScheduleSuggestModule
import stopalarm.modules.scheduleweekly.WeeklyScheduleModule
import stopalarm.modules.timer.TimerModule
import java.util.TimeZone

/**
 * Composition root: the only place that knows every module.
 * A new module = one line in [availableModules] plus its dependency in build.gradle.kts.
 */
class StopAlarmApplication : Application(), KernelOwner {
    override val kernel: Kernel by lazy {
        Kernel(
            modules = availableModules(this),
            store = SharedPreferencesSettingsStore(this),
            clock = DeviceClock,
        ).apply {
            events.errorListener = { error -> Log.e(LOG_TAG, "Module event handler failed", error) }
            start()
        }
    }

    override fun onCreate() {
        super.onCreate()
        kernel
    }

    /** System time; the offset follows the phone's time zone, so schedules stay local after travel or DST. */
    private object DeviceClock : Clock {
        override fun nowMillis() = System.currentTimeMillis()

        override fun utcOffsetMillis(atMillis: Long) = TimeZone.getDefault().getOffset(atMillis).toLong()
    }

    private companion object {
        const val LOG_TAG = "stop-alarm"

        /** Listed in the order shown on the "Modules" screen. */
        fun availableModules(context: Context): List<Module> = listOf(
            TimerModule(),
            ManualProfilesModule(),
            ManualLauncherModule(),
            SoundNotifierModule(context),
            VibrationNotifierModule(context),
            WeeklyScheduleModule(),
            LearnedScheduleModule(),
            UpcomingReminderModule(),
            LateStartModule(),
            DepartureActualModule(),
            ScheduleSuggestModule(),
            AlarmTuningModule(),
            TimeWarpModule(),
            AndroidAlarmSchedulerModule(context),
            ReminderPlatformModule(context),
        )
    }
}

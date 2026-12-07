package stopalarm.android.notifyvibration

import android.content.Context
import android.media.AudioAttributes
import android.os.Build
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import stopalarm.core.AlarmFired
import stopalarm.core.AlarmStopped
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.TripCancelled
import stopalarm.core.on

/** Repeating vibration until "Stop": wakes the user even with the sound muted. */
class VibrationNotifierModule(private val appContext: Context) : Module {
    override val id = ModuleId("notify-vibration")
    override val title = "Вибрация"
    override val description = "Повторяющаяся вибрация до нажатия «Стоп». Будит, даже если звук выключен."
    override val enabledByDefault = true

    private val vibrator: Vibrator by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            appContext.getSystemService(VibratorManager::class.java).defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            appContext.getSystemService(Vibrator::class.java)
        }
    }

    override fun onEnable(context: ModuleContext) {
        context.on<AlarmFired> { start() }
        context.on<AlarmStopped> { stop() }
        context.on<TripCancelled> { stop() }
    }

    override fun onDisable() = stop()

    private fun start() {
        val pattern = VibrationEffect.createWaveform(longArrayOf(0, 800, 400), 0)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            vibrator.vibrate(pattern, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            vibrator.vibrate(pattern, AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build())
        }
    }

    private fun stop() = vibrator.cancel()
}

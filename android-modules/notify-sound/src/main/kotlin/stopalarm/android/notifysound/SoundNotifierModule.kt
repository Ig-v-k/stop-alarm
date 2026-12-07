package stopalarm.android.notifysound

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.RingtoneManager
import stopalarm.core.AlarmFired
import stopalarm.core.AlarmStopped
import stopalarm.core.Module
import stopalarm.core.ModuleContext
import stopalarm.core.ModuleId
import stopalarm.core.TripCancelled
import stopalarm.core.on

/** Plays the phone's alarm tone in a loop, at alarm volume, until the user taps "Stop". */
class SoundNotifierModule(private val appContext: Context) : Module {
    override val id = ModuleId("notify-sound")
    override val title = "Звук"
    override val description = "Мелодия будильника телефона (громкость будильника) до нажатия «Стоп»."
    override val enabledByDefault = true

    private var player: MediaPlayer? = null

    override fun onEnable(context: ModuleContext) {
        context.on<AlarmFired> { play() }
        context.on<AlarmStopped> { stop() }
        context.on<TripCancelled> { stop() }
    }

    override fun onDisable() = stop()

    private fun play() {
        stop()
        val tone = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
            ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            ?: return
        player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build(),
            )
            setDataSource(appContext, tone)
            isLooping = true
            prepare()
            start()
        }
    }

    private fun stop() {
        player?.let {
            runCatching { it.stop() }
            it.release()
        }
        player = null
    }
}

package mx.atoledo.musica.playback

import android.content.Context
import android.media.AudioManager
import android.os.Build
import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Pausa durante las llamadas (telefono, WhatsApp, manos libres del autoestereo) y reanuda al colgar.
 *
 * En un telefono normal ya lo resuelve el "audio focus" de ExoPlayer. Algunos autoestereos y
 * tabletas no lo piden, o lo quitan para siempre; por eso ademas se vigila el modo de audio
 * del sistema (no requiere permisos).
 */
class CallPauser(
    context: Context,
    private val player: Player,
    private val scope: CoroutineScope,
) : Player.Listener {
    private val audio = context.getSystemService(AudioManager::class.java)

    private var inCall = false
    private var resumeAfterCall = false
    private var userPlayedDuringCall = false
    private var focusLostAt = 0L
    private var action: Job? = null
    private var poller: Job? = null
    private var modeListener: Any? = null

    fun start() {
        if (Build.VERSION.SDK_INT >= 31) {
            val listener = AudioManager.OnModeChangedListener { onMode(it) }
            audio.addOnModeChangedListener({ scope.launch { it.run() } }, listener)
            modeListener = listener
        } else {
            poller = scope.launch {
                while (isActive) {
                    onMode(audio.mode)
                    delay(1_000)
                }
            }
        }
        onMode(audio.mode)
    }

    fun release() {
        poller?.cancel()
        action?.cancel()
        if (Build.VERSION.SDK_INT >= 31) {
            (modeListener as? AudioManager.OnModeChangedListener)?.let { audio.removeOnModeChangedListener(it) }
        }
    }

    private fun isCallMode(mode: Int) =
        // 4 = filtrando llamada, 5 y 6 = llamada redirigida
        mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION || mode in 4..6

    private fun onMode(mode: Int) {
        val now = isCallMode(mode)
        if (now == inCall) return
        inCall = now
        action?.cancel()
        if (now) {
            userPlayedDuringCall = false
            // Si el foco se perdio para siempre justo antes de la llamada, tambien se reanuda
            if (focusLostAt > 0 && SystemClock.elapsedRealtime() - focusLostAt < 5_000) resumeAfterCall = true
            pauseSoon()
        } else if (resumeAfterCall) {
            action = scope.launch {
                delay(1_200) // el manos libres tarda un momento en soltar el audio
                resumeAfterCall = false
                if (player.mediaItemCount > 0) {
                    if (player.playbackState == Player.STATE_IDLE) player.prepare()
                    player.play()
                }
            }
        }
    }

    /** Pausa si sigue sonando; si el foco de audio ya lo silencio, ExoPlayer lo reanuda solo. */
    private fun pauseSoon() {
        action = scope.launch {
            delay(600)
            if (inCall && player.playWhenReady &&
                player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE
            ) {
                player.pause()
                resumeAfterCall = true
            }
        }
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        // Algunos autoestereos devuelven el foco antes de colgar
        if (inCall && !userPlayedDuringCall && playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            pauseSoon()
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        when (reason) {
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> {
                focusLostAt = SystemClock.elapsedRealtime()
                if (inCall) resumeAfterCall = true
            }
            // El usuario manda: su play o pausa cancela la reanudacion automatica
            Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST -> {
                focusLostAt = 0
                // Nuestro propio pause() tambien llega aqui, antes de marcar resumeAfterCall
                resumeAfterCall = false
                if (inCall && playWhenReady) userPlayedDuringCall = true
            }
            // Se desconectaron los audifonos: no reanudar en la bocina
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_BECOMING_NOISY -> {
                focusLostAt = 0
                resumeAfterCall = false
            }
        }
    }
}

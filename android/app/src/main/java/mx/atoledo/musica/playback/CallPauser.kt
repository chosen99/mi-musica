package mx.atoledo.musica.playback

import android.content.Context
import android.os.SystemClock
import androidx.media3.common.Player
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Pausa durante las llamadas (telefono, WhatsApp, o el telefono conectado por Bluetooth al
 * autoestereo) y reanuda al colgar.
 *
 * En un telefono normal ya lo resuelve el "audio focus" de ExoPlayer. Algunos autoestereos y
 * tabletas no lo piden, o lo quitan para siempre; por eso ademas se vigilan los avisos
 * que junta [CallSignals].
 */
class CallPauser(
    private val context: Context,
    private val player: Player,
    private val scope: CoroutineScope,
) : Player.Listener {
    private val signals = CallSignals(context, scope, ::onCall, ::cancelResume)

    private var inCall = false
    private var resumeAfterCall = false
    private var userPlayedDuringCall = false
    private var focusLostAt = 0L
    private var action: Job? = null

    fun start() = signals.start()

    fun release() {
        action?.cancel()
        signals.release()
    }

    /** El telefono se fue a media llamada: no volver a sonar solo. */
    private fun cancelResume() {
        resumeAfterCall = false
        focusLostAt = 0
    }

    private fun onCall(now: Boolean) {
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
                    CallLog.add(context, "Música reanudada")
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
                CallLog.add(context, "Música en pausa por la llamada")
            }
        }
    }

    override fun onPlaybackSuppressionReasonChanged(playbackSuppressionReason: Int) {
        if (playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_TRANSIENT_AUDIO_FOCUS_LOSS) {
            CallLog.add(context, "Otra app pidió el audio un momento")
        }
        // Algunos autoestereos devuelven el foco antes de colgar
        if (inCall && !userPlayedDuringCall && playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE) {
            pauseSoon()
        }
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        when (reason) {
            Player.PLAY_WHEN_READY_CHANGE_REASON_AUDIO_FOCUS_LOSS -> {
                focusLostAt = SystemClock.elapsedRealtime()
                CallLog.add(context, "Otra app se quedó con el audio")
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

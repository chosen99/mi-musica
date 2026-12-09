@file:OptIn(UnstableApi::class)

package mx.atoledo.musica.playback

import android.content.Context
import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.SessionCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Una cancion que el servidor esta convirtiendo llega sin tamano total. ExoPlayer la toma
 * como transmision en vivo y no permite saltar dentro de ella. Aqui se cubren ambas cosas.
 */

/**
 * Para la notificacion y los estereos Bluetooth: no es en vivo y dura lo que dice Navidrome.
 */
class KnownDurationPlayer(private val exo: ExoPlayer) : ForwardingPlayer(exo) {
    override fun isCurrentMediaItemLive(): Boolean = false

    override fun getDuration(): Long = withKnownDuration(super.getDuration())

    override fun getContentDuration(): Long = withKnownDuration(super.getContentDuration())

    private fun withKnownDuration(fromAudio: Long): Long =
        if (fromAudio != C.TIME_UNSET) fromAudio
        else exo.currentMediaItem?.mediaMetadata?.durationMs ?: C.TIME_UNSET
}

/**
 * Si el usuario mueve la barra en ese momento, la cancion sigue sonando y el salto se
 * aplica en cuanto termina de bajar. La app lo pide con [COMMAND].
 */
class DeferredSeek(
    private val context: Context,
    private val player: ExoPlayer,
    private val scope: CoroutineScope,
) : Player.Listener {
    private var pending: Job? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        pending?.cancel()
    }

    fun request(positionMs: Long) {
        pending?.cancel()
        val id = player.currentMediaItem?.mediaId ?: return
        pending = scope.launch {
            var waited = 0
            while (!player.isCurrentMediaItemSeekable && !StreamCache.isFullyCached(context, id)) {
                if (++waited > MAX_WAITS) return@launch
                delay(300)
            }
            if (player.currentMediaItem?.mediaId != id) return@launch
            if (player.isCurrentMediaItemSeekable) {
                player.seekTo(positionMs)
            } else {
                // Reabrir desde el cache, ahora con tamano conocido
                player.stop()
                player.seekTo(player.currentMediaItemIndex, positionMs)
                player.prepare()
            }
        }
    }

    companion object {
        private const val ACTION = "mx.atoledo.musica.SEEK_WHEN_READY"
        private const val MAX_WAITS = 400
        const val POSITION = "positionMs"
        val COMMAND = SessionCommand(ACTION, Bundle.EMPTY)
    }
}

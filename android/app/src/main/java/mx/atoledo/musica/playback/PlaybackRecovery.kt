@file:OptIn(UnstableApi::class)

package mx.atoledo.musica.playback

import android.content.Context
import android.net.ConnectivityManager
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Cuando ExoPlayer da un error se queda detenido hasta que alguien lo vuelva a preparar.
 * Aqui se reintenta solo (esperando la red si hace falta) y, si una cancion de plano esta
 * danada, se pasa a la siguiente.
 */
class PlaybackRecovery(
    private val context: Context,
    private val player: ExoPlayer,
    private val dataSources: CacheDataSource.Factory,
    private val scope: CoroutineScope,
) : Player.Listener {
    private var job: Job? = null
    private var attempts = 0
    private var errorPositionMs = 0L

    override fun onPlayerError(error: PlaybackException) {
        val id = player.currentMediaItem?.mediaId ?: return
        val position = player.currentPosition
        // Si avanzo desde el ultimo error, es un problema nuevo
        if (position > errorPositionMs + 10_000) attempts = 0
        errorPositionMs = position
        attempts++
        Log.w("PlaybackRecovery", "Error ${error.errorCodeName} en $id a los ${position}ms (intento $attempts)")

        job?.cancel()
        job = scope.launch {
            // Archivo danado en el cache: se borra para bajarlo de nuevo
            val damaged = error.errorCode in 3000..4999 ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE
            if (damaged) withContext(Dispatchers.IO) { runCatching { StreamCache.get(context).removeResource(id) } }

            delay(minOf(15_000L, 500L shl minOf(attempts - 1, 5)))
            awaitNetwork(id)
            // En pausa no se insiste: al dar play se vuelve a preparar
            if (!player.playWhenReady) return@launch

            // Solo se salta si el problema es la cancion; sin servidor o sin senal se sigue intentando
            if (attempts > MAX_ATTEMPTS && isBrokenSong(error.errorCode)) {
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                }
                return@launch
            }
            // A media cancion hay que tenerla completa para retomar en el mismo segundo
            if (position > 5_000 && !StreamCache.isFullyCached(context, id)) {
                try {
                    downloadSong(dataSources, id)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("PlaybackRecovery", "No se pudo completar $id: ${e.message}")
                }
            }
            player.prepare()
        }
    }

    private fun isBrokenSong(code: Int) =
        code in 3000..4999 || code == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS ||
            code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND ||
            code == PlaybackException.ERROR_CODE_IO_INVALID_HTTP_CONTENT_TYPE ||
            code == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE

    private suspend fun awaitNetwork(id: String) {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        while (cm.activeNetwork == null && !StreamCache.isFullyCached(context, id)) delay(1_000)
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        job?.cancel()
        attempts = 0
        errorPositionMs = 0
        // Al saltar de pista estando detenido por un error, hay que volver a preparar
        if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && player.playbackState == Player.STATE_IDLE) {
            player.prepare()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
    }
}

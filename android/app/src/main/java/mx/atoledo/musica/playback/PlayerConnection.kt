package mx.atoledo.musica.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import mx.atoledo.musica.data.NavidromeApi
import mx.atoledo.musica.data.Session
import mx.atoledo.musica.data.Song

data class QueueEntry(
    val index: Int,
    val id: String,
    val title: String,
    val artist: String,
    val artworkUri: String?,
)

data class PlayerUiState(
    val hasMedia: Boolean = false,
    val mediaId: String? = null,
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val artworkUri: String? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val queue: List<QueueEntry> = emptyList(),
    val currentIndex: Int = -1,
)

object MediaItems {
    fun from(song: Song, session: Session, albumTitle: String): MediaItem {
        // La URL real (con la calidad segun la red) la arma el servicio al descargar
        val uri = StreamCache.songUri(song.id)
        val md = MediaMetadata.Builder()
            .setTitle(song.displayTitle)
            .setArtist(song.artist)
            .setAlbumTitle(albumTitle)
            .setArtworkUri(Uri.parse(NavidromeApi.coverUrl(session, "mf-${song.id}", 600)))
            .setIsPlayable(true)
            .setIsBrowsable(false)
            // Mientras el servidor convierte no se conoce la duracion por el audio
            .setDurationMs((song.duration * 1000).toLong().takeIf { it > 0 })
            .build()
        return MediaItem.Builder()
            .setMediaId(song.id)
            .setUri(uri)
            .setMediaMetadata(md)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
            .build()
    }
}

/** Conecta la UI con PlaybackService mediante un MediaController y expone su estado. */
class PlayerConnection(context: Context) {
    private val appCtx = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerUiState())
    val state: StateFlow<PlayerUiState> = _state.asStateFlow()

    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private val future: ListenableFuture<MediaController>

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            refresh(
                fullQueue = events.containsAny(
                    Player.EVENT_TIMELINE_CHANGED,
                    Player.EVENT_MEDIA_ITEM_TRANSITION,
                    Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                )
            )
        }
    }

    init {
        val token = SessionToken(appCtx, ComponentName(appCtx, PlaybackService::class.java))
        future = MediaController.Builder(appCtx, token).buildAsync()
        future.addListener({
            runCatching { future.get() }.onSuccess { c ->
                controller = c
                c.addListener(listener)
                pending.forEach { it(c) }
                pending.clear()
                refresh(true)
            }
        }, ContextCompat.getMainExecutor(appCtx))
        scope.launch {
            while (isActive) {
                delay(500)
                if (controller?.isPlaying == true) refresh(false)
            }
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        controller?.let(block) ?: pending.add(block)
    }

    private fun refresh(fullQueue: Boolean) {
        val c = controller ?: return
        val md = c.mediaMetadata
        _state.value = PlayerUiState(
            hasMedia = c.mediaItemCount > 0,
            mediaId = c.currentMediaItem?.mediaId,
            title = md.title?.toString().orEmpty(),
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString().orEmpty(),
            artworkUri = md.artworkUri?.toString(),
            isPlaying = c.isPlaying,
            // Con error y "play" activo se esta reintentando: se muestra como cargando
            isBuffering = c.playbackState == Player.STATE_BUFFERING ||
                (c.playbackState == Player.STATE_IDLE && c.playWhenReady && c.playerError != null),
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it != C.TIME_UNSET && it > 0 }
                ?: c.currentMediaItem?.mediaMetadata?.durationMs ?: 0,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            queue = if (fullQueue) buildQueue(c) else _state.value.queue,
            currentIndex = c.currentMediaItemIndex,
        )
    }

    /** Cola en el orden real de reproduccion (respeta el modo aleatorio). */
    private fun buildQueue(c: MediaController): List<QueueEntry> {
        val tl = c.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = ArrayList<QueueEntry>(tl.windowCount)
        var i = tl.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < tl.windowCount) {
            val item = c.getMediaItemAt(i)
            out += QueueEntry(
                index = i,
                id = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
                artworkUri = item.mediaMetadata.artworkUri?.toString(),
            )
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }

    fun play(items: List<MediaItem>, startIndex: Int) = withController { c ->
        c.shuffleModeEnabled = false
        c.setMediaItems(items, startIndex, 0)
        c.prepare()
        c.play()
    }

    fun playNext(item: MediaItem) = withController { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItem(item); c.prepare(); c.play()
        } else {
            c.addMediaItem(c.currentMediaItemIndex + 1, item)
        }
    }

    fun addToQueue(item: MediaItem) = withController { c ->
        if (c.mediaItemCount == 0) {
            c.setMediaItem(item); c.prepare(); c.play()
        } else {
            c.addMediaItem(item)
        }
    }

    fun toggle() = withController { c ->
        if (c.isPlaying || (c.playWhenReady && c.playbackState == Player.STATE_BUFFERING)) c.pause() else {
            if (c.playbackState == Player.STATE_IDLE) c.prepare()
            if (c.playbackState == Player.STATE_ENDED) c.seekToDefaultPosition(0)
            c.play()
        }
    }

    fun next() = withController { it.seekToNextMediaItem() }
    fun previous() = withController { it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { c ->
        if (c.isCommandAvailable(Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM)) {
            c.seekTo(ms)
        } else {
            // Aun sin tamano conocido: el servicio salta cuando termine de bajar
            c.sendCustomCommand(DeferredSeek.COMMAND, Bundle().apply { putLong(DeferredSeek.POSITION, ms) })
        }
    }
    fun playIndex(index: Int) = withController { it.seekToDefaultPosition(index); it.play() }
    fun removeIndex(index: Int) = withController { it.removeMediaItem(index) }
    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun stop() = withController { it.stop(); it.clearMediaItems() }

    fun release() {
        scope.cancel()
        MediaController.releaseFuture(future)
    }
}

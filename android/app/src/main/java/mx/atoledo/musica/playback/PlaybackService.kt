@file:OptIn(UnstableApi::class)

package mx.atoledo.musica.playback

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import mx.atoledo.musica.MainActivity
import mx.atoledo.musica.data.AppSettings
import mx.atoledo.musica.data.CredentialStore
import mx.atoledo.musica.data.NavidromeApi

/**
 * Reproduce en segundo plano (notificacion + pantalla de bloqueo), guarda en cache
 * las canciones de alrededor y hace scrobble a Navidrome.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var prefetcher: Prefetcher? = null
    private var callPauser: CallPauser? = null
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val api = NavidromeApi()

    // Estado para scrobbling
    private var trackedId: String? = null
    private var trackedDurMs = 0L
    private var playedMs = 0L
    private var playingSince = -1L

    override fun onCreate() {
        super.onCreate()
        AppSettings.init(this)
        val dataSources = StreamCache.dataSourceFactory(this)
        val mediaSources = DefaultMediaSourceFactory(
            StreamCache.playerSourceFactory(dataSources),
            DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
        ).setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(6))
        // Buffer grande: el audio pesa poco y asi aguanta mejor los huecos de senal.
        // Empieza a sonar con 1.5 s descargados.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(60_000, 300_000, 1_500, 3_000)
            .build()
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSources)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(scrobbler(player))
        player.addListener(PlaybackRecovery(this, player, dataSources, mainScope))
        callPauser = CallPauser(this, player, mainScope).also {
            player.addListener(it)
            it.start()
        }

        val pf = Prefetcher(this, player, dataSources)
        prefetcher = pf
        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = pf.update()
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) pf.update()
            }
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) = pf.update()
            override fun onRepeatModeChanged(repeatMode: Int) = pf.update()
        })
        // Si cambian los ajustes de calidad o cache, se recalcula la ventana
        mainScope.launch {
            AppSettings.flow.map { listOf(it.ahead, it.behind, it.wifiQuality, it.mobileQuality, it.format) }
                .distinctUntilChanged().drop(1).collect { pf.update() }
        }

        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val deferredSeek = DeferredSeek(this, player, mainScope)
        player.addListener(deferredSeek)
        session = MediaSession.Builder(this, KnownDurationPlayer(player))
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult =
                    MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                        .setAvailableSessionCommands(
                            MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                                .add(DeferredSeek.COMMAND)
                                .build()
                        )
                        .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction == DeferredSeek.COMMAND.customAction) {
                        deferredSeek.request(args.getLong(DeferredSeek.POSITION))
                    }
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                // Los URIs no viajan del controlador a la sesion: se recuperan de requestMetadata
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(
                        mediaItems.map { item ->
                            val uri = item.requestMetadata.mediaUri ?: StreamCache.songUri(item.mediaId)
                            item.buildUpon().setUri(uri).build()
                        }.toMutableList()
                    )
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        flushScrobble()
        prefetcher?.release()
        callPauser?.release()
        mainScope.cancel()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    private fun scrobbler(player: Player) = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            val now = SystemClock.elapsedRealtime()
            if (isPlaying) {
                playingSince = now
            } else if (playingSince >= 0) {
                playedMs += now - playingSince
                playingSince = -1
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            flushScrobble()
            trackedId = mediaItem?.mediaId
            trackedDurMs = mediaItem?.mediaMetadata?.durationMs ?: 0
            playedMs = 0
            playingSince = if (player.isPlaying) SystemClock.elapsedRealtime() else -1
            trackedId?.let { send(it, submission = false) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY && player.duration > 0) trackedDurMs = player.duration
            if (playbackState == Player.STATE_ENDED) flushScrobble()
        }
    }

    /** Registra la cancion como escuchada si se reprodujo al menos la mitad (o 4 minutos). */
    private fun flushScrobble() {
        val id = trackedId ?: return
        if (playingSince >= 0) {
            val now = SystemClock.elapsedRealtime()
            playedMs += now - playingSince
            playingSince = now
        }
        val threshold = if (trackedDurMs > 0) minOf(trackedDurMs / 2, 240_000L) else 30_000L
        if (playedMs >= threshold) send(id, submission = true)
        trackedId = null
        playedMs = 0
    }

    private fun send(id: String, submission: Boolean) {
        val s = CredentialStore(this).session() ?: return
        ioScope.launch { api.scrobble(s, id, submission) }
    }
}

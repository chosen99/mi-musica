@file:OptIn(UnstableApi::class)

package mx.atoledo.musica.playback

import android.content.Context
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheWriter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import mx.atoledo.musica.data.AppSettings

/**
 * Mantiene en disco una "ventana" de la cola: N canciones ya escuchadas, la actual
 * y M por delante (descargadas completas). Lo que sale de la ventana se borra.
 */
class Prefetcher(
    private val context: Context,
    private val player: Player,
    private val dataSourceFactory: CacheDataSource.Factory,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    /** Llamar desde el hilo principal cuando cambia la cancion, la cola o los ajustes. */
    fun update() {
        val tl = player.currentTimeline
        if (tl.isEmpty) {
            job?.cancel()
            return
        }
        val s = AppSettings.current
        val cur = player.currentMediaItemIndex
        // En "repetir una" igual queremos tener lista la siguiente de la cola
        val repeat = if (player.repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else player.repeatMode
        val shuffle = player.shuffleModeEnabled

        fun walk(count: Int, next: Boolean): List<Int> {
            val out = ArrayList<Int>()
            var i = cur
            while (out.size < count) {
                i = if (next) tl.getNextWindowIndex(i, repeat, shuffle) else tl.getPreviousWindowIndex(i, repeat, shuffle)
                if (i == C.INDEX_UNSET || i == cur || i in out) break
                out += i
            }
            return out
        }

        val idAt = { idx: Int -> player.getMediaItemAt(idx).mediaId }
        val currentId = idAt(cur)
        val aheadIds = walk(s.ahead, next = true).map(idAt)
        val keep = buildSet {
            add(currentId)
            addAll(aheadIds)
            addAll(walk(s.behind, next = false).map(idAt))
        }

        job?.cancel()
        job = scope.launch {
            val cache = StreamCache.get(context)
            // 1) Borrar lo que quedo fuera de la ventana
            for (key in cache.keys.toList()) {
                if (key !in keep) runCatching { cache.removeResource(key) }
            }
            // 2) Descargar completas las siguientes canciones, en orden
            val valid = StreamCache.validParams()
            for (id in aheadIds) {
                ensureActive()
                val stored = StreamCache.storedParams(context, id)
                if (stored != null && stored !in valid) {
                    // Se cambio la calidad en ajustes: se vuelve a bajar con la nueva
                    runCatching { cache.removeResource(id) }
                }
                if (StreamCache.isFullyCached(context, id)) continue
                var attempt = 0
                while (true) {
                    // CacheWriter continua desde donde se quedo si se corto la senal
                    val writer = CacheWriter(
                        dataSourceFactory.createDataSource(),
                        DataSpec(StreamCache.songUri(id)),
                        null,
                        null,
                    )
                    try {
                        runInterruptible { writer.cache() }
                        break
                    } catch (e: CancellationException) {
                        writer.cancel()
                        throw e
                    } catch (e: Exception) {
                        attempt++
                        Log.w("Prefetcher", "Descarga de $id fallo (intento $attempt): ${e.message}")
                        delay(minOf(60_000L, 5_000L * attempt))
                    }
                }
            }
        }
    }

    fun release() {
        scope.cancel()
    }
}

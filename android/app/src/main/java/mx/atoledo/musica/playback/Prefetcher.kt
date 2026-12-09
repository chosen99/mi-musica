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
import kotlinx.coroutines.cancelChildren
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import mx.atoledo.musica.data.AppSettings

/** Descarga completa una cancion al cache (continua desde lo que ya hubiera). */
suspend fun downloadSong(factory: CacheDataSource.Factory, id: String, onWriter: (CacheWriter) -> Unit = {}) {
    val writer = CacheWriter(
        factory.createDataSourceForDownloading(),
        DataSpec(StreamCache.songUri(id)),
        null,
        null,
    )
    onWriter(writer)
    try {
        runInterruptible(Dispatchers.IO) { writer.cache() }
    } catch (e: CancellationException) {
        writer.cancel()
        throw e
    }
}

/**
 * Mantiene en disco una "ventana" de la cola: N canciones ya escuchadas, la actual
 * y M por delante (descargadas completas). Lo que sale de la ventana se borra.
 *
 * La cancion que suena tiene prioridad: no se baja nada mas hasta que ella termina de cargar.
 */
class Prefetcher(
    private val context: Context,
    private val player: Player,
    private val dataSourceFactory: CacheDataSource.Factory,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null

    @Volatile private var writer: CacheWriter? = null
    @Volatile private var activeId: String? = null
    @Volatile private var generation = 0

    /** Llamar desde el hilo principal cuando cambia la cancion, la cola o los ajustes. */
    fun update() {
        val tl = player.currentTimeline
        if (tl.isEmpty) {
            stopDownload()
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

        // Si justo se estaba bajando la que ahora suena, se deja terminar
        val previous = job
        val finishPrevious = activeId == currentId
        if (!finishPrevious) stopDownload()
        val mine = ++generation

        job = scope.launch {
            if (finishPrevious) previous?.join()
            val cache = StreamCache.get(context)
            // 1) Borrar lo que quedo fuera de la ventana
            for (key in cache.keys.toList()) {
                if (key !in keep) runCatching { cache.removeResource(key) }
            }
            // 2) Esperar a que la actual cargue y luego completar ella y las siguientes, en orden
            awaitCurrentLoaded(currentId)
            val valid = StreamCache.validParams()
            for (id in listOf(currentId) + aheadIds) {
                ensureActive()
                if (mine != generation) return@launch
                val stored = StreamCache.storedParams(context, id)
                if (id != currentId && stored != null && stored !in valid) {
                    // Se cambio la calidad en ajustes: se vuelve a bajar con la nueva
                    runCatching { cache.removeResource(id) }
                }
                download(id, mine)
            }
        }
    }

    private suspend fun awaitCurrentLoaded(currentId: String) {
        while (!StreamCache.isFullyCached(context, currentId)) {
            delay(1_000)
            val idle = withContext(Dispatchers.Main) {
                player.playbackState == Player.STATE_READY && !player.isLoading
            }
            if (idle) return
        }
    }

    private suspend fun download(id: String, mine: Int) {
        var attempt = 0
        while (!StreamCache.isFullyCached(context, id) && attempt < MAX_ATTEMPTS) {
            try {
                activeId = id
                downloadSong(dataSourceFactory, id) { writer = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive() // cancelada a proposito, no es un fallo
                if (mine != generation) return // ya hay un plan nuevo, que se encargue
                attempt++
                Log.w("Prefetcher", "Descarga de $id fallo (intento $attempt): ${e.message}")
                delay(minOf(60_000L, 5_000L * attempt))
            } finally {
                if (activeId == id) activeId = null
            }
        }
    }

    private fun stopDownload() {
        writer?.cancel()
        // Todas, tambien la que se habia dejado terminar: la interrupcion la saca de sus reintentos
        scope.coroutineContext.cancelChildren()
        activeId = null
    }

    fun release() {
        stopDownload()
        scope.cancel()
    }

    private companion object {
        const val MAX_ATTEMPTS = 8
    }
}

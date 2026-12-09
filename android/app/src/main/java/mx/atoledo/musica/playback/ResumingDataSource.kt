@file:OptIn(UnstableApi::class)

package mx.atoledo.musica.playback

import android.net.Uri
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSourceException
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.TransferListener
import java.io.IOException
import java.io.InterruptedIOException

/**
 * Si la conexion se corta a media descarga, vuelve a pedir el archivo desde el byte donde
 * se quedo, las veces que haga falta. El reproductor sigue con su buffer y, si se vacia,
 * espera. No se le deja ver el error: con un archivo sin tamano conocido volveria a
 * empezar la cancion desde el principio.
 *
 * Termina cuando vuelve la red o cuando se cancela la descarga (p. ej. al saltar de pista).
 */
class ResumingDataSource(private val upstream: DataSource) : DataSource {
    private var spec: DataSpec? = null
    private var delivered = 0L
    private var reopen = false

    class Factory(private val upstream: DataSource.Factory) : DataSource.Factory {
        override fun createDataSource(): DataSource = ResumingDataSource(upstream.createDataSource())
    }

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        spec = dataSpec
        delivered = 0
        reopen = false
        // Al inicio de la cancion un fallo lo maneja el reproductor; a la mitad se insiste
        if (dataSpec.position == 0L) return upstream.open(dataSpec)
        return insisting { upstream.open(dataSpec) }
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int =
        try {
            insisting {
                if (reopen) {
                    upstream.open(spec!!.subrange(delivered))
                    reopen = false
                }
                try {
                    upstream.read(buffer, offset, length).also { if (it > 0) delivered += it }
                } catch (e: IOException) {
                    reopen = true
                    throw e
                }
            }
        } catch (e: IOException) {
            // Se pidio desde justo despues del ultimo byte: ya estaba completo
            if (reopen && isOutOfRange(e)) C.RESULT_END_OF_INPUT else throw e
        }

    /** Repite [block] mientras falle por la red. */
    private fun <T> insisting(block: () -> T): T {
        var attempt = 0
        while (true) {
            try {
                return block()
            } catch (e: IOException) {
                // Una respuesta de error del servidor no se arregla insistiendo
                if (Thread.currentThread().isInterrupted || isOutOfRange(e) ||
                    e is HttpDataSource.InvalidResponseCodeException
                ) throw e
                attempt++
                Log.w("ResumingDataSource", "Conexion cortada tras $delivered bytes, reintento $attempt: ${e.message}")
                runCatching { upstream.close() }
                try {
                    Thread.sleep(minOf(8_000L, 500L shl minOf(attempt - 1, 4)))
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                    throw InterruptedIOException()
                }
            }
        }
    }

    private fun isOutOfRange(e: IOException) =
        e is DataSourceException && e.reason == PlaybackException.ERROR_CODE_IO_READ_POSITION_OUT_OF_RANGE

    override fun getUri(): Uri? = upstream.uri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        spec = null
        reopen = false
        upstream.close()
    }
}

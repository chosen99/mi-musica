@file:OptIn(UnstableApi::class)

package mx.atoledo.musica.playback

import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.datasource.cache.SimpleCache
import mx.atoledo.musica.data.AppSettings
import mx.atoledo.musica.data.CredentialStore
import mx.atoledo.musica.data.Quality
import mx.atoledo.musica.data.Settings
import mx.atoledo.musica.data.enc
import java.io.File
import java.io.IOException
import java.util.TreeSet

/**
 * Cache de audio en disco. Cada cancion se guarda con su id como llave.
 * Los MediaItems usan "navidrome://song/<id>"; la URL real (con la calidad elegida)
 * se arma al momento de descargar, y la calidad usada se guarda junto al archivo
 * para no mezclar pedazos de calidades distintas.
 */
object StreamCache {
    private const val SCHEME = "navidrome"
    private const val META_PARAMS = "mimusica-params"

    @Volatile
    private var cache: SimpleCache? = null

    fun get(context: Context): SimpleCache = cache ?: synchronized(this) {
        cache ?: run {
            val app = context.applicationContext
            val db = StandaloneDatabaseProvider(app)
            // Hasta la 1.0.2 el cache guardaba el tamano estimado (falso) de las conversiones
            File(app.cacheDir, "audio").takeIf { it.exists() }?.let { SimpleCache.delete(it, db) }
            SimpleCache(
                File(app.cacheDir, "audio-v2"),
                DynamicLruEvictor { AppSettings.current.cacheMb * 1024L * 1024L },
                db,
            ).also { cache = it }
        }
    }

    fun songUri(id: String): Uri = Uri.Builder().scheme(SCHEME).authority("song").appendPath(id).build()

    fun idOf(uri: Uri): String? = if (uri.scheme == SCHEME) uri.lastPathSegment else null

    // Sin estimateContentLength: mientras convierte, Navidrome anuncia un tamano mayor que el
    // real, el reproductor lo toma como una descarga cortada y se detiene.
    fun paramsFor(q: Quality, s: Settings): String =
        if (q.kbps == 0) "format=raw"
        else "format=${s.format.value}&maxBitRate=${q.kbps}"

    fun isMetered(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        return cm?.isActiveNetworkMetered ?: true
    }

    /** Calidad a usar ahora segun la red (datos moviles = red medida). */
    fun desiredParams(context: Context): String {
        val s = AppSettings.current
        return paramsFor(if (isMetered(context)) s.mobileQuality else s.wifiQuality, s)
    }

    /** Las dos calidades configuradas (Wi-Fi y datos) se consideran validas para lo ya descargado. */
    fun validParams(): Set<String> {
        val s = AppSettings.current
        return setOf(paramsFor(s.wifiQuality, s), paramsFor(s.mobileQuality, s))
    }

    fun storedParams(context: Context, id: String): String? =
        get(context).getContentMetadata(id).get(META_PARAMS, null as String?)

    fun isFullyCached(context: Context, id: String): Boolean {
        val c = get(context)
        val len = ContentMetadata.getContentLength(c.getContentMetadata(id))
        return len != C.LENGTH_UNSET.toLong() && c.isCached(id, 0, len)
    }

    /** Convierte navidrome://song/<id> en la URL real de stream de Navidrome. */
    private fun resolve(context: Context, uri: Uri): Uri {
        val id = idOf(uri) ?: return uri
        val session = CredentialStore(context).session() ?: throw IOException("No hay sesión iniciada")
        val c = get(context)
        val params = storedParams(context, id) ?: desiredParams(context).also { p ->
            c.applyContentMetadataMutations(id, ContentMetadataMutations().set(META_PARAMS, p))
        }
        return Uri.parse("${session.server}/rest/stream?id=${enc(id)}&$params&${session.subsonicQuery()}")
    }

    fun dataSourceFactory(context: Context): CacheDataSource.Factory {
        val app = context.applicationContext
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent("MiMusica")
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(15_000)
        val resolving = ResolvingDataSource.Factory(http) { spec -> spec.withUri(resolve(app, spec.uri)) }
        return CacheDataSource.Factory()
            .setCache(get(app))
            .setUpstreamDataSourceFactory(ResumingDataSource.Factory(resolving))
            .setCacheKeyFactory { spec -> idOf(spec.uri) ?: spec.uri.toString() }
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Para el reproductor. ExoPlayer pide no guardar lo que llega sin tamano conocido (justo
     * lo que el servidor va convirtiendo); sin quitar esa marca cada cancion se bajaria dos veces.
     */
    fun playerSourceFactory(cached: CacheDataSource.Factory): DataSource.Factory =
        ResolvingDataSource.Factory(cached) { spec ->
            spec.buildUpon().setFlags(spec.flags and DataSpec.FLAG_DONT_CACHE_IF_LENGTH_UNKNOWN.inv()).build()
        }

    fun usedBytes(context: Context): Long = get(context).cacheSpace

    /** (canciones con algo guardado, canciones completas) */
    fun songCounts(context: Context): Pair<Int, Int> {
        val keys = get(context).keys.filter { get(context).getCachedBytes(it, 0, Long.MAX_VALUE) > 0 }
        return keys.size to keys.count { isFullyCached(context, it) }
    }

    /** Borra todo el cache excepto las llaves indicadas (p. ej. la cancion que suena). */
    fun clear(context: Context, keep: Set<String> = emptySet()) {
        val c = get(context)
        for (key in c.keys.toList()) if (key !in keep) runCatching { c.removeResource(key) }
    }
}

/** LRU como el de Media3, pero el limite se lee de los ajustes cada vez (se puede cambiar en vivo). */
@UnstableApi
private class DynamicLruEvictor(private val maxBytes: () -> Long) : CacheEvictor {
    private val spans = TreeSet<CacheSpan>(
        compareBy<CacheSpan> { it.lastTouchTimestamp }.thenBy { it.key }.thenBy { it.position }
    )
    private var currentSize = 0L

    override fun requiresCacheSpanTouches() = true
    override fun onCacheInitialized() {}

    override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
        if (length != C.LENGTH_UNSET.toLong()) evict(cache, length)
    }

    override fun onSpanAdded(cache: Cache, span: CacheSpan) {
        spans.add(span)
        currentSize += span.length
        evict(cache, 0)
    }

    override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
        if (spans.remove(span)) currentSize -= span.length
    }

    override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
        onSpanRemoved(cache, oldSpan)
        onSpanAdded(cache, newSpan)
    }

    private fun evict(cache: Cache, required: Long) {
        while (currentSize + required > maxBytes() && spans.isNotEmpty()) {
            cache.removeSpan(spans.first())
        }
    }
}

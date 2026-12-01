package mx.atoledo.musica

import android.app.Application
import android.net.ConnectivityManager
import android.net.Network
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import mx.atoledo.musica.data.AppSettings
import mx.atoledo.musica.data.ArtistFolder
import mx.atoledo.musica.data.Settings
import mx.atoledo.musica.playback.StreamCache
import mx.atoledo.musica.data.AuthExpiredException
import mx.atoledo.musica.data.CredentialStore
import mx.atoledo.musica.data.FolderAlbum
import mx.atoledo.musica.data.FolderGrouper
import mx.atoledo.musica.data.NavidromeApi
import mx.atoledo.musica.data.Song
import mx.atoledo.musica.playback.MediaItems
import mx.atoledo.musica.playback.PlayerConnection
import java.io.File
import java.io.IOException

enum class SortMode(val label: String) {
    ARTIST("Artista"), YEAR("Año"), TITLE("Título"), RECENT("Recientes")
}

data class LibraryUi(
    val loading: Boolean = false,
    val loaded: Boolean = false,
    val error: String? = null,
    val albums: List<FolderAlbum> = emptyList(),
    val artists: List<ArtistFolder> = emptyList(),
    val songAlbum: Map<String, FolderAlbum> = emptyMap(),
)

data class LoginUi(val loading: Boolean = false, val error: String? = null)

class AppViewModel(app: Application) : AndroidViewModel(app) {
    init {
        AppSettings.init(app)
    }

    val store = CredentialStore(app)
    private val api = NavidromeApi()
    private val cacheFile = File(app.filesDir, "songs.json")
    val player = PlayerConnection(app)

    private val _loggedIn = MutableStateFlow(store.session() != null)
    val loggedIn: StateFlow<Boolean> = _loggedIn.asStateFlow()

    private val _login = MutableStateFlow(LoginUi())
    val loginUi: StateFlow<LoginUi> = _login.asStateFlow()

    private val _lib = MutableStateFlow(LibraryUi())
    val library: StateFlow<LibraryUi> = _lib.asStateFlow()

    val sort = MutableStateFlow(SortMode.ARTIST)
    val mixFolders = MutableStateFlow(store.mixFolders)

    private var songs: List<Song> = emptyList()

    // Si la ultima actualizacion fallo por falta de red, se reintenta sola al volver la conexion
    private val connectivity = app.getSystemService(ConnectivityManager::class.java)
    private val networkCallback = object : ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: Network) {
            if (_loggedIn.value && _lib.value.error != null && !_lib.value.loading) refresh()
        }
    }

    init {
        if (_loggedIn.value) {
            loadCache()
            refresh()
        }
        runCatching { connectivity?.registerDefaultNetworkCallback(networkCallback) }
    }

    // ---------------------------------------------------------------- imagenes
    fun coverUrl(coverId: String, size: Int = 300): String? =
        store.session()?.let { NavidromeApi.coverUrl(it, coverId, size) }

    fun albumCover(a: FolderAlbum, size: Int = 300): String? =
        a.songs.firstOrNull()?.let { coverUrl("al-${it.albumId}", size) }

    /** Hasta 4 portadas de artistas distintos para el mosaico del Mix. */
    fun mixCovers(a: FolderAlbum, size: Int = 200): List<String> =
        a.songs.sortedByDescending { it.hasCoverArt }
            .distinctBy { it.artist.lowercase() }
            .take(4)
            .mapNotNull { coverUrl("mf-${it.id}", size) }

    // ---------------------------------------------------------------- sesion
    fun login(server: String, user: String, password: String) {
        viewModelScope.launch {
            _login.value = LoginUi(loading = true)
            try {
                val s = api.login(server, user.trim(), password)
                store.save(s, password)
                _login.value = LoginUi()
                _loggedIn.value = true
                refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _login.value = LoginUi(error = friendly(e))
            }
        }
    }

    fun logout() {
        player.stop()
        store.clear()
        cacheFile.delete()
        songs = emptyList()
        _lib.value = LibraryUi()
        _loggedIn.value = false
    }

    // ---------------------------------------------------------------- biblioteca
    private fun regroup() {
        val albums = FolderGrouper.group(songs, mixFolders.value)
        val bySong = HashMap<String, FolderAlbum>(songs.size)
        albums.forEach { a -> a.songs.forEach { bySong[it.id] = a } }
        _lib.update {
            it.copy(
                loaded = true,
                albums = albums,
                artists = FolderGrouper.artists(albums),
                songAlbum = bySong,
            )
        }
    }

    private fun loadCache() {
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) {
                runCatching { NavidromeApi.json.decodeFromString<List<Song>>(cacheFile.readText()) }.getOrNull()
            }
            if (cached != null && songs.isEmpty()) {
                songs = cached
                regroup()
            }
        }
    }

    fun refresh() {
        viewModelScope.launch {
            val sess = store.session() ?: return@launch
            _lib.update { it.copy(loading = true, error = null) }
            try {
                val res = try {
                    api.songs(sess)
                } catch (e: AuthExpiredException) {
                    val pwd = store.password() ?: throw IOException("La sesión expiró, vuelve a iniciar sesión")
                    val fresh = api.login(sess.server, sess.username, pwd)
                    store.save(fresh, pwd)
                    api.songs(fresh)
                }
                res.newJwt?.let { store.updateJwt(it) }
                songs = res.songs
                regroup()
                withContext(Dispatchers.IO) {
                    cacheFile.writeText(NavidromeApi.json.encodeToString(res.songs))
                }
                _lib.update { it.copy(loading = false) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val offline = e is java.net.UnknownHostException || e is java.net.ConnectException ||
                    e is java.net.SocketTimeoutException
                val msg = if (offline && _lib.value.loaded) {
                    "Sin conexión con el servidor. Mostrando tu biblioteca guardada; se actualizará sola al volver la señal."
                } else {
                    friendly(e)
                }
                _lib.update { it.copy(loading = false, error = msg) }
            }
        }
    }

    fun setMixFolders(text: String) {
        val set = text.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
        store.mixFolders = set
        mixFolders.value = set
        regroup()
    }

    // ---------------------------------------------------------------- ajustes y cache
    val settings: StateFlow<Settings> = AppSettings.flow

    fun updateSettings(transform: (Settings) -> Settings) = AppSettings.update(transform)

    suspend fun cacheUsedBytes(): Long = withContext(Dispatchers.IO) {
        runCatching { StreamCache.usedBytes(getApplication()) }.getOrDefault(0L)
    }

    /** (canciones con algo guardado, canciones completas) */
    suspend fun cacheSongCounts(): Pair<Int, Int> = withContext(Dispatchers.IO) {
        runCatching { StreamCache.songCounts(getApplication()) }.getOrDefault(0 to 0)
    }

    /** Vacia el cache de audio, excepto la cancion que esta sonando. */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        StreamCache.clear(getApplication(), setOfNotNull(player.state.value.mediaId))
    }

    // ---------------------------------------------------------------- reproduccion
    private fun items(list: List<Song>, albumOf: (Song) -> String) =
        store.session()?.let { s -> list.map { MediaItems.from(it, s, albumOf(it)) } }

    fun play(album: FolderAlbum, index: Int, shuffle: Boolean = false) {
        var list = album.songs
        var start = index
        if (shuffle) {
            list = list.shuffled(); start = 0
        }
        items(list) { album.title }?.let { player.play(it, start) }
    }

    fun playArtist(artist: ArtistFolder, shuffle: Boolean) {
        val pairs = artist.albums.flatMap { a -> a.songs.map { it to a.title } }
            .let { if (shuffle) it.shuffled() else it }
        val titles = pairs.associate { it.first.id to it.second }
        items(pairs.map { it.first }) { titles[it.id].orEmpty() }?.let { player.play(it, 0) }
    }

    fun playSong(song: Song) {
        val album = _lib.value.songAlbum[song.id] ?: return
        play(album, album.songs.indexOfFirst { it.id == song.id }.coerceAtLeast(0))
    }

    fun playNext(song: Song) {
        val title = _lib.value.songAlbum[song.id]?.title.orEmpty()
        items(listOf(song)) { title }?.firstOrNull()?.let { player.playNext(it) }
    }

    fun addToQueue(song: Song) {
        val title = _lib.value.songAlbum[song.id]?.title.orEmpty()
        items(listOf(song)) { title }?.firstOrNull()?.let { player.addToQueue(it) }
    }

    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(networkCallback) }
        player.release()
    }

    private fun friendly(e: Exception): String = when (e) {
        is java.net.UnknownHostException -> "No se encontró el servidor. Revisa la dirección o tu conexión."
        is java.net.SocketTimeoutException -> "El servidor tardó demasiado en responder."
        is javax.net.ssl.SSLException -> "Error de certificado SSL con el servidor."
        else -> e.message ?: e.toString()
    }
}

package mx.atoledo.musica.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class Session(
    val server: String,
    val username: String,
    val jwt: String,
    val salt: String,
    val token: String,
) {
    /** Parametros de autenticacion Subsonic (no expiran: md5(password + salt)). */
    fun subsonicQuery(): String = "u=${enc(username)}&t=$token&s=$salt&v=1.16.1&c=MiMusica"
}

class AuthExpiredException : IOException("Sesión expirada")

internal fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

class NavidromeApi(private val http: OkHttpClient = defaultClient) {

    @Serializable
    private data class LoginResponse(
        val token: String,
        val subsonicSalt: String,
        val subsonicToken: String,
        val username: String = "",
    )

    data class SongsResult(val songs: List<Song>, val newJwt: String?)

    companion object {
        val defaultClient: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .build()
        }

        val json = Json {
            ignoreUnknownKeys = true
            coerceInputValues = true
            isLenient = true
        }

        fun normalizeServer(raw: String): String {
            var s = raw.trim().trimEnd('/')
            if (!s.startsWith("http://", true) && !s.startsWith("https://", true)) s = "https://$s"
            s = s.removeSuffix("/app").trimEnd('/')
            return s
        }

        fun streamUrl(s: Session, songId: String): String =
            "${s.server}/rest/stream?id=${enc(songId)}&${s.subsonicQuery()}"

        fun coverUrl(s: Session, coverId: String, size: Int): String =
            "${s.server}/rest/getCoverArt?id=${enc(coverId)}&size=$size&${s.subsonicQuery()}"
    }

    suspend fun login(server: String, user: String, password: String): Session = withContext(Dispatchers.IO) {
        val base = normalizeServer(server)
        val body = buildJsonObject {
            put("username", user)
            put("password", password)
        }.toString().toRequestBody("application/json".toMediaType())
        val req = Request.Builder().url("$base/auth/login").post(body).build()
        http.newCall(req).execute().use { r ->
            if (r.code == 401) throw IOException("Usuario o contraseña incorrectos")
            if (!r.isSuccessful) throw IOException("El servidor respondió ${r.code} al iniciar sesión")
            val lr = json.decodeFromString<LoginResponse>(r.body.string())
            Session(base, lr.username.ifBlank { user }, lr.token, lr.subsonicSalt, lr.subsonicToken)
        }
    }

    /** Descarga todas las canciones (con su ruta real) paginando de 1000 en 1000. */
    suspend fun songs(s: Session): SongsResult = withContext(Dispatchers.IO) {
        val all = ArrayList<Song>()
        val page = 1000
        var start = 0
        var jwt = s.jwt
        var refreshed: String? = null
        var got: Int
        do {
            val req = Request.Builder()
                .url("${s.server}/api/song?_start=$start&_end=${start + page}&_sort=path&_order=ASC")
                .header("x-nd-authorization", "Bearer $jwt")
                .build()
            got = http.newCall(req).execute().use { r ->
                if (r.code == 401 || r.code == 403) throw AuthExpiredException()
                if (!r.isSuccessful) throw IOException("El servidor respondió ${r.code} al leer canciones")
                r.header("x-nd-authorization")?.removePrefix("Bearer ")?.trim()
                    ?.takeIf { it.isNotEmpty() }?.let { jwt = it; refreshed = it }
                val list = json.decodeFromString<List<Song>>(r.body.string())
                all += list
                list.size
            }
            start += page
        } while (got == page)
        SongsResult(all, refreshed)
    }

    suspend fun scrobble(s: Session, songId: String, submission: Boolean) = withContext(Dispatchers.IO) {
        runCatching {
            val url = "${s.server}/rest/scrobble?id=${enc(songId)}&submission=$submission&${s.subsonicQuery()}"
            http.newCall(Request.Builder().url(url).build()).execute().close()
        }
    }
}

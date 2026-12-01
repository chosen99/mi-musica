package mx.atoledo.musica.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.ui.graphics.Color
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class Quality(val label: String, val kbps: Int) {
    ORIGINAL("Original (sin convertir)", 0),
    K320("320 kbps", 320),
    K256("256 kbps", 256),
    K192("192 kbps", 192),
    K128("128 kbps", 128),
    K96("96 kbps", 96),
    K64("64 kbps", 64);

    /** Consumo aproximado en MB por hora (Original depende del archivo). */
    val mbPerHour: Int get() = kbps * 3600 / 8 / 1000
}

enum class TranscodeFormat(val label: String, val value: String) {
    OPUS("Opus (mejor sonido por kbps)", "opus"),
    MP3("MP3 (más compatible)", "mp3"),
}

/** Paletas de color. [accent] es el color principal y [accent2] el segundo color de los degradados. */
enum class AppTheme(val label: String, val accent: Color, val accent2: Color) {
    NARANJA("Naranja", Color(0xFFFF8A3D), Color(0xFF8E2DE2)),
    ROSA("Rosa", Color(0xFFFF5C9A), Color(0xFF7B5CFF)),
    MORADO("Morado", Color(0xFFB58CFF), Color(0xFF4FC3F7)),
    AZUL("Azul", Color(0xFF5AA9FF), Color(0xFF7C4DFF)),
    TURQUESA("Turquesa", Color(0xFF3DDCC4), Color(0xFF3D7BFF)),
    VERDE("Verde", Color(0xFF7BD88F), Color(0xFF2BB3A0)),
    AMBAR("Ámbar", Color(0xFFFFC23D), Color(0xFFFF5C5C)),
    ROJO("Rojo", Color(0xFFFF5A5A), Color(0xFFFF9A3D)),
    /** Colores del fondo de pantalla (Android 12+). */
    DYNAMIC("Material You", Color(0xFF9FA8DA), Color(0xFFA5D6A7)),
}

data class Settings(
    val wifiQuality: Quality = Quality.ORIGINAL,
    val mobileQuality: Quality = Quality.K128,
    val format: TranscodeFormat = TranscodeFormat.OPUS,
    /** Canciones que se descargan completas por adelantado. */
    val ahead: Int = 1,
    /** Canciones ya escuchadas que se conservan en el caché. */
    val behind: Int = 1,
    val cacheMb: Int = 500,
    val theme: AppTheme = AppTheme.NARANJA,
    /** Fondo negro puro (pantallas AMOLED). */
    val pureBlack: Boolean = false,
) {
    companion object {
        const val MAX_AHEAD = 5
        const val MAX_BEHIND = 5
        const val MIN_CACHE_MB = 100
        const val MAX_CACHE_MB = 4000
    }
}

/** Ajustes compartidos entre la interfaz y el servicio de reproduccion (mismo proceso). */
object AppSettings {
    private var prefs: SharedPreferences? = null
    private val _flow = MutableStateFlow(Settings())
    val flow: StateFlow<Settings> = _flow.asStateFlow()
    val current: Settings get() = _flow.value

    fun init(context: Context) {
        if (prefs != null) return
        synchronized(this) {
            if (prefs != null) return
            val p = context.applicationContext.getSharedPreferences("player_settings", Context.MODE_PRIVATE)
            val d = Settings()
            _flow.value = Settings(
                wifiQuality = enumOr(p.getString("wifiQuality", null), d.wifiQuality),
                mobileQuality = enumOr(p.getString("mobileQuality", null), d.mobileQuality),
                format = enumOr(p.getString("format", null), d.format),
                ahead = p.getInt("ahead", d.ahead).coerceIn(0, Settings.MAX_AHEAD),
                behind = p.getInt("behind", d.behind).coerceIn(0, Settings.MAX_BEHIND),
                cacheMb = p.getInt("cacheMb", d.cacheMb).coerceIn(Settings.MIN_CACHE_MB, Settings.MAX_CACHE_MB),
                theme = enumOr(p.getString("theme", null), d.theme),
                pureBlack = p.getBoolean("pureBlack", d.pureBlack),
            )
            prefs = p
        }
    }

    fun update(transform: (Settings) -> Settings) {
        val s = transform(_flow.value)
        _flow.value = s
        prefs?.edit()
            ?.putString("wifiQuality", s.wifiQuality.name)
            ?.putString("mobileQuality", s.mobileQuality.name)
            ?.putString("format", s.format.name)
            ?.putInt("ahead", s.ahead)
            ?.putInt("behind", s.behind)
            ?.putInt("cacheMb", s.cacheMb)
            ?.putString("theme", s.theme.name)
            ?.putBoolean("pureBlack", s.pureBlack)
            ?.apply()
    }

    private inline fun <reified E : Enum<E>> enumOr(name: String?, default: E): E =
        name?.let { n -> enumValues<E>().firstOrNull { it.name == n } } ?: default
}

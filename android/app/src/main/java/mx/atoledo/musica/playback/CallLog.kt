package mx.atoledo.musica.playback

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Ultimos avisos de llamada que recibio la app. Se ven en Configuracion y sirven para saber
 * que le cuenta cada autoestereo a las apps cuando no pausa como deberia.
 */
object CallLog {
    private const val MAX = 30

    fun add(context: Context, text: String) {
        val time = SimpleDateFormat("dd/MM HH:mm:ss", Locale.getDefault()).format(Date())
        val lines = (listOf("$time  $text") + read(context)).take(MAX)
        prefs(context).edit().putString("lines", lines.joinToString("\n")).apply()
    }

    /** Los mas recientes primero. */
    fun read(context: Context): List<String> =
        prefs(context).getString("lines", null)?.split('\n').orEmpty()

    private fun prefs(context: Context) = context.getSharedPreferences("llamadas", Context.MODE_PRIVATE)
}

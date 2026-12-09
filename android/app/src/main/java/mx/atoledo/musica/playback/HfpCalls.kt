package mx.atoledo.musica.playback

/**
 * Llamadas abiertas en el telefono conectado por manos libres (el autoestereo es el "auricular").
 *
 * El aviso de Android trae un objeto que las apps no pueden usar directamente, pero su
 * descripcion de texto incluye el equipo, el numero de llamada y el estado (el telefono
 * marcado viene oculto):
 * `BluetoothHeadsetClientCall{mDevice: 123, mId: 1, ..., mState: INCOMING, ...}`
 */
class HfpCalls {
    private val open = mutableMapOf<Pair<String, String>, String>() // (equipo, llamada) -> estado

    val active: Boolean get() = open.isNotEmpty()

    /** Aplica un aviso y devuelve el estado de esa llamada, o null si no se entiende. */
    fun update(description: String): String? {
        val state = field(description, "mState") ?: return null
        val key = (field(description, "mDevice") ?: "") to (field(description, "mId") ?: "")
        if (state == "TERMINATED") open.remove(key) else open[key] = state
        return state
    }

    /** Olvida las llamadas de un telefono que se desconecto. True si tenia alguna. */
    fun forget(vararg deviceIds: String): Boolean = open.keys.removeAll { it.first in deviceIds }

    private fun field(description: String, name: String): String? =
        Regex("\\b$name: ([^,}]+)").find(description)?.groupValues?.get(1)?.trim()
}

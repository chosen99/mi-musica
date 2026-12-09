package mx.atoledo.musica.playback

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.AudioPlaybackConfiguration
import android.media.AudioRecordingConfiguration
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Parcelable
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Junta todas las pistas de que hay una llamada y avisa cuando empieza o termina.
 *
 * - Modo de audio del sistema: llamadas del propio equipo (telefono, WhatsApp).
 * - Manos libres Bluetooth: el equipo es un autoestereo y la llamada ocurre en el telefono
 *   conectado. Requiere el permiso "Dispositivos cercanos" en Android 12 o posterior.
 * - Timbre, voz o microfono de llamada usados por otra app: para autoestereos con su propia
 *   app de telefono, que no avisan por las vias anteriores.
 */
class CallSignals(
    private val context: Context,
    private val scope: CoroutineScope,
    private val onCall: (Boolean) -> Unit,
    private val onPhoneGone: () -> Unit,
) {
    private enum class Source(val label: String) {
        MODE("Modo de llamada del sistema"),
        BT_CALL("Llamada en el teléfono Bluetooth"),
        BT_AUDIO("Voz del manos libres Bluetooth"),
        SOUND("Timbre o voz de otra app"),
        MIC("Micrófono en llamada"),
    }

    private val audio = context.getSystemService(AudioManager::class.java)
    private val main = Handler(Looper.getMainLooper())
    private val active = mutableSetOf<Source>()
    private val calls = HfpCalls()
    private var audioDevice: BluetoothDevice? = null
    private var poller: Job? = null
    private var modeListener: Any? = null

    private val playbackCallback = object : AudioManager.AudioPlaybackCallback() {
        override fun onPlaybackConfigChanged(configs: MutableList<AudioPlaybackConfiguration>) {
            set(Source.SOUND, configs.any { it.audioAttributes.usage in CALL_USAGES })
        }
    }

    private val recordingCallback = object : AudioManager.AudioRecordingCallback() {
        override fun onRecordingConfigChanged(configs: MutableList<AudioRecordingConfiguration>) {
            set(Source.MIC, configs.any {
                it.clientAudioSource == MediaRecorder.AudioSource.VOICE_COMMUNICATION ||
                    it.clientAudioSource == MediaRecorder.AudioSource.VOICE_CALL
            })
        }
    }

    private val bluetooth = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                ACTION_CALL_CHANGED -> {
                    val call = runCatching {
                        IntentCompat.getParcelableExtra(intent, EXTRA_CALL, Parcelable::class.java)
                    }.getOrNull()
                    val state = call?.let { calls.update(it.toString()) }
                    if (state == null) CallLog.add(context, "Aviso de llamada Bluetooth que no se pudo leer")
                    set(Source.BT_CALL, calls.active)
                }
                ACTION_AUDIO_STATE_CHANGED -> {
                    val on = intent.getIntExtra(BluetoothProfile.EXTRA_STATE, 0) == BluetoothProfile.STATE_CONNECTED
                    audioDevice = if (on) device(intent) else null
                    set(Source.BT_AUDIO, on)
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    val gone = device(intent) ?: return
                    val hadCall = calls.forget(gone.hashCode().toString(), gone.toString())
                    val hadAudio = audioDevice == gone
                    if (!hadCall && !hadAudio) return // se desconecto otra cosa
                    CallLog.add(context, "El teléfono Bluetooth se desconectó")
                    onPhoneGone()
                    if (hadAudio) {
                        audioDevice = null
                        set(Source.BT_AUDIO, false)
                    }
                    set(Source.BT_CALL, calls.active)
                }
            }
        }
    }

    fun start() {
        if (Build.VERSION.SDK_INT >= 31) {
            val listener = AudioManager.OnModeChangedListener { onMode(it) }
            audio.addOnModeChangedListener({ scope.launch { it.run() } }, listener)
            modeListener = listener
        } else {
            poller = scope.launch {
                while (isActive) {
                    onMode(audio.mode)
                    delay(1_000)
                }
            }
        }
        onMode(audio.mode)
        audio.registerAudioPlaybackCallback(playbackCallback, main)
        audio.registerAudioRecordingCallback(recordingCallback, main)
        val filter = IntentFilter().apply {
            addAction(ACTION_CALL_CHANGED)
            addAction(ACTION_AUDIO_STATE_CHANGED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
        }
        // Solo se aceptan avisos de quien tiene permisos de Bluetooth (el sistema)
        val sender =
            if (Build.VERSION.SDK_INT >= 31) Manifest.permission.BLUETOOTH_CONNECT else Manifest.permission.BLUETOOTH
        ContextCompat.registerReceiver(context, bluetooth, filter, sender, main, ContextCompat.RECEIVER_EXPORTED)
    }

    fun release() {
        poller?.cancel()
        if (Build.VERSION.SDK_INT >= 31) {
            (modeListener as? AudioManager.OnModeChangedListener)?.let { audio.removeOnModeChangedListener(it) }
        }
        audio.unregisterAudioPlaybackCallback(playbackCallback)
        audio.unregisterAudioRecordingCallback(recordingCallback)
        context.unregisterReceiver(bluetooth)
    }

    private fun device(intent: Intent): BluetoothDevice? =
        IntentCompat.getParcelableExtra(intent, BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)

    private fun onMode(mode: Int) = set(
        Source.MODE,
        // 4 = filtrando llamada, 5 y 6 = llamada redirigida
        mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION || mode in 4..6,
    )

    private fun set(source: Source, on: Boolean) {
        val wasInCall = active.isNotEmpty()
        val changed = if (on) active.add(source) else active.remove(source)
        if (!changed) return
        CallLog.add(context, "${source.label}: ${if (on) "empezó" else "terminó"}")
        if (wasInCall != active.isNotEmpty()) onCall(active.isNotEmpty())
    }

    private companion object {
        // Avisos del manos libres en modo "auricular"; Android no publica las constantes
        const val ACTION_CALL_CHANGED = "android.bluetooth.headsetclient.profile.action.AG_CALL_CHANGED"
        const val ACTION_AUDIO_STATE_CHANGED = "android.bluetooth.headsetclient.profile.action.AUDIO_STATE_CHANGED"
        const val EXTRA_CALL = "android.bluetooth.headsetclient.extra.CALL"

        val CALL_USAGES = setOf(
            AudioAttributes.USAGE_VOICE_COMMUNICATION,
            AudioAttributes.USAGE_VOICE_COMMUNICATION_SIGNALLING,
            AudioAttributes.USAGE_NOTIFICATION_RINGTONE,
        )
    }
}

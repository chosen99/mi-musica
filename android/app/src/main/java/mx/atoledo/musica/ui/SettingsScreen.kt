package mx.atoledo.musica.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import mx.atoledo.musica.playback.CallLog
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material3.Switch
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import mx.atoledo.musica.data.AppTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CellTower
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import mx.atoledo.musica.AppViewModel
import mx.atoledo.musica.data.Quality
import mx.atoledo.musica.data.Settings
import mx.atoledo.musica.data.TranscodeFormat
import kotlin.math.roundToInt

private fun qualityHint(q: Quality) =
    if (q == Quality.ORIGINAL) "El archivo tal cual (FLAC puede gastar 400+ MB por hora)"
    else "≈ ${q.mbPerHour} MB por hora"

private fun formatMb(bytes: Long): String {
    val mb = bytes / (1024.0 * 1024.0)
    return when {
        mb >= 1000 -> "%.1f GB".format(mb / 1024)
        mb >= 100 -> "${mb.roundToInt()} MB"
        else -> "%.1f MB".format(mb)
    }
}

@Composable
fun SettingsScreen(vm: AppViewModel, onBack: () -> Unit) {
    val s by vm.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var used by remember { mutableLongStateOf(0L) }
    var picker by remember { mutableStateOf<String?>(null) } // "wifi" | "mobile" | "format"
    var mixDialog by remember { mutableStateOf(false) }
    var logoutDialog by remember { mutableStateOf(false) }
    var cacheSlider by remember(s.cacheMb) { mutableFloatStateOf(s.cacheMb.toFloat()) }

    // Uso del cache, refrescado cada pocos segundos mientras la pantalla esta abierta
    var counts by remember { mutableStateOf(0 to 0) }
    LaunchedEffect(Unit) {
        while (true) {
            used = vm.cacheUsedBytes()
            counts = vm.cacheSongCounts()
            delay(2_000)
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
            Text("Configuración", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        }

        // ------------------------------------------------------------ apariencia
        Header("Tema")
        ThemePicker(selected = s.theme) { t -> vm.updateSettings { it.copy(theme = t) } }
        ListItem(
            headlineContent = { Text("Negro puro") },
            supportingContent = { Text("Fondo totalmente negro; en pantallas AMOLED ahorra batería") },
            leadingContent = { Icon(Icons.Rounded.DarkMode, null) },
            trailingContent = {
                Switch(checked = s.pureBlack, onCheckedChange = { v -> vm.updateSettings { it.copy(pureBlack = v) } })
            },
            colors = ListItemDefaults.colors(containerColor = Color.Transparent),
            modifier = Modifier.clickable { vm.updateSettings { it.copy(pureBlack = !it.pureBlack) } },
        )

        // ------------------------------------------------------------ calidad
        Header("Calidad de streaming")
        SettingRow(Icons.Rounded.Wifi, "En Wi-Fi", "${s.wifiQuality.label} · ${qualityHint(s.wifiQuality)}") { picker = "wifi" }
        SettingRow(Icons.Rounded.CellTower, "Con datos móviles", "${s.mobileQuality.label} · ${qualityHint(s.mobileQuality)}") { picker = "mobile" }
        SettingRow(Icons.Rounded.GraphicEq, "Formato al convertir", s.format.label) { picker = "format" }
        Note(
            "En carretera conviene 96 o 128 kbps en datos móviles. Tu servidor convierte la música al vuelo. " +
                "El cambio aplica desde la siguiente canción que se descargue."
        )

        // ------------------------------------------------------------ cache
        Header("Descarga anticipada")
        Stepper(
            title = "Canciones por delante",
            subtitle = "Se descargan completas antes de que suenen",
            value = s.ahead, max = Settings.MAX_AHEAD,
        ) { v -> vm.updateSettings { it.copy(ahead = v) } }
        Stepper(
            title = "Canciones a conservar atrás",
            subtitle = "Las ya escuchadas que siguen guardadas; las más viejas se borran",
            value = s.behind, max = Settings.MAX_BEHIND,
        ) { v -> vm.updateSettings { it.copy(behind = v) } }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Tamaño máximo del caché", style = MaterialTheme.typography.bodyLarge)
                Text(formatMb(cacheSlider.roundToInt() * 1024L * 1024L), color = MaterialTheme.colorScheme.primary)
            }
            Slider(
                value = cacheSlider,
                onValueChange = { cacheSlider = (it / 100).roundToInt() * 100f },
                onValueChangeFinished = { vm.updateSettings { it.copy(cacheMb = cacheSlider.roundToInt()) } },
                valueRange = Settings.MIN_CACHE_MB.toFloat()..Settings.MAX_CACHE_MB.toFloat(),
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val (total, complete) = counts
                val songsText = when {
                    total == 0 -> ""
                    total == complete -> " · $total ${if (total == 1) "canción" else "canciones"}"
                    else -> " · $complete completas + ${total - complete} en descarga"
                }
                Text(
                    "En uso: ${formatMb(used)}$songsText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f),
                )
                OutlinedButton(onClick = { scope.launch { vm.clearCache(); used = vm.cacheUsedBytes() } }) {
                    Text("Vaciar caché")
                }
            }
        }
        Note("Ejemplo con 1 y 1: mientras suena una canción, la siguiente ya está en el teléfono y la anterior se conserva; al avanzar se borra la de más atrás.")

        // ------------------------------------------------------------ llamadas
        Header("Llamadas")
        CallSettings()

        // ------------------------------------------------------------ biblioteca y cuenta
        Header("Biblioteca")
        val mixes by vm.mixFolders.collectAsState()
        SettingRow(Icons.Rounded.Folder, "Carpetas de mixes", mixes.joinToString(", ")) { mixDialog = true }

        Header("Cuenta")
        val session = remember { vm.store.session() }
        SettingRow(Icons.AutoMirrored.Rounded.Logout, "Cerrar sesión", session?.let { "${it.username} · ${it.server}" } ?: "") {
            logoutDialog = true
        }
        Spacer(Modifier.height(32.dp))
    }

    when (picker) {
        "wifi" -> ChoiceDialog("Calidad en Wi-Fi", Quality.entries, s.wifiQuality, { "${it.label}\n${qualityHint(it)}" }, { picker = null }) { q ->
            vm.updateSettings { it.copy(wifiQuality = q) }
        }
        "mobile" -> ChoiceDialog("Calidad con datos móviles", Quality.entries, s.mobileQuality, { "${it.label}\n${qualityHint(it)}" }, { picker = null }) { q ->
            vm.updateSettings { it.copy(mobileQuality = q) }
        }
        "format" -> ChoiceDialog("Formato al convertir", TranscodeFormat.entries, s.format, { it.label }, { picker = null }) { f ->
            vm.updateSettings { it.copy(format = f) }
        }
    }

    if (mixDialog) {
        var text by remember { mutableStateOf(vm.mixFolders.value.joinToString(", ")) }
        AlertDialog(
            onDismissRequest = { mixDialog = false },
            title = { Text("Carpetas de mixes") },
            text = {
                Column {
                    Text("Todo lo que esté dentro de estas carpetas (primer nivel) se muestra como un solo álbum Mix. Separa varias con comas.")
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true)
                }
            },
            confirmButton = { TextButton(onClick = { vm.setMixFolders(text); mixDialog = false }) { Text("Guardar") } },
            dismissButton = { TextButton(onClick = { mixDialog = false }) { Text("Cancelar") } },
        )
    }

    if (logoutDialog) {
        AlertDialog(
            onDismissRequest = { logoutDialog = false },
            title = { Text("¿Cerrar sesión?") },
            text = { Text("Se detendrá la música y tendrás que volver a escribir tu contraseña.") },
            confirmButton = { TextButton(onClick = { logoutDialog = false; vm.logout() }) { Text("Cerrar sesión") } },
            dismissButton = { TextButton(onClick = { logoutDialog = false }) { Text("Cancelar") } },
        )
    }
}

@Composable
private fun CallSettings() {
    val context = LocalContext.current
    fun granted() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
        PackageManager.PERMISSION_GRANTED
    var allowed by remember { mutableStateOf(granted()) }
    var log by remember { mutableStateOf<List<String>?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed = it }

    if (!allowed) {
        SettingRow(
            Icons.Rounded.Bluetooth,
            "Permitir detectar llamadas por Bluetooth",
            "Para pausar cuando el teléfono conectado al autoestéreo está en llamada. " +
                "Si no aparece la pregunta, actívalo en Ajustes de Android: permiso \"Dispositivos cercanos\".",
        ) { launcher.launch(Manifest.permission.BLUETOOTH_CONNECT) }
    }
    SettingRow(Icons.Rounded.Phone, "Registro de llamadas", "Lo que este equipo le avisó a la app") {
        log = CallLog.read(context)
    }

    log?.let { lines ->
        AlertDialog(
            onDismissRequest = { log = null },
            title = { Text("Registro de llamadas") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (lines.isEmpty()) Text("Todavía no hay avisos. Pon música, haz una llamada y vuelve aquí.")
                    lines.forEach { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = { TextButton(onClick = { log = null }) { Text("Cerrar") } },
        )
    }
}

@Composable
private fun ThemePicker(selected: AppTheme, onSelect: (AppTheme) -> Unit) {
    val options = AppTheme.entries.filter { it != AppTheme.DYNAMIC || dynamicColorAvailable }
    Row(
        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { t ->
            val isSel = t == selected
            Column(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelect(t) }
                    .padding(horizontal = 6.dp, vertical = 6.dp)
                    .width(64.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(0f to t.accent, 0.6f to t.accent, 1f to t.accent2))
                        .then(
                            if (isSel) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                            else Modifier
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    when {
                        isSel -> Icon(Icons.Rounded.Check, "Seleccionado", tint = Color.White)
                        t == AppTheme.DYNAMIC -> Icon(Icons.Rounded.Wallpaper, null, tint = Color.White)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    t.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    maxLines = 2,
                )
            }
        }
    }
}

@Composable
private fun Header(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = 20.dp, top = 24.dp, bottom = 4.dp),
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp),
    )
}

@Composable
private fun SettingRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { if (subtitle.isNotEmpty()) Text(subtitle) },
        leadingContent = { Icon(icon, null) },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun Stepper(title: String, subtitle: String, value: Int, max: Int, onChange: (Int) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        FilledTonalIconButton(onClick = { onChange(value - 1) }, enabled = value > 0) { Icon(Icons.Rounded.Remove, "Menos") }
        Text(
            value.toString(),
            style = MaterialTheme.typography.titleLarge,
            modifier = Modifier.width(40.dp),
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
        )
        FilledTonalIconButton(onClick = { onChange(value + 1) }, enabled = value < max) { Icon(Icons.Rounded.Add, "Más") }
    }
}

@Composable
private fun <T> ChoiceDialog(
    title: String,
    options: List<T>,
    selected: T,
    label: (T) -> String,
    onDismiss: () -> Unit,
    onSelect: (T) -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                options.forEach { o ->
                    Row(
                        Modifier.fillMaxWidth().clickable { onSelect(o); onDismiss() }.padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = o == selected, onClick = { onSelect(o); onDismiss() })
                        Box(Modifier.padding(start = 8.dp)) {
                            val parts = label(o).split('\n')
                            Column {
                                Text(parts[0])
                                if (parts.size > 1) {
                                    Text(parts[1], style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Cerrar") } },
    )
}

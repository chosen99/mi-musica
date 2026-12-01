package mx.atoledo.musica.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import mx.atoledo.musica.AppViewModel
import mx.atoledo.musica.playback.PlayerUiState

@Composable
fun MiniPlayer(state: PlayerUiState, onOpen: () -> Unit, onToggle: () -> Unit, onNext: () -> Unit) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth()) {
        Column {
            LinearProgressIndicator(
                progress = { if (state.durationMs > 0) state.positionMs.toFloat() / state.durationMs else 0f },
                modifier = Modifier.fillMaxWidth().height(2.dp),
            )
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CoverImage(state.artworkUri, Modifier.size(44.dp), 4.dp)
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(
                        state.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        state.artist, style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onToggle) {
                    Icon(if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow, "Reproducir/Pausa")
                }
                IconButton(onClick = onNext) { Icon(Icons.Rounded.SkipNext, "Siguiente") }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(vm: AppViewModel, state: PlayerUiState, onClose: () -> Unit) {
    BackHandler(onBack = onClose)
    var showQueue by remember { mutableStateOf(false) }
    var dragging by remember { mutableStateOf<Float?>(null) }
    val p = vm.player
    val dur = state.durationMs.coerceAtLeast(1)

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        BoxWithConstraints(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(MaterialTheme.colorScheme.primary.copy(alpha = 0.28f), MaterialTheme.colorScheme.background)
                    )
                )
        ) {
            // Pantalla ancha (tableta, autoestéreo, teléfono en horizontal): carátula a la izquierda, controles a la derecha.
            val wide = maxWidth > maxHeight
            val compact = maxHeight < 420.dp
            val cover: @Composable (Modifier) -> Unit = { mod ->
                BoxWithConstraints(mod, contentAlignment = Alignment.Center) {
                    val side = minOf(maxWidth, maxHeight, 520.dp)
                    CoverImage(state.artworkUri?.replace("size=600", "size=1000"), Modifier.size(side), 12.dp)
                }
            }
            val header: @Composable () -> Unit = {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onClose) { Icon(Icons.Rounded.KeyboardArrowDown, "Cerrar") }
                    Text(
                        state.album, modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                        style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    IconButton(onClick = { showQueue = true }) { Icon(Icons.AutoMirrored.Rounded.QueueMusic, "Cola") }
                }
            }
            val controls: @Composable () -> Unit = {
                Column(Modifier.fillMaxWidth()) {
                    Text(
                        state.title,
                        style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold, maxLines = if (compact) 1 else 2, overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        state.artist, style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.height(if (compact) 4.dp else 12.dp))
                WavySeekBar(
                    progress = dragging ?: (state.positionMs.toFloat() / dur).coerceIn(0f, 1f),
                    playing = state.isPlaying,
                    onSeek = { dragging = it },
                    onSeekFinished = {
                        dragging?.let { p.seekTo((it * dur).toLong()) }
                        dragging = null
                    },
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(
                        formatTime(dragging?.let { (it * dur).toLong() } ?: state.positionMs),
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(formatTime(state.durationMs), style = MaterialTheme.typography.labelSmall)
                }
                Row(
                    Modifier.fillMaxWidth().padding(vertical = if (compact) 4.dp else 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = p::toggleShuffle) {
                        Icon(
                            Icons.Rounded.Shuffle, "Aleatorio",
                            tint = if (state.shuffle) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    IconButton(onClick = p::previous, modifier = Modifier.size(if (compact) 48.dp else 56.dp)) {
                        Icon(Icons.Rounded.SkipPrevious, "Anterior", Modifier.size(if (compact) 30.dp else 36.dp))
                    }
                    FilledIconButton(onClick = p::toggle, modifier = Modifier.size(if (compact) 60.dp else 72.dp)) {
                        if (state.isBuffering && !state.isPlaying) {
                            CircularProgressIndicator(Modifier.size(28.dp), strokeWidth = 3.dp, color = MaterialTheme.colorScheme.onPrimary)
                        } else {
                            Icon(
                                if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                "Reproducir/Pausa", Modifier.size(if (compact) 34.dp else 40.dp),
                            )
                        }
                    }
                    IconButton(onClick = p::next, modifier = Modifier.size(if (compact) 48.dp else 56.dp)) {
                        Icon(Icons.Rounded.SkipNext, "Siguiente", Modifier.size(if (compact) 30.dp else 36.dp))
                    }
                    IconButton(onClick = p::cycleRepeat) {
                        Icon(
                            if (state.repeatMode == Player.REPEAT_MODE_ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
                            "Repetir",
                            tint = if (state.repeatMode == Player.REPEAT_MODE_OFF) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

            if (wide) {
                Row(
                    Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(32.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    cover(Modifier.weight(1f).fillMaxHeight())
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                        header()
                        Spacer(Modifier.weight(1f))
                        controls()
                        Spacer(Modifier.weight(1f))
                    }
                }
            } else {
                Column(
                    Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    header()
                    cover(Modifier.weight(1f).fillMaxWidth().padding(vertical = 12.dp))
                    controls()
                    Spacer(Modifier.height(24.dp))
                }
            }
        }
    }

    if (showQueue) {
        ModalBottomSheet(onDismissRequest = { showQueue = false }) {
            val current = state.queue.indexOfFirst { it.index == state.currentIndex }.coerceAtLeast(0)
            val listState = rememberLazyListState(initialFirstVisibleItemIndex = current)
            Text(
                "Cola de reproducción", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 20.dp, bottom = 8.dp),
            )
            LazyColumn(state = listState) {
                items(state.queue, key = { "${it.index}-${it.id}" }) { e ->
                    val isCurrent = e.index == state.currentIndex
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clickable { p.playIndex(e.index) }
                            .background(if (isCurrent) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f) else Color.Transparent)
                            .padding(horizontal = 20.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CoverImage(e.artworkUri?.replace("size=600", "size=150"), Modifier.size(40.dp), 4.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(
                                e.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                e.artist, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

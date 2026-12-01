package mx.atoledo.musica.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.atoledo.musica.AppViewModel
import mx.atoledo.musica.SortMode
import mx.atoledo.musica.data.FolderAlbum

fun sortAlbums(list: List<FolderAlbum>, mode: SortMode): List<FolderAlbum> = when (mode) {
    SortMode.ARTIST -> list.sortedWith(
        compareBy({ it.artist.lowercase().removePrefix("the ") }, { it.year }, { it.title.lowercase() })
    )
    SortMode.YEAR -> list.sortedWith(compareByDescending<FolderAlbum> { it.year }.thenBy { it.title.lowercase() })
    SortMode.TITLE -> list.sortedBy { it.title.lowercase() }
    SortMode.RECENT -> list.sortedByDescending { it.addedAt }
}

private fun LazyGridScope.full(content: @Composable () -> Unit) =
    item(span = { GridItemSpan(maxLineSpan) }) { content() }

@Composable
fun HomeScreen(vm: AppViewModel, onAlbum: (FolderAlbum) -> Unit, onSettings: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val sort by vm.sort.collectAsState()

    val mixes = remember(lib.albums) { lib.albums.filter { it.isMix } }
    val regular = remember(lib.albums) { lib.albums.filter { !it.isMix } }
    val sorted = remember(regular, sort) { sortAlbums(regular, sort) }
    val recent = remember(regular) { regular.sortedByDescending { it.addedAt }.take(12) }

    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 8.dp),
    ) {
        full {
            Row(Modifier.fillMaxWidth().padding(start = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AppLogo(Modifier.size(34.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    "Mi Música",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
                if (lib.loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                IconButton(onClick = vm::refresh, enabled = !lib.loading) { Icon(Icons.Rounded.Refresh, "Actualizar") }
                IconButton(onClick = onSettings) { Icon(Icons.Rounded.Settings, "Configuración") }
            }
        }

        if (!lib.loaded && lib.loading) {
            full {
                Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
        }

        lib.error?.let { err ->
            full {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                    modifier = Modifier.fillMaxWidth().padding(6.dp),
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(err, color = MaterialTheme.colorScheme.onErrorContainer)
                        TextButton(onClick = vm::refresh) { Text("Reintentar") }
                    }
                }
            }
        }

        if (mixes.isNotEmpty()) {
            full { SectionTitle("Tus mixes") }
            full {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(horizontal = 6.dp)) {
                    items(mixes, key = { it.key }) { m ->
                        Column(
                            Modifier
                                .width(200.dp)
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onAlbum(m) }
                        ) {
                            AlbumArt(m, vm, Modifier.size(200.dp), corner = 10.dp)
                            Text(
                                "${m.songs.size} canciones · ${formatTotal(m.durationSec)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 6.dp),
                            )
                        }
                    }
                }
            }
        }

        if (recent.isNotEmpty()) {
            full { SectionTitle("Agregados recientemente") }
            full {
                LazyRow(contentPadding = PaddingValues(horizontal = 0.dp)) {
                    items(recent, key = { it.key }) { a ->
                        AlbumCard(a, vm, onClick = { onAlbum(a) }, modifier = Modifier.width(146.dp))
                    }
                }
            }
        }

        if (sorted.isNotEmpty()) {
            full {
                Column {
                    SectionTitle("Todos los álbumes (${sorted.size})")
                    Row(
                        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SortMode.entries.forEach { m ->
                            FilterChip(selected = sort == m, onClick = { vm.sort.value = m }, label = { Text(m.label) })
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                }
            }
            items(sorted, key = { it.key }) { a -> AlbumCard(a, vm, onClick = { onAlbum(a) }) }
        }
    }
}

package mx.atoledo.musica.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import mx.atoledo.musica.AppViewModel
import mx.atoledo.musica.data.FolderAlbum
import java.text.Normalizer

@Composable
fun ArtistsScreen(vm: AppViewModel, onArtist: (String) -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            Text(
                "Artistas",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 16.dp, top = 14.dp, bottom = 8.dp),
            )
        }
        items(lib.artists, key = { it.folder }) { a ->
            ListItem(
                headlineContent = { Text(a.name, fontWeight = FontWeight.SemiBold) },
                supportingContent = {
                    val n = a.albums.size
                    Text("$n ${if (n == 1) "álbum" else "álbumes"} · ${a.albums.sumOf { it.songs.size }} canciones")
                },
                leadingContent = {
                    CoverImage(vm.albumCover(a.albums.first(), 150), Modifier.size(56.dp).clip(CircleShape), 28.dp)
                },
                colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                modifier = Modifier.clickable { onArtist(a.folder) },
            )
        }
    }
}

@Composable
fun ArtistScreen(vm: AppViewModel, folder: String, onBack: () -> Unit, onAlbum: (FolderAlbum) -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val artist = lib.artists.find { it.folder == folder }
    LazyVerticalGrid(
        columns = GridCells.Adaptive(150.dp),
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
                Text(
                    artist?.name ?: folder,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 6.dp),
                )
                if (artist != null) {
                    Text(
                        "Carpeta: ${artist.folder}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    )
                    Row(Modifier.padding(6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Button(onClick = { vm.playArtist(artist, false) }) {
                            Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir")
                        }
                        OutlinedButton(onClick = { vm.playArtist(artist, true) }) {
                            Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Aleatorio")
                        }
                    }
                }
            }
        }
        if (artist != null) items(artist.albums, key = { it.key }) { a -> AlbumCard(a, vm, onClick = { onAlbum(a) }) }
    }
}

private val marks = Regex("\\p{Mn}+")
private fun norm(s: String) = marks.replace(Normalizer.normalize(s, Normalizer.Form.NFD), "").lowercase()

@Composable
fun SearchScreen(vm: AppViewModel, onAlbum: (FolderAlbum) -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val ps by vm.player.state.collectAsStateWithLifecycle()
    var q by rememberSaveable { mutableStateOf("") }
    val nq = norm(q.trim())
    val albums = remember(nq, lib.albums) {
        if (nq.isEmpty()) emptyList()
        else lib.albums.filter { norm(it.title).contains(nq) || norm(it.artist).contains(nq) || norm(it.key).contains(nq) }.take(40)
    }
    val songs = remember(nq, lib.albums) {
        if (nq.isEmpty()) emptyList()
        else lib.albums.asSequence().flatMap { it.songs }
            .filter { norm(it.displayTitle).contains(nq) || norm(it.artist).contains(nq) }
            .take(150).toList()
    }
    Column(Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            placeholder = { Text("Canciones, álbumes o artistas") },
            leadingIcon = { Icon(Icons.Rounded.Search, null) },
            trailingIcon = {
                if (q.isNotEmpty()) IconButton(onClick = { q = "" }) { Icon(Icons.Rounded.Clear, "Borrar") }
            },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        )
        LazyColumn(Modifier.fillMaxSize()) {
            if (albums.isNotEmpty()) {
                item { SectionTitle("Álbumes", Modifier.padding(start = 10.dp)) }
                item {
                    LazyRow(contentPadding = PaddingValues(horizontal = 10.dp)) {
                        items(albums, key = { it.key }) { a ->
                            AlbumCard(a, vm, onClick = { onAlbum(a) }, modifier = Modifier.width(140.dp))
                        }
                    }
                }
            }
            if (songs.isNotEmpty()) {
                item { SectionTitle("Canciones", Modifier.padding(start = 10.dp)) }
                items(songs, key = { it.id }) { s ->
                    TrackRow(
                        number = null,
                        song = s,
                        isCurrent = ps.mediaId == s.id,
                        onClick = { vm.playSong(s) },
                        onPlayNext = { vm.playNext(s) },
                        onAddQueue = { vm.addToQueue(s) },
                    )
                }
            }
            if (nq.isNotEmpty() && albums.isEmpty() && songs.isEmpty()) {
                item {
                    Text(
                        "Sin resultados para \"${q.trim()}\"",
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.fillMaxWidth().padding(32.dp),
                    )
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
fun AlbumScreen(vm: AppViewModel, key: String, onBack: () -> Unit) {
    val lib by vm.library.collectAsStateWithLifecycle()
    val ps by vm.player.state.collectAsStateWithLifecycle()
    val album = lib.albums.find { it.key == key }
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Atrás") }
        }
        if (album == null) {
            item { Text("Álbum no encontrado", Modifier.padding(24.dp)) }
            return@LazyColumn
        }
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                AlbumArt(album, vm, Modifier.size(240.dp), corner = 10.dp, size = 600)
                Spacer(Modifier.height(16.dp))
                Text(album.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                Text(album.artist, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                Text(
                    listOfNotNull(
                        album.year.takeIf { it > 0 }?.toString(),
                        "${album.songs.size} canciones",
                        formatTotal(album.durationSec),
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    "Carpeta: ${album.key}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
                Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button(onClick = { vm.play(album, 0) }) {
                        Icon(Icons.Rounded.PlayArrow, null); Spacer(Modifier.width(6.dp)); Text("Reproducir")
                    }
                    OutlinedButton(onClick = { vm.play(album, 0, shuffle = true) }) {
                        Icon(Icons.Rounded.Shuffle, null); Spacer(Modifier.width(6.dp)); Text("Aleatorio")
                    }
                }
            }
        }
        items(album.songs.size, key = { album.songs[it].id }) { i ->
            val s = album.songs[i]
            TrackRow(
                number = if (album.isMix) i + 1 else s.trackNumber.takeIf { it > 0 } ?: (i + 1),
                song = s,
                isCurrent = ps.mediaId == s.id,
                onClick = { vm.play(album, i) },
                onPlayNext = { vm.playNext(s) },
                onAddQueue = { vm.addToQueue(s) },
            )
        }
        item { Spacer(Modifier.height(24.dp)) }
    }
}

package mx.atoledo.musica.data

import kotlinx.serialization.Serializable

/** Cancion tal como la devuelve la API nativa de Navidrome (/api/song). */
@Serializable
data class Song(
    val id: String,
    val path: String = "",
    val title: String = "",
    val album: String = "",
    val artist: String = "",
    val albumArtist: String = "",
    val albumId: String = "",
    val trackNumber: Int = 0,
    val discNumber: Int = 0,
    val year: Int = 0,
    val duration: Double = 0.0,
    val hasCoverArt: Boolean = false,
    val suffix: String = "",
    val bitRate: Int = 0,
    val createdAt: String = "",
) {
    val displayTitle: String
        get() = title.ifBlank { path.substringAfterLast('/').substringBeforeLast('.') }
}

/** Un "album" = una carpeta del disco (o toda una carpeta de mixes). */
data class FolderAlbum(
    val key: String,
    val title: String,
    val artist: String,
    val year: Int,
    val isMix: Boolean,
    val topFolder: String,
    val songs: List<Song>,
    val addedAt: String,
) {
    val durationSec: Double get() = songs.sumOf { it.duration }
}

/** Carpeta de primer nivel (normalmente el artista). */
data class ArtistFolder(
    val folder: String,
    val name: String,
    val albums: List<FolderAlbum>,
)

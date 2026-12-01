package mx.atoledo.musica.data

/**
 * Agrupa canciones por carpeta en lugar de por tags:
 *  - Todo lo que este dentro de una carpeta "mix" (por defecto MIX) es UN solo album.
 *  - Lo demas: cada carpeta que contiene canciones es un album. Subcarpetas tipo
 *    "CD1", "Disc 2" se unen con su carpeta padre.
 */
object FolderGrouper {
    private val yearPrefix = Regex("""^\s*[(\[]?((?:19|20)\d{2})[)\]]?\s*[-–—.:_]\s*(.+)$""")
    private val discFolder = Regex("""^(cd|disc|disco|disk)\s*\d+\b.*$""", RegexOption.IGNORE_CASE)
    private val junkSuffix = Regex(
        """\s*(discograph(y|ie)|discografia|discografía)\b.*$|\s*@\s*\d+\s*kbps.*$""",
        RegexOption.IGNORE_CASE,
    )
    private val unknown = setOf("", "[unknown artist]", "[unknown album]", "various artists")
    const val ROOT_KEY = "."

    fun cleanFolderName(name: String): String =
        name.replace(junkSuffix, "").trim().ifEmpty { name.trim() }

    /** "2007 -  Favourite Worst Nightmare" -> (2007, "Favourite Worst Nightmare") */
    fun splitYear(name: String): Pair<Int?, String> =
        yearPrefix.matchEntire(name)?.let { it.groupValues[1].toInt() to it.groupValues[2].trim() }
            ?: (null to name.trim())

    fun group(songs: List<Song>, mixFolders: Set<String>): List<FolderAlbum> {
        val mixLower = mixFolders.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toSet()
        val buckets = LinkedHashMap<String, MutableList<Song>>()
        val mixKeys = HashSet<String>()
        for (s in songs) {
            val dirs = s.path.split('/').dropLast(1)
            val top = dirs.firstOrNull() ?: ""
            val key: String
            if (top.isNotEmpty() && top.lowercase() in mixLower) {
                key = top
                mixKeys += key
            } else {
                var d = dirs
                if (d.size > 1 && discFolder.matches(d.last())) d = d.dropLast(1)
                key = d.joinToString("/").ifEmpty { ROOT_KEY }
            }
            buckets.getOrPut(key) { mutableListOf() } += s
        }
        return buckets.map { (key, list) -> build(key, list, key in mixKeys) }
    }

    private fun build(key: String, list: List<Song>, mix: Boolean): FolderAlbum {
        val segs = if (key == ROOT_KEY) emptyList() else key.split('/')
        val top = segs.firstOrNull() ?: ""
        val addedAt = list.maxOf { it.createdAt }
        if (mix) {
            return FolderAlbum(
                key = key,
                title = if (top.equals("mix", ignoreCase = true)) "Mix" else cleanFolderName(top),
                artist = "Varios artistas",
                year = 0,
                isMix = true,
                topFolder = top,
                songs = list.sortedBy { it.path.lowercase() },
                addedAt = addedAt,
            )
        }
        val songs = list.sortedWith(compareBy({ it.discNumber }, { it.trackNumber }, { it.path.lowercase() }))
        val leaf = segs.lastOrNull() ?: "Sin carpeta"
        var (year, title) = splitYear(leaf)
        if (segs.size >= 3 && year == null) {
            // p. ej. "Singles/2002 - By The Way (Single)/Europe CD" -> "By The Way (Single) (Europe CD)"
            val (parentYear, parentTitle) = splitYear(segs[segs.size - 2])
            if (parentYear != null) {
                title = "$parentTitle ($title)"
                year = parentYear
            }
        }
        if (segs.size == 1) title = cleanFolderName(title)
        val tagYear = mostCommon(songs.map { it.year }.filter { it > 0 }) ?: 0
        val artist = mostCommonName(songs.map { it.albumArtist })
            ?: mostCommonName(songs.map { it.artist })
            ?: cleanFolderName(top)
        return FolderAlbum(key, title, artist, year ?: tagYear, false, top, songs, addedAt)
    }

    private fun <T> mostCommon(v: List<T>): T? =
        v.groupingBy { it }.eachCount().maxByOrNull { it.value }?.key

    private fun mostCommonName(v: List<String>): String? =
        mostCommon(v.filter { it.trim().lowercase() !in unknown })

    fun artists(albums: List<FolderAlbum>): List<ArtistFolder> =
        albums.filter { !it.isMix }
            .groupBy { it.topFolder }
            .map { (folder, al) ->
                ArtistFolder(
                    folder = folder,
                    name = cleanFolderName(folder).ifEmpty { "Sin carpeta" },
                    albums = al.sortedWith(compareBy({ it.year == 0 }, { it.year }, { it.title.lowercase() })),
                )
            }
            .sortedBy { it.name.lowercase().removePrefix("the ") }
}

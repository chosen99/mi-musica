package mx.atoledo.musica.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderGrouperTest {
    private var n = 0
    private fun song(path: String, album: String = "x", albumArtist: String = "", track: Int = 0, year: Int = 0) =
        Song(id = "s${n++}", path = path, album = album, albumArtist = albumArtist, artist = albumArtist, trackNumber = track, year = year)

    @Test
    fun mixFolderBecomesOneAlbumOrderedByFilename() {
        val songs = listOf(
            song("MIX/02 - When a Man Loves a Woman.m4a", album = "In My Own Time", albumArtist = "Karen Dalton", track = 7),
            song("MIX/01- Old Time Rock and Roll .m4a", album = "Rockin' N Rollin'", albumArtist = "Status Quo", track = 3),
            song("MIX/03 - I Feel Good.m4a", album = "[Unknown Album]"),
            song("Disturbed/2000 - The Sickness/01 Voices.mp3", album = "The Sickness", albumArtist = "Disturbed", track = 1),
        )
        val albums = FolderGrouper.group(songs, setOf("MIX"))
        assertEquals(2, albums.size)
        val mix = albums.first { it.isMix }
        assertEquals("Mix", mix.title)
        assertEquals("Varios artistas", mix.artist)
        assertEquals(3, mix.songs.size)
        assertTrue(mix.songs[0].path.startsWith("MIX/01"))
        assertTrue(mix.songs[2].path.startsWith("MIX/03"))
    }

    @Test
    fun yearPrefixIsSplitFromFolderName() {
        val albums = FolderGrouper.group(
            listOf(
                song("Arctic Monkeys/2007 -  Favourite Worst Nightmare/02.mp3", albumArtist = "Arctic Monkeys", track = 2),
                song("Arctic Monkeys/2007 -  Favourite Worst Nightmare/01.mp3", albumArtist = "Arctic Monkeys", track = 1),
            ),
            setOf("MIX"),
        )
        val a = albums.single()
        assertEquals("Favourite Worst Nightmare", a.title)
        assertEquals(2007, a.year)
        assertEquals("Arctic Monkeys", a.artist)
        assertEquals(1, a.songs.first().trackNumber)
    }

    @Test
    fun discSubfoldersAreMergedAndVariantsNamed() {
        val albums = FolderGrouper.group(
            listOf(
                song("Led Zeppelin Discography @ 320Kbps/1976 - The Song Remains/CD1/01.mp3"),
                song("Led Zeppelin Discography @ 320Kbps/1976 - The Song Remains/CD2/01.mp3"),
                song("Red Hot Chili Peppers/Singles/2002 - By The Way (Single)/Europe CD/01.mp3"),
                song("Red Hot Chili Peppers/Singles/2002 - By The Way (Single)/UK CDM/01.mp3"),
            ),
            setOf("MIX"),
        )
        assertEquals(3, albums.size)
        val zep = albums.first { it.topFolder.startsWith("Led") }
        assertEquals("The Song Remains", zep.title)
        assertEquals(2, zep.songs.size)
        assertTrue(albums.any { it.title == "By The Way (Single) (Europe CD)" && it.year == 2002 })
        val artists = FolderGrouper.artists(albums)
        assertEquals("Led Zeppelin", artists.first { it.folder.startsWith("Led") }.name)
    }

    @Test
    fun mixFolderNameIsCaseInsensitiveAndConfigurable() {
        val albums = FolderGrouper.group(
            listOf(song("mix/a.mp3"), song("Fiesta/b.mp3"), song("Fiesta/sub/c.mp3")),
            setOf("MIX", "fiesta"),
        )
        assertEquals(2, albums.size)
        assertTrue(albums.all { it.isMix })
        assertEquals(2, albums.first { it.key == "Fiesta" }.songs.size)
    }
}

package com.yoink.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CsvListTest {

    @Test
    fun blazifyExport() {
        // Tal cual lo escribe Blazify: encabezado, CRLF y comillas solo cuando hacen falta
        val csv = "Title,Artist,Duration,Link\r\n" +
            "Bohemian Rhapsody,Queen,5:55,https://music.youtube.com/watch?v=fJ9rUzIMcZQ\r\n" +
            "\"Hello, Goodbye\",The Beatles,3:28,https://music.youtube.com/watch?v=rblYSKz_VnI\r\n" +
            "Mi canción,Yo,3:00,/home/juan/Música/mi canción.mp3\r\n"
        val parsed = CsvList.parse(csv)

        assertEquals(2, parsed.songs.size)
        assertEquals("Queen - Bohemian Rhapsody", parsed.songs[0].label)
        assertEquals("https://www.youtube.com/watch?v=fJ9rUzIMcZQ", parsed.songs[0].source)
        assertEquals("The Beatles - Hello, Goodbye", parsed.songs[1].label)
        assertEquals(listOf("Yo - Mi canción"), parsed.skipped)
    }

    @Test
    fun rowWithoutLinkIsSearchedByName() {
        val song = CsvList.parse("Title,Artist\nDespacito,Luis Fonsi\n").songs.single()
        assertNull(song.link)
        assertEquals("ytsearch1:Luis Fonsi - Despacito", song.source)
    }

    @Test
    fun spotifyExportIsSearchedByName() {
        // Exportadores de Spotify: enlaces spotify: que yt-dlp no puede bajar
        val csv = "Track URI,Track Name,Artist Name(s)\nspotify:track:4uLU6hMCjMI75M1A2tKUQC,Never Gonna Give You Up,Rick Astley\n"
        val parsed = CsvList.parse(csv)
        assertEquals("ytsearch1:Rick Astley - Never Gonna Give You Up", parsed.songs.single().source)
        assertEquals(0, parsed.skipped.size)
    }

    @Test
    fun spanishExcelWithSemicolons() {
        val csv = "\uFEFFTítulo;Artista;Enlace\r\nLa Bamba;Ritchie Valens;https://youtu.be/Jp6j5HJ-Cok\r\n"
        val song = CsvList.parse(csv).songs.single()
        assertEquals("Ritchie Valens - La Bamba", song.label)
        assertEquals("https://www.youtube.com/watch?v=Jp6j5HJ-Cok", song.source)
    }

    @Test
    fun windowsPathIsSkipped() {
        val parsed = CsvList.parse("Title,Artist,Link\nTema,Grupo,C:\\Music\\tema.mp3\n")
        assertEquals(0, parsed.songs.size)
        assertEquals(listOf("Grupo - Tema"), parsed.skipped)
    }
}

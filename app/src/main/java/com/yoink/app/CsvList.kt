package com.yoink.app

/**
 * Listas de canciones en CSV, como las que exporta Blazify
 * (`Title,Artist,Duration,Link`) o cualquier hoja de cálculo.
 *
 * Las columnas se buscan por su encabezado (en inglés o en español). Si una fila
 * no trae enlace, se busca en YouTube por "Artista - Título".
 */
object CsvList {

    class Song(val title: String, val artist: String, val link: String?) {
        /** "Artista - Título", o lo que haya. */
        val label: String
            get() = listOf(artist, title).filter { it.isNotBlank() }.joinToString(" - ")

        /** Lo que se le pasa a yt-dlp: el enlace, o una búsqueda en YouTube. */
        val source: String
            get() = link ?: "ytsearch1:$label"
    }

    /** Canciones de la lista y las que no se pueden bajar (archivos del ordenador, filas vacías…). */
    class Parsed(val songs: List<Song>, val skipped: List<String>)

    private val TITLE = setOf("title", "titulo", "título", "track name", "track", "song", "cancion", "canción", "name", "nombre")
    private val ARTIST = setOf("artist", "artists", "artist name", "artist name(s)", "artista", "artistas", "intérprete", "interprete")
    private val LINK = setOf("link", "url", "uri", "enlace", "video id", "id")

    private val YOUTUBE_ID = Regex(
        "(?:youtube\\.com/(?:watch\\?(?:.*&)?v=|shorts/|embed/|live/)|youtu\\.be/)([A-Za-z0-9_-]{11})"
    )
    private val BARE_ID = Regex("[A-Za-z0-9_-]{11}")

    fun parse(text: String): Parsed {
        val rows = rows(text.removePrefix("﻿")).filter { row -> row.any { it.isNotBlank() } }
        if (rows.isEmpty()) return Parsed(emptyList(), emptyList())

        val head = rows.first().map { it.trim().lowercase() }
        fun column(names: Set<String>) = head.indexOfFirst { it in names }.takeIf { it >= 0 }
        val title = column(TITLE)
        val artist = column(ARTIST)
        val link = column(LINK)
        val hasHeader = title != null || artist != null || link != null
        val body = if (hasHeader) rows.drop(1) else rows

        val songs = mutableListOf<Song>()
        val skipped = mutableListOf<String>()
        for (row in body) {
            fun at(i: Int?) = i?.let { row.getOrNull(it) }?.trim().orEmpty()
            // Sin encabezado: primera columna = título, y el enlace se busca en cualquier celda
            val t = if (hasHeader) at(title) else at(0)
            val a = at(artist)
            val rawLink = if (link != null) at(link) else row.firstOrNull { "://" in it }?.trim().orEmpty()
            val song = Song(t, a, linkFrom(rawLink, isIdColumn = link != null))

            when {
                song.link != null -> songs += song
                isLocalFile(rawLink) ->
                    skipped += song.label.ifBlank { rawLink }   // archivo del ordenador: no se puede bajar
                song.label.isNotBlank() -> songs += song        // sin enlace útil: se busca por nombre
            }
        }
        return Parsed(songs, skipped)
    }

    /** Enlace descargable, o null si no hay (o es un archivo local). */
    private fun linkFrom(raw: String, isIdColumn: Boolean): String? {
        if (raw.isEmpty()) return null
        YOUTUBE_ID.find(raw)?.let { return "https://www.youtube.com/watch?v=${it.groupValues[1]}" }
        if (isIdColumn && BARE_ID.matches(raw)) return "https://www.youtube.com/watch?v=$raw"
        if (raw.startsWith("http://") || raw.startsWith("https://")) return raw   // otras webs que yt-dlp entiende
        return null
    }

    /** Rutas como "/home/…/canción.mp3", "C:\\Música\\…" o "file:///…". */
    private fun isLocalFile(raw: String) =
        raw.startsWith("/") || raw.startsWith("file:") || Regex("^[A-Za-z]:[\\\\/]").containsMatchIn(raw)

    /** Filas y celdas, con comillas ("Hello, Goodbye") y separador ',' o ';' (Excel en español). */
    private fun rows(text: String): List<List<String>> {
        val firstLine = text.lineSequence().firstOrNull().orEmpty()
        val sep = if (firstLine.count { it == ';' } > firstLine.count { it == ',' }) ';' else ','
        val rows = mutableListOf<List<String>>()
        var row = mutableListOf<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                quoted && c == '"' && text.getOrNull(i + 1) == '"' -> { cell.append('"'); i++ }
                c == '"' -> quoted = !quoted
                !quoted && c == sep -> { row += cell.toString(); cell.clear() }
                !quoted && (c == '\n' || c == '\r') -> {
                    if (c == '\r' && text.getOrNull(i + 1) == '\n') i++
                    row += cell.toString(); cell.clear()
                    rows += row; row = mutableListOf()
                }
                else -> cell.append(c)
            }
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) { row += cell.toString(); rows += row }
        return rows
    }
}

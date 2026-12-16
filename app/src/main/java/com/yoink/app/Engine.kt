package com.yoink.app

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.media.MediaMetadataRetriever
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

/**
 * Todo lo que hace trabajo de verdad: yt-dlp para enlaces y ffmpeg para vídeos locales.
 * Las funciones son bloqueantes: llamarlas desde un hilo de fondo.
 */
object Engine {

    private const val PROCESS_ID = "descarga"
    private const val OUTPUT_FOLDER = "Yoink"

    @Volatile private var ffmpegProcess: Process? = null
    @Volatile private var cancelRequested = false

    /**
     * Lo que queda en la carpeta temporal tras descargar o extraer, a falta de guardarlo.
     * [failure] != null si algunos vídeos de una lista fallaron.
     */
    class Result(val work: File, val files: List<File>, val failure: Exception?)

    /** Archivos guardados y dónde (texto para mostrar). */
    class Saved(val names: List<String>, val where: String)

    /** Algunos vídeos se bajaron y otros no. */
    class PartialException(val saved: Saved, cause: Exception) :
        Exception(cause.message, cause)

    /** Descomprime Python, yt-dlp y ffmpeg la primera vez (tarda unos segundos). */
    fun init(context: Context) {
        // Restos de descargas que no llegaron a guardarse (app cerrada a medias)
        context.cacheDir.listFiles { f -> f.name.startsWith("trabajo_") }?.forEach { it.deleteRecursively() }
        YoutubeDL.getInstance().init(context)
        FFmpeg.getInstance().init(context)
    }

    /** YouTube cambia a menudo: mantener yt-dlp al día evita muchos fallos. */
    fun updateYtDlp(context: Context) {
        YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
    }

    /**
     * Descarga un enlace (o una lista de reproducción) con yt-dlp a una carpeta temporal.
     * Si [audioOnly], extrae el audio a MP3. Después hay que llamar a [save] o [discard].
     */
    fun downloadUrl(
        context: Context,
        url: String,
        audioOnly: Boolean,
        onProgress: (fraction: Float?, line: String) -> Unit,
    ): Result {
        cancelRequested = false
        val work = newWorkDir(context)
        try {
            // Listas de reproducción: subcarpeta con el nombre de la lista y vídeos numerados
            val request = newRequest(
                context,
                url,
                "${work.absolutePath}/%(playlist_title&{}/|)s%(playlist_index&{} - |)s%(title).150B.%(ext)s",
                audioOnly,
            ).apply { addOption("--ignore-errors") }   // un vídeo privado o borrado no para la lista
            val itemRegex = Regex("""Downloading item (\d+) of (\d+)""")
            var item = ""
            var failure: Exception? = null
            try {
                YoutubeDL.getInstance().execute(request, PROCESS_ID) { progress, _, line ->
                    itemRegex.find(line)?.let { item = "Vídeo ${it.groupValues[1]} de ${it.groupValues[2]} · " }
                    onProgress(if (progress > 0f) progress / 100f else null, item + line)
                }
            } catch (e: YoutubeDL.CanceledException) {
                throw e
            } catch (e: Exception) {
                failure = e   // con --ignore-errors puede fallar solo algún vídeo: guardamos el resto
            }
            val files = finishedFiles(work)
            if (files.isEmpty()) throw failure ?: IllegalStateException("yt-dlp no generó ningún archivo")
            return Result(work, files, failure)
        } catch (e: Exception) {
            work.deleteRecursively()
            throw e
        }
    }

    /**
     * Descarga una lista CSV (de Blazify u otra app) canción a canción, en la subcarpeta [listName],
     * numeradas en el orden de la lista. Las que fallan no paran el resto.
     * Después hay que llamar a [save] o [discard].
     */
    fun downloadList(
        context: Context,
        listName: String,
        list: CsvList.Parsed,
        audioOnly: Boolean,
        onProgress: (fraction: Float?, line: String) -> Unit,
    ): Result {
        cancelRequested = false
        val work = newWorkDir(context)
        try {
            val dir = File(work, cleanName(listName, "Lista")).apply { mkdirs() }
            val digits = maxOf(2, list.songs.size.toString().length)
            val failed = mutableListOf<String>()
            list.songs.forEachIndexed { i, song ->
                if (cancelRequested) throw YoutubeDL.CanceledException()
                val number = (i + 1).toString().padStart(digits, '0')
                // Nombre "01 - Artista - Título" (el % es especial en las plantillas de yt-dlp)
                val name = cleanName(song.label, "").replace("%", "%%").take(150).ifBlank { "%(title).150B" }
                val request = newRequest(context, song.source, "${dir.absolutePath}/$number - $name.%(ext)s", audioOnly)
                val prefix = "Canción ${i + 1} de ${list.songs.size} · ${song.label}"
                onProgress(null, prefix)
                try {
                    YoutubeDL.getInstance().execute(request, PROCESS_ID) { progress, _, _ ->
                        onProgress(if (progress > 0f) progress / 100f else null, prefix)
                    }
                } catch (e: YoutubeDL.CanceledException) {
                    throw e
                } catch (e: Exception) {
                    if (cancelRequested) throw YoutubeDL.CanceledException()
                    failed += song.label
                }
            }
            val files = finishedFiles(work)
            val problems = buildList {
                if (failed.isNotEmpty())
                    add("No se pudieron bajar ${failed.size}:\n" + shortList(failed))
                if (list.skipped.isNotEmpty())
                    add("Saltadas por ser archivos del ordenador (${list.skipped.size}):\n" + shortList(list.skipped))
            }.joinToString("\n\n")
            if (files.isEmpty()) error(problems.ifEmpty { "No se pudo bajar ninguna canción" })
            return Result(work, files, problems.takeIf { it.isNotEmpty() }?.let(::Exception))
        } catch (e: Exception) {
            work.deleteRecursively()
            throw e
        }
    }

    private fun shortList(items: List<String>) =
        items.take(8).joinToString("\n") { "· $it" } + if (items.size > 8) "\n· …y ${items.size - 8} más" else ""

    /** Petición a yt-dlp con el formato de vídeo (MP4) o de audio (MP3). */
    private fun newRequest(context: Context, source: String, template: String, audioOnly: Boolean) =
        YoutubeDLRequest(source).apply {
            addOption("-o", template)
            addOption("--no-mtime")
            // Sesión iniciada (Ajustes → Cookies): evita el "Sign in to confirm you're not a bot"
            Cookies.file(context).takeIf { it.exists() }?.let { addOption("--cookies", it.absolutePath) }
            if (audioOnly) {
                addOption("-x")
                addOption("--audio-format", "mp3")
                addOption("--audio-quality", "0")
                addOption("--embed-metadata")
            } else {
                // MP4 con H.264: se reproduce en cualquier móvil
                addOption("-f", "bv*+ba/b")
                addOption("-S", "vcodec:h264,res,acodec:m4a")
                addOption("--merge-output-format", "mp4")
            }
        }

    private fun finishedFiles(work: File) = work.walkTopDown()
        .filter { it.isFile && !it.name.endsWith(".part") && !it.name.endsWith(".ytdl") }
        .toList()

    /** Extrae el audio de un vídeo del móvil a MP3 con ffmpeg. Después: [save] o [discard]. */
    fun extractAudio(
        context: Context,
        video: Uri,
        onProgress: (fraction: Float?, line: String) -> Unit,
    ): Result {
        val work = newWorkDir(context)
        try {
            val originalName = displayName(context, video) ?: "audio"
            val baseName = originalName.substringBeforeLast('.').ifBlank { "audio" }

            onProgress(null, "Copiando el vídeo…")
            val input = File(work, "entrada")
            context.contentResolver.openInputStream(video)!!.use { src ->
                input.outputStream().use { src.copyTo(it) }
            }
            val durationUs = durationMs(input)?.times(1000)

            val output = File(work, "$baseName.mp3")
            val ffmpeg = File(context.applicationInfo.nativeLibraryDir, "libffmpeg.so")
            val packages = File(context.noBackupFilesDir, "youtubedl-android/packages")
            val process = ProcessBuilder(
                ffmpeg.absolutePath,
                "-hide_banner", "-nostats", "-y",
                "-i", input.absolutePath,
                "-vn", "-map", "0:a:0",
                "-c:a", "libmp3lame", "-q:a", "2",
                "-progress", "pipe:1",
                output.absolutePath,
            ).apply {
                environment()["LD_LIBRARY_PATH"] =
                    "${packages.absolutePath}/ffmpeg/usr/lib:${packages.absolutePath}/python/usr/lib"
                redirectErrorStream(true)
                directory(work)
            }.start()
            ffmpegProcess = process

            onProgress(null, "Extrayendo audio…")
            val log = ArrayDeque<String>()
            process.inputStream.bufferedReader().forEachLine { line ->
                if (line.startsWith("out_time_us=") && durationUs != null && durationUs > 0) {
                    line.substringAfter('=').toLongOrNull()?.let { done ->
                        onProgress((done.toFloat() / durationUs).coerceIn(0f, 1f), "Extrayendo audio…")
                    }
                } else if ('=' !in line) {
                    log.addLast(line)
                    if (log.size > 8) log.removeFirst()
                }
            }
            val code = process.waitFor()
            ffmpegProcess = null
            if (code != 0 || !output.exists()) {
                val hint = if (log.any { "matches no streams" in it }) "El vídeo no tiene audio."
                else log.joinToString("\n")
                error("ffmpeg falló ($code). $hint")
            }
            input.delete()
            return Result(work, listOf(output), null)
        } catch (e: Exception) {
            work.deleteRecursively()
            throw e
        } finally {
            ffmpegProcess = null
        }
    }

    /**
     * Copia los archivos a la carpeta de Ajustes ([folder]; null = Descargas/Yoink),
     * las listas en su subcarpeta, y borra los temporales.
     * [newName] (sin extensión) renombra el archivo cuando solo hay uno.
     * Si la carpeta elegida ya no sirve (p. ej. se quitó la tarjeta SD), guarda en Descargas/Yoink.
     * Lanza [PartialException] si parte de la lista falló.
     */
    fun save(context: Context, result: Result, folder: Uri?, newName: String? = null): Saved {
        try {
            val target = folder?.takeIf { Folder.isUsable(context, it) }
            val where = when {
                target != null -> Folder.label(context, target)
                folder != null -> "${Folder.DEFAULT_LABEL} (no se pudo usar ${Folder.label(context, folder)})"
                else -> Folder.DEFAULT_LABEL
            }
            val names = result.files.map { file ->
                val name = if (newName != null && result.files.size == 1)
                    cleanName(newName, file.nameWithoutExtension) + "." + file.extension
                else file.name
                val subfolder = file.parentFile!!.relativeTo(result.work).path
                if (target != null) saveToTree(context, target, file, name, subfolder)
                else saveToDownloads(context, file, name, subfolder)
            }
            val saved = Saved(names, where)
            result.failure?.let { throw PartialException(saved, it) }
            return saved
        } finally {
            discard(result)
        }
    }

    fun discard(result: Result) {
        result.work.deleteRecursively()
    }

    /** Quita caracteres no válidos en nombres de archivo. */
    private fun cleanName(name: String, fallback: String) =
        name.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), "_").trim().trimEnd('.').ifBlank { fallback }

    /** Para la descarga o la extracción en curso. */
    fun cancel() {
        cancelRequested = true
        YoutubeDL.getInstance().destroyProcessById(PROCESS_ID)
        ffmpegProcess?.destroy()
    }

    // ---------------------------------------------------------------------------------

    private fun newWorkDir(context: Context) =
        File(context.cacheDir, "trabajo_${System.currentTimeMillis()}").apply { mkdirs() }

    private fun mimeOf(file: File) =
        MimeTypeMap.getSingleton().getMimeTypeFromExtension(file.extension.lowercase())
            ?: "application/octet-stream"

    /** Copia el archivo a una carpeta elegida por el usuario (memoria interna o tarjeta SD). */
    private fun saveToTree(context: Context, tree: Uri, file: File, name: String, subfolder: String): String {
        var dir = DocumentFile.fromTreeUri(context, tree) ?: error("No se puede abrir la carpeta")
        for (part in subfolder.split('/').filter { it.isNotEmpty() }) {
            dir = dir.findFile(part)?.takeIf { it.isDirectory }
                ?: dir.createDirectory(part)
                ?: error("No se pudo crear la carpeta $part")
        }
        val doc = dir.createFile(mimeOf(file), name) ?: error("No se pudo crear $name")
        try {
            context.contentResolver.openOutputStream(doc.uri)!!.use { out ->
                file.inputStream().use { it.copyTo(out) }
            }
        } catch (e: Exception) {
            doc.delete()
            throw e
        }
        val finalName = doc.name ?: name   // si ya existía, Android lo renombra a "nombre (1)"
        return if (subfolder.isEmpty()) finalName else "$subfolder/$finalName"
    }

    /** Copia el archivo a Descargas/Yoink (visible en la app Archivos). */
    private fun saveToDownloads(context: Context, file: File, name: String, subfolder: String): String {
        val mime = mimeOf(file)
        val resolver = context.contentResolver
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, mime)
            put(MediaStore.MediaColumns.RELATIVE_PATH, listOf(Environment.DIRECTORY_DOWNLOADS, OUTPUT_FOLDER, subfolder).filter { it.isNotEmpty() }.joinToString("/"))
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: error("No se pudo crear el archivo en Descargas")
        try {
            resolver.openOutputStream(uri)!!.use { out -> file.inputStream().use { it.copyTo(out) } }
            resolver.update(uri, ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) }, null, null)
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
        // Android puede añadir " (1)" si ya existe uno igual: devolvemos el nombre real
        val finalName = resolver.query(uri, arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null } ?: name
        return if (subfolder.isEmpty()) finalName else "$subfolder/$finalName"
    }

    fun displayName(context: Context, uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }

    private fun durationMs(file: File): Long? = runCatching {
        MediaMetadataRetriever().run {
            try {
                setDataSource(file.absolutePath)
                extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull()
            } finally {
                release()
            }
        }
    }.getOrNull()
}

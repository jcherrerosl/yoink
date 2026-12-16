package com.yoink.app

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Status {
    data object Idle : Status
    data class Working(val progress: Float?, val text: String) : Status
    /** Un solo archivo listo: el usuario elige el nombre antes de guardar. */
    data class AskName(val name: String, val extension: String) : Status
    data class Done(val files: List<String>, val where: String) : Status
    data class Error(val message: String, val saved: Engine.Saved? = null) : Status
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    /** null = preparando; true = listo; false = falló la preparación */
    private val _ready = MutableStateFlow<Boolean?>(null)
    val ready = _ready.asStateFlow()

    private val _status = MutableStateFlow<Status>(Status.Idle)
    val status = _status.asStateFlow()

    /** Carpeta de descargas de Ajustes (null = Descargas/Yoink). */
    private val _folder = MutableStateFlow(Folder.get(app))
    val folder = _folder.asStateFlow()

    fun folderLabel(uri: Uri?) = Folder.label(getApplication(), uri)
    fun isFolderUsable(uri: Uri) = Folder.isUsable(getApplication(), uri)

    /** Cambia la carpeta (null = volver a la predeterminada). */
    fun setFolder(uri: Uri?) {
        runCatching { Folder.set(getApplication(), uri) }
            .onSuccess { _folder.value = uri }
    }

    /** Cookies guardadas para yt-dlp (0 = ninguna). */
    private val _cookies = MutableStateFlow(Cookies.count(app))
    val cookies = _cookies.asStateFlow()

    /** Importa un cookies.txt; devuelve el mensaje para mostrar. */
    fun importCookies(file: Uri): Pair<Boolean, String> = cookieAction { Cookies.import(getApplication(), file) }

    /** Guarda las cookies tras iniciar sesión en la pantalla de login. */
    fun saveLoginCookies(): Pair<Boolean, String> = cookieAction { Cookies.saveFromLogin(getApplication()) }

    fun deleteCookies() {
        Cookies.delete(getApplication())
        _cookies.value = 0
    }

    /** (bien, mensaje para mostrar) */
    private fun cookieAction(block: () -> Int): Pair<Boolean, String> = try {
        _cookies.value = block()
        true to "Listo: ${_cookies.value} cookies guardadas 🍪"
    } catch (e: Exception) {
        false to (e.message ?: e.toString())
    }

    /** Enlace recibido con "Compartir" desde otra app. */
    val sharedUrl = MutableStateFlow("")

    @Volatile private var cancelled = false

    /** Archivo descargado esperando a que el usuario confirme el nombre. */
    private var pending: Engine.Result? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _ready.value = runCatching { Engine.init(app) }.isSuccess
            if (_ready.value == true) runCatching { Engine.updateYtDlp(app) }
        }
    }

    /** Ocupado = descargando o esperando el nombre. */
    val isWorking get() = _status.value.let { it is Status.Working || it is Status.AskName }

    fun downloadUrl(url: String, audioOnly: Boolean) = start {
        Engine.downloadUrl(getApplication(), url.trim(), audioOnly, ::report)
    }

    /** Lista CSV (de Blazify u otra app): baja todas sus canciones como vídeo o como audio. */
    fun downloadCsv(file: Uri, audioOnly: Boolean) = start {
        val app = getApplication<Application>()
        val text = app.contentResolver.openInputStream(file)!!.use { it.readBytes().decodeToString() }
        val list = CsvList.parse(text)
        if (list.songs.isEmpty()) error(
            if (list.skipped.isNotEmpty()) "Las canciones de esta lista son archivos del ordenador, no se pueden bajar."
            else "No he encontrado canciones en este CSV."
        )
        val name = Engine.displayName(app, file)?.substringBeforeLast('.') ?: "Lista"
        Engine.downloadList(app, name, list, audioOnly, ::report)
    }

    fun extractAudio(video: Uri) = start {
        Engine.extractAudio(getApplication(), video, ::report)
    }

    /** El usuario aceptó (o cambió) el nombre en el diálogo. */
    fun saveAs(name: String) {
        val result = pending ?: return
        pending = null
        _status.value = Status.Working(null, "Guardando…")
        viewModelScope.launch { _status.value = saveResult { Engine.save(getApplication(), result, _folder.value, name) } }
    }

    /** El usuario descartó el archivo en el diálogo. */
    fun discardPending() {
        pending?.let(Engine::discard)
        pending = null
        _status.value = Status.Idle
    }

    fun cancel() {
        cancelled = true
        Engine.cancel()
    }

    /** Vuelve a reposo si no hay nada en marcha (al cambiar de pantalla). */
    fun clearStatus() {
        if (!isWorking) _status.value = Status.Idle
    }

    private fun report(progress: Float?, line: String) {
        _status.value = Status.Working(progress, line)
    }

    private fun start(block: () -> Engine.Result) {
        if (isWorking) return
        cancelled = false
        _status.value = Status.Working(null, "Empezando…")
        viewModelScope.launch {
            val result = try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                _status.value = if (cancelled) Status.Idle else Status.Error(shortMessage(e))
                return@launch
            }
            val single = result.files.singleOrNull()
            if (single != null) {
                pending = result
                _status.value = Status.AskName(single.nameWithoutExtension, single.extension)
            } else {
                // Lista de reproducción: se guarda todo con sus nombres
                _status.value = Status.Working(null, "Guardando ${result.files.size} archivos…")
                _status.value = saveResult { Engine.save(getApplication(), result, _folder.value) }
            }
        }
    }

    private suspend fun saveResult(save: () -> Engine.Saved): Status = try {
        withContext(Dispatchers.IO) { save() }.let { Status.Done(it.names, it.where) }
    } catch (e: Engine.PartialException) {
        Status.Error(shortMessage(e), e.saved)
    } catch (e: Exception) {
        Status.Error(shortMessage(e))
    }

    private fun shortMessage(e: Exception): String {
        val text = e.message?.lines()?.takeLast(24)?.joinToString("\n") ?: e.toString()
        // YouTube pide iniciar sesión ("Sign in to confirm you're not a bot", "use --cookies…")
        val needsLogin = listOf("confirm you", "--cookies", "Sign in to", "login required", "cookies-from-browser")
            .any { text.contains(it, ignoreCase = true) }
        if (!needsLogin) return text
        val hint = if (_cookies.value > 0)
            "🍪 YouTube pide iniciar sesión y las cookies guardadas no han valido (puede que hayan caducado). " +
                "Ve a Ajustes → Cookies y vuelve a iniciar sesión."
        else
            "🍪 YouTube pide iniciar sesión para comprobar que no eres un robot. " +
                "Ve a Ajustes → Cookies, inicia sesión (o importa un cookies.txt) y vuelve a intentarlo."
        return "$hint\n\n$text"
    }

    override fun onCleared() {
        pending?.let(Engine::discard)
    }
}

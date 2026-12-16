package com.yoink.app

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.compose.material.icons.filled.Cookie
import androidx.compose.ui.viewinterop.AndroidView

private enum class Screen(val title: String) {
    Home("Yoink"),
    Video("Descargar vídeo"),
    AudioMenu("Descargar audio"),
    AudioLink("Audio desde enlace"),
    AudioLocal("Audio de un vídeo del móvil"),
    Settings("Ajustes"),
    Login("Iniciar sesión en YouTube"),
}

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleShare(intent)
        setContent { AppTheme { AppContent(vm) } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShare(intent)
    }

    private fun handleShare(intent: Intent?) {
        if (intent?.action != Intent.ACTION_SEND) return
        val text = intent.getStringExtra(Intent.EXTRA_TEXT) ?: return
        Regex("https?://\\S+").find(text)?.let { vm.sharedUrl.value = it.value }
    }
}

@Composable
private fun AppTheme(content: @Composable () -> Unit) {
    // Rosa cerdito con toques menta, como el icono
    val colors = if (isSystemInDarkTheme()) darkColorScheme(
        primary = Color(0xFFF7A8C4),
        onPrimary = Color(0xFF4A1028),
        secondaryContainer = Color(0xFF5C2A3D),
        onSecondaryContainer = Color(0xFFFFD9E4),
        tertiary = Color(0xFF9EE3CB),
    ) else lightColorScheme(
        primary = Color(0xFFC2416F),
        onPrimary = Color.White,
        secondaryContainer = Color(0xFFFFD9E4),
        onSecondaryContainer = Color(0xFF5C1A35),
        tertiary = Color(0xFF2E7D66),
        background = Color(0xFFFFF8F9),
        surface = Color(0xFFFFF8F9),
    )
    MaterialTheme(colorScheme = colors, content = content)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AppContent(vm: MainViewModel) {
    var screen by rememberSaveable { mutableStateOf(Screen.Home) }
    val ready by vm.ready.collectAsState()
    val sharedUrl by vm.sharedUrl.collectAsState()

    fun go(to: Screen) {
        vm.clearStatus()
        screen = to
    }

    val parent = when (screen) {
        Screen.Home -> null
        Screen.Video, Screen.AudioMenu, Screen.Settings -> Screen.Home
        Screen.AudioLink, Screen.AudioLocal -> Screen.AudioMenu
        Screen.Login -> Screen.Settings
    }
    BackHandler(enabled = parent != null) { parent?.let(::go) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(screen.title) },
                navigationIcon = {
                    if (parent != null) IconButton(onClick = { go(parent) }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Atrás")
                    }
                },
                actions = {
                    if (screen == Screen.Home) IconButton(onClick = { go(Screen.Settings) }) {
                        Icon(Icons.Filled.Settings, contentDescription = "Ajustes")
                    }
                },
            )
        },
    ) { padding ->
        if (screen == Screen.Login) {
            LoginScreen(vm, Modifier.padding(padding)) { go(Screen.Settings) }
            return@Scaffold
        }
        Column(
            Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (ready) {
                null -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Text("Preparando yt-dlp y ffmpeg (solo tarda la primera vez)…")
                }
                false -> Text(
                    "No se pudieron preparar yt-dlp y ffmpeg. Cierra la app y vuelve a abrirla.",
                    color = MaterialTheme.colorScheme.error,
                )
                true -> Unit
            }
            val enabled = ready == true

            when (screen) {
                Screen.Home -> {
                    Image(
                        painterResource(R.drawable.pig),
                        contentDescription = null,
                        modifier = Modifier
                            .size(160.dp)
                            .align(Alignment.CenterHorizontally),
                    )
                    if (sharedUrl.isNotEmpty()) Text("Enlace recibido. Elige qué quieres bajar:")
                    BigButton("Descargar vídeo", Icons.Filled.Movie) { go(Screen.Video) }
                    BigButton("Descargar audio", Icons.Filled.MusicNote) { go(Screen.AudioMenu) }
                }
                Screen.Video -> UrlForm(vm, enabled, audioOnly = false, initial = sharedUrl)
                Screen.AudioMenu -> {
                    BigButton("Desde un enlace", Icons.Filled.Link) { go(Screen.AudioLink) }
                    BigButton("Desde un vídeo del móvil", Icons.Filled.VideoFile) { go(Screen.AudioLocal) }
                }
                Screen.AudioLink -> UrlForm(vm, enabled, audioOnly = true, initial = sharedUrl)
                Screen.AudioLocal -> LocalForm(vm, enabled)
                Screen.Settings -> SettingsScreen(vm) { go(Screen.Login) }
                Screen.Login -> Unit
            }

            if (screen !in setOf(Screen.Home, Screen.AudioMenu, Screen.Settings)) StatusArea(vm)
        }
    }
}

@Composable
private fun BigButton(text: String, icon: ImageVector, onClick: () -> Unit) {
    FilledTonalButton(
        onClick = onClick,
        modifier = Modifier
            .fillMaxWidth()
            .height(96.dp),
        shape = MaterialTheme.shapes.large,
    ) {
        Icon(icon, contentDescription = null, Modifier.size(32.dp))
        Spacer(Modifier.width(16.dp))
        Text(text, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
private fun UrlForm(vm: MainViewModel, enabled: Boolean, audioOnly: Boolean, initial: String) {
    val context = LocalContext.current
    val status by vm.status.collectAsState()
    var url by rememberSaveable { mutableStateOf(initial) }
    val busy = status is Status.Working || status is Status.AskName

    OutlinedTextField(
        value = url,
        onValueChange = { url = it },
        label = { Text("Enlace") },
        placeholder = { Text("https://…") },
        singleLine = true,
        enabled = !busy,
        modifier = Modifier.fillMaxWidth(),
        trailingIcon = {
            IconButton(enabled = !busy, onClick = {
                val clip = context.getSystemService(ClipboardManager::class.java).primaryClip
                clip?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()?.let { url = it }
            }) { Icon(Icons.Filled.ContentPaste, contentDescription = "Pegar") }
        },
    )
    Button(
        onClick = { vm.downloadUrl(url, audioOnly) },
        enabled = enabled && !busy && url.isNotBlank(),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(if (audioOnly) "Descargar audio (MP3)" else "Descargar vídeo (MP4)") }

    // Listas exportadas en CSV (Blazify, hojas de cálculo…)
    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { vm.downloadCsv(it, audioOnly) }
    }
    OutlinedButton(
        onClick = { csvPicker.launch(arrayOf("text/*", "application/csv", "application/vnd.ms-excel")) },
        enabled = enabled && !busy,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Icon(Icons.AutoMirrored.Filled.PlaylistAdd, contentDescription = null, Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text("Abrir lista CSV")
    }
}

@Composable
private fun LocalForm(vm: MainViewModel, enabled: Boolean) {
    val status by vm.status.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let(vm::extractAudio)
    }
    Text("Elige un vídeo y se guardará su audio en MP3.")
    Button(
        onClick = { picker.launch(arrayOf("video/*")) },
        enabled = enabled && status !is Status.Working && status !is Status.AskName,
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Elegir vídeo") }
}

@Composable
private fun StatusArea(vm: MainViewModel) {
    val status by vm.status.collectAsState()
    when (val s = status) {
        Status.Idle -> Unit
        is Status.AskName -> NameDialog(s, vm)
        is Status.Working -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.progress != null) LinearProgressIndicator(progress = { s.progress }, Modifier.fillMaxWidth())
            else LinearProgressIndicator(Modifier.fillMaxWidth())
            Text(s.text, style = MaterialTheme.typography.bodySmall, maxLines = 3)
            OutlinedButton(onClick = vm::cancel) { Text("Cancelar") }
        }
        is Status.Done -> Text(
            "✅ Guardado en ${s.where}:\n" + fileList(s.files),
            style = MaterialTheme.typography.bodyLarge,
        )
        is Status.Error -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.saved != null && s.saved.names.isNotEmpty()) {
                // Se bajó casi todo: no es un error, son avisos
                Text(
                    "✅ Guardado en ${s.saved.where}:\n" + fileList(s.saved.names),
                    style = MaterialTheme.typography.bodyLarge,
                )
                Text(
                    "⚠️ ${s.message}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                )
            } else Text(
                "❌ Error:\n${s.message}",
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Start,
            )
        }
    }
}

private fun fileList(files: List<String>): String =
    if (files.size <= 5) files.joinToString("\n")
    else files.take(5).joinToString("\n") + "\n…y ${files.size - 5} más (${files.size} en total)"

/** Pide el nombre con el texto ya seleccionado: "Guardar" lo deja tal cual o escribes uno nuevo. */
@Composable
private fun NameDialog(ask: Status.AskName, vm: MainViewModel) {
    val folder by vm.folder.collectAsState()
    val pickFolder = rememberFolderPicker(vm)
    val onSave: (String) -> Unit = vm::saveAs
    var field by remember(ask) {
        mutableStateOf(TextFieldValue(ask.name, selection = TextRange(0, ask.name.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }

    AlertDialog(
        onDismissRequest = {},   // no se cierra tocando fuera: así no se pierde la descarga
        title = { Text("¿Con qué nombre lo guardo?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = field,
                    onValueChange = { field = it },
                    singleLine = true,
                    suffix = { Text(".${ask.extension}") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { onSave(field.text) }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focus),
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Folder, contentDescription = null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(vm.folderLabel(folder), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { pickFolder.launch(folder) }) { Text("Cambiar") }
                }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(field.text) }) { Text("Guardar") } },
        dismissButton = { TextButton(onClick = vm::discardPending) { Text("Descartar") } },
    )
}

/** Abre el selector de carpetas de Android (incluye la tarjeta SD) y la guarda como carpeta de descargas. */
@Composable
private fun rememberFolderPicker(vm: MainViewModel) =
    rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        uri?.let(vm::setFolder)
    }

@Composable
private fun SettingsScreen(vm: MainViewModel, onLogin: () -> Unit) {
    val folder by vm.folder.collectAsState()
    val pickFolder = rememberFolderPicker(vm)

    Text("Carpeta de descargas", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Folder, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(vm.folderLabel(folder), style = MaterialTheme.typography.bodyLarge)
    }
    if (folder != null && !vm.isFolderUsable(folder!!)) Text(
        "⚠️ Ahora mismo no se puede escribir ahí (¿has quitado la tarjeta SD?). " +
            "Mientras tanto se guardará en ${Folder.DEFAULT_LABEL}.",
        color = MaterialTheme.colorScheme.error,
    )
    Text(
        "Puedes elegir cualquier carpeta, también en la tarjeta SD. " +
            "Las listas de reproducción se guardan en una subcarpeta dentro de ella.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = { pickFolder.launch(folder) }, modifier = Modifier.fillMaxWidth()) {
        Text("Elegir carpeta")
    }
    if (folder != null) OutlinedButton(onClick = { vm.setFolder(null) }, modifier = Modifier.fillMaxWidth()) {
        Text("Volver a ${Folder.DEFAULT_LABEL}")
    }

    Spacer(Modifier.height(8.dp))
    CookiesSettings(vm, onLogin)
}

/** Cookies para cuando YouTube dice "Sign in to confirm you're not a bot". */
@Composable
private fun CookiesSettings(vm: MainViewModel, onLogin: () -> Unit) {
    val context = LocalContext.current
    val cookies by vm.cookies.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { Toast.makeText(context, vm.importCookies(it).second, Toast.LENGTH_LONG).show() }
    }

    Text("Cookies (sesión de YouTube)", style = MaterialTheme.typography.titleMedium)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Filled.Cookie, contentDescription = null)
        Spacer(Modifier.width(12.dp))
        Text(
            if (cookies > 0) "Sesión guardada ($cookies cookies)" else "Sin sesión",
            style = MaterialTheme.typography.bodyLarge,
        )
    }
    Text(
        "Si YouTube dice que inicies sesión para demostrar que no eres un robot, inicia sesión aquí " +
            "o importa un archivo cookies.txt exportado desde el navegador del ordenador. " +
            "Las cookies solo se guardan en el móvil y solo las usa yt-dlp.",
        style = MaterialTheme.typography.bodyMedium,
    )
    Button(onClick = onLogin, modifier = Modifier.fillMaxWidth()) {
        Text(if (cookies > 0) "Volver a iniciar sesión" else "Iniciar sesión en YouTube")
    }
    OutlinedButton(
        onClick = { picker.launch(arrayOf("text/*", "application/octet-stream")) },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Importar cookies.txt") }
    if (cookies > 0) OutlinedButton(
        onClick = {
            vm.deleteCookies()
            Toast.makeText(context, "Cookies borradas", Toast.LENGTH_SHORT).show()
        },
        modifier = Modifier.fillMaxWidth(),
    ) { Text("Cerrar sesión (borrar cookies)") }
}

/** Navegador dentro de la app para iniciar sesión en YouTube y quedarse con sus cookies. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun LoginScreen(vm: MainViewModel, modifier: Modifier, onDone: () -> Unit) {
    val context = LocalContext.current
    var web by remember { mutableStateOf<WebView?>(null) }
    BackHandler {
        val w = web
        if (w != null && w.canGoBack()) w.goBack() else onDone()
    }
    Column(modifier.fillMaxSize()) {
        Text(
            "Inicia sesión con tu cuenta de Google y, cuando veas YouTube, pulsa «Guardar sesión».",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        )
        AndroidView(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            factory = { ctx ->
                WebView(ctx).apply {
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    // Sin la marca "wv": Google no deja iniciar sesión desde navegadores integrados
                    settings.userAgentString = settings.userAgentString
                        .replace("; wv", "")
                        .replace(Regex("""Version/[\d.]+ """), "")
                    webViewClient = WebViewClient()
                    loadUrl(Cookies.LOGIN_URL)
                    web = this
                }
            },
            onRelease = { it.destroy() },
        )
        Button(
            onClick = {
                val (ok, message) = vm.saveLoginCookies()
                Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                if (ok) onDone()
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) { Text("Guardar sesión") }
    }
}

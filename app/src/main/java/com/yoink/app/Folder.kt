package com.yoink.app

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile

/**
 * Carpeta de descargas elegida en Ajustes (puede estar en la tarjeta SD).
 * null = la predeterminada, Descargas/Yoink.
 */
object Folder {

    const val DEFAULT_LABEL = "Descargas/Yoink"

    private const val PREFS = "ajustes"
    private const val KEY = "carpeta"
    private const val FLAGS =
        Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION

    fun get(context: Context): Uri? =
        prefs(context).getString(KEY, null)?.toUri()

    /** Guarda la carpeta (o null para volver a la predeterminada) y conserva el permiso tras reiniciar. */
    fun set(context: Context, uri: Uri?) {
        val resolver = context.contentResolver
        get(context)?.takeIf { it != uri }?.let { old ->
            runCatching { resolver.releasePersistableUriPermission(old, FLAGS) }
        }
        if (uri != null) resolver.takePersistableUriPermission(uri, FLAGS)
        prefs(context).edit { if (uri == null) remove(KEY) else putString(KEY, uri.toString()) }
    }

    /** ¿Se puede escribir ahí? (falla si se quitó la tarjeta SD o se retiró el permiso) */
    fun isUsable(context: Context, uri: Uri): Boolean {
        val granted = context.contentResolver.persistedUriPermissions
            .any { it.uri == uri && it.isWritePermission }
        val dir = DocumentFile.fromTreeUri(context, uri)
        return granted && dir != null && dir.exists() && dir.canWrite()
    }

    /** Nombre legible: "Memoria interna/Music", "Tarjeta SD/Vídeos"… */
    fun label(context: Context, uri: Uri?): String {
        if (uri == null) return DEFAULT_LABEL
        if (uri.authority == "com.android.externalstorage.documents") {
            val id = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull()
            if (id != null) {
                val volume = id.substringBefore(':')
                val path = id.substringAfter(':', "")
                val root = if (volume == "primary") "Memoria interna" else "Tarjeta SD"
                return if (path.isEmpty()) root else "$root/$path"
            }
        }
        return DocumentFile.fromTreeUri(context, uri)?.name ?: uri.toString()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

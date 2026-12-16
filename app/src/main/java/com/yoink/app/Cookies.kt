package com.yoink.app

import android.content.Context
import android.net.Uri
import android.webkit.CookieManager
import java.io.File

/**
 * Cookies para yt-dlp (--cookies), en formato Netscape (cookies.txt).
 * Hacen falta cuando YouTube dice "Sign in to confirm you're not a bot".
 * Se consiguen iniciando sesión dentro de la app o importando un cookies.txt.
 */
object Cookies {

    private const val HEADER = "# Netscape HTTP Cookie File"
    const val LOGIN_URL =
        "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fm.youtube.com%2F"

    /** Sitios de los que se guardan las cookies tras iniciar sesión dentro de la app. */
    private val LOGIN_SITES = listOf("https://www.youtube.com" to ".youtube.com", "https://accounts.google.com" to ".google.com")

    fun file(context: Context) = File(context.filesDir, "cookies.txt")

    /** Número de cookies guardadas (0 = ninguna). */
    fun count(context: Context): Int {
        val f = file(context)
        return if (f.exists()) cookieLines(f.readText()).size else 0
    }

    /** Importa un cookies.txt (por ejemplo, exportado con una extensión del navegador). Devuelve cuántas hay. */
    fun import(context: Context, uri: Uri): Int {
        val text = context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() }
        val lines = cookieLines(text.removePrefix("﻿"))
        require(lines.isNotEmpty()) {
            "Ese archivo no parece un cookies.txt (formato Netscape). Expórtalo con una extensión como \"Get cookies.txt LOCALLY\"."
        }
        write(context, lines)
        return lines.size
    }

    /** Guarda las cookies de la sesión iniciada en el navegador de la app. Devuelve cuántas hay. */
    fun saveFromLogin(context: Context): Int {
        val manager = CookieManager.getInstance()
        manager.flush()
        // Caducan dentro de un año: yt-dlp necesita una fecha y el navegador no nos la da
        val expiry = System.currentTimeMillis() / 1000 + 365L * 24 * 3600
        val lines = LOGIN_SITES.flatMap { (url, domain) ->
            manager.getCookie(url).orEmpty().split(";").mapNotNull { pair ->
                val name = pair.substringBefore('=').trim()
                val value = pair.substringAfter('=', "").trim()
                if (name.isEmpty()) null
                else listOf(domain, "TRUE", "/", "TRUE", expiry.toString(), name, value).joinToString("\t")
            }
        }
        require(lines.any { it.contains("\tSAPISID\t") || it.contains("\tLOGIN_INFO\t") }) {
            "Parece que no has iniciado sesión todavía."
        }
        write(context, lines)
        return lines.size
    }

    fun delete(context: Context) {
        file(context).delete()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
    }

    private fun write(context: Context, lines: List<String>) {
        file(context).writeText((listOf(HEADER, "") + lines).joinToString("\n", postfix = "\n"))
    }

    /** Líneas de cookie válidas: 7 campos separados por tabuladores (las "#HttpOnly_" también valen). */
    internal fun cookieLines(text: String): List<String> = text.lineSequence()
        .map { it.trimEnd('\r') }
        .filter { line ->
            (!line.startsWith("#") || line.startsWith("#HttpOnly_")) && line.split('\t').size == 7
        }
        .toList()
}

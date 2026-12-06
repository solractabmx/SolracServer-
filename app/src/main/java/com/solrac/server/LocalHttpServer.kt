package com.solrac.server

import android.content.ContentResolver
import androidx.documentfile.provider.DocumentFile
import fi.iki.elonen.NanoHTTPD
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID

class LocalHttpServer(
    port: Int,
    private val sharedDirectory: DocumentFile,
    private val contentResolver: ContentResolver,
    private val password: String
) : NanoHTTPD("0.0.0.0", port) {

    private val sessionToken = UUID.randomUUID().toString()

    override fun serve(session: IHTTPSession): Response = try {
        when {
            session.uri == "/login" && session.method == Method.POST -> handleLogin(session)
            session.uri.startsWith("/download/") -> handleDownload(session)
            session.uri == "/" -> if (isAuthenticated(session)) dashboard() else loginPage()
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "No encontrado")
        }
    } catch (error: Exception) {
        newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error interno")
    }

    private fun handleLogin(session: IHTTPSession): Response {
        val body = HashMap<String, String>()
        session.parseBody(body)
        val form = decodeForm(body["postData"].orEmpty())
        if (form["password"] != password) return loginPage("Contraseña incorrecta")
        return dashboard().apply {
            addHeader("Set-Cookie", "SOLRAC_SESSION=$sessionToken; HttpOnly; SameSite=Strict; Path=/")
        }
    }

    private fun handleDownload(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val name = URLDecoder.decode(session.uri.removePrefix("/download/"), StandardCharsets.UTF_8.name())
        if (name.isBlank() || name == "." || name == ".." || name.contains("/") || name.contains("\\")) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "Nombre no válido")
        }
        val file = sharedDirectory.findFile(name)
        if (file == null || !file.isFile || !file.canRead()) {
            return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Archivo no encontrado")
        }
        val stream = contentResolver.openInputStream(file.uri)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "No se pudo abrir el archivo")
        return newFixedLengthResponse(
            Response.Status.OK,
            file.type ?: getMimeTypeForFile(file.name ?: name),
            stream,
            file.length()
        ).apply {
            val safeName = (file.name ?: name).replace("\"", "")
            addHeader("Content-Disposition", "attachment; filename=\"$safeName\"")
        }
    }

    private fun isAuthenticated(session: IHTTPSession): Boolean =
        session.cookies.read("SOLRAC_SESSION") == sessionToken

    private fun dashboard(): Response {
        val files = sharedDirectory.listFiles()
            .filter { it.isFile && it.canRead() }
            .sortedBy { (it.name ?: "").lowercase() }
        val rows = if (files.isEmpty()) {
            "<p>Esta carpeta no contiene archivos accesibles.</p>"
        } else files.joinToString("") { file ->
            val name = file.name ?: "archivo"
            val safe = escapeHtml(name)
            val encoded = URLEncoder.encode(name, StandardCharsets.UTF_8.name()).replace("+", "%20")
            "<li><a href=\"/download/$encoded\">$safe</a> · ${file.length()} bytes</li>"
        }
        return htmlResponse(
            """
            <h1>SolracServer</h1>
            <p>Carpeta compartida: ${escapeHtml(sharedDirectory.name ?: "seleccionada")}</p>
            <h2>Archivos</h2>
            <ul>$rows</ul>
            <p><small>Por ahora puedes consultar y descargar archivos de esta carpeta.</small></p>
            """.trimIndent()
        )
    }

    private fun loginPage(message: String = ""): Response = htmlResponse(
        """
        <h1>SolracServer</h1>
        <p>Introduce la contraseña mostrada en la aplicación Android.</p>
        <p class="error">${escapeHtml(message)}</p>
        <form method="post" action="/login">
            <input type="password" name="password" placeholder="Contraseña" required autofocus>
            <button type="submit">Entrar</button>
        </form>
        """.trimIndent()
    )

    private fun htmlResponse(content: String): Response = newFixedLengthResponse(
        Response.Status.OK, "text/html; charset=utf-8",
        """
        <!doctype html><html lang="es"><head>
        <meta name="viewport" content="width=device-width, initial-scale=1">
        <meta charset="utf-8"><title>SolracServer</title>
        <style>
        body{font-family:system-ui,sans-serif;max-width:720px;margin:40px auto;padding:0 18px;background:#101827;color:#edf2f7}
        a{color:#7dd3fc}input,button{font:inherit;padding:12px;border-radius:8px;margin:6px 0}
        input{width:min(90%,360px)}button{cursor:pointer}.error{color:#fca5a5}
        li{margin:12px 0;overflow-wrap:anywhere}
        </style></head><body>$content</body></html>
        """.trimIndent()
    )

    private fun decodeForm(body: String): Map<String, String> =
        body.split("&").mapNotNull { part ->
            val pieces = part.split("=", limit = 2)
            if (pieces.size != 2) null
            else URLDecoder.decode(pieces[0], "UTF-8") to URLDecoder.decode(pieces[1], "UTF-8")
        }.toMap()

    private fun escapeHtml(value: String): String = value
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&#39;")
}

package com.solrac.server

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import fi.iki.elonen.NanoHTTPD
import java.net.URLDecoder
import java.io.File
import java.io.FileInputStream
import java.net.URLEncoder
import java.nio.charset.StandardCharsets
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

data class ShareStatistics(
    val views: Long,
    val downloads: Long,
    val bytesTransferred: Long,
    val activeLinks: Int
)

class LocalHttpServer(
    port: Int,
    private val sharedDirectory: DocumentFile,
    private val contentResolver: ContentResolver,
    private val password: String,
    selectedFiles: List<Uri> = emptyList()
) : NanoHTTPD("0.0.0.0", port) {

    private val sessionToken = UUID.randomUUID().toString()
    private val shareTokens = ConcurrentHashMap<String, Uri>()
    private val shareViews = AtomicLong(0)
    private val shareDownloads = AtomicLong(0)
    private val downloadBytes = AtomicLong(0)

    init {
        selectedFiles.forEach { uri -> shareTokens[UUID.randomUUID().toString()] = uri }
    }

    fun getShareLinks(): List<Pair<String, String>> = shareTokens.entries.map { entry ->
        entry.key to displayName(entry.value)
    }.sortedBy { it.second.lowercase() }

    fun revokeShareLink(token: String): Boolean = shareTokens.remove(token) != null

    fun getStatistics(): ShareStatistics = ShareStatistics(
        views = shareViews.get(),
        downloads = shareDownloads.get(),
        bytesTransferred = downloadBytes.get(),
        activeLinks = shareTokens.size
    )

    override fun serve(session: IHTTPSession): Response = try {
        when {
            session.uri == "/login" && session.method == Method.POST -> handleLogin(session)
            session.uri == "/upload" && session.method == Method.POST -> handleUpload(session)
            session.uri == "/mkdir" && session.method == Method.POST -> handleCreateFolder(session)
            session.uri == "/rename" && session.method == Method.POST -> handleRename(session)
            session.uri == "/delete" && session.method == Method.POST -> handleDelete(session)
            session.uri == "/batch-delete" && session.method == Method.POST -> handleBatchDelete(session)
            session.uri == "/move" && session.method == Method.POST -> handleMove(session)
            session.uri.startsWith("/share/") -> handlePublicShare(session)
            session.uri == "/download" -> handleDownload(session)
            session.uri == "/" || session.uri == "/browse" ->
                if (isAuthenticated(session)) dashboard(session) else loginPage()
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "No encontrado")
        }
    } catch (_: Exception) {
        newFixedLengthResponse(Response.Status.INTERNAL_ERROR, MIME_PLAINTEXT, "Error interno")
    }

    private fun handleLogin(session: IHTTPSession): Response {
        val body = HashMap<String, String>()
        session.parseBody(body)
        val form = decodeForm(body["postData"].orEmpty())
        if (form["password"] != password) return loginPage("Contraseña incorrecta")
        return dashboard(session).apply {
            addHeader("Set-Cookie", "SOLRAC_SESSION=$sessionToken; HttpOnly; SameSite=Strict; Path=/")
        }
    }

    private fun handleUpload(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para subir archivos")
        val tempFiles = HashMap<String, String>()
        return try {
            session.parseBody(tempFiles)
            val tempPath = tempFiles["file"] ?: return htmlResponse("<h1>No se recibió ningún archivo</h1>")
            val originalName = session.parameters["filename"]?.firstOrNull() ?: File(tempPath).name
            val safeName = originalName.substringAfterLast("/").replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(120).ifBlank { "archivo_subido" }
            val mime = getMimeTypeForFile(safeName).ifBlank { "application/octet-stream" }
            val target = createUniqueFile(safeName, mime) ?: return htmlResponse("<h1>No se pudo guardar. Comprueba permisos de escritura.</h1>")
            val output = contentResolver.openOutputStream(target.uri, "w")
            if (output == null) { target.delete(); return htmlResponse("<h1>No se pudo escribir el archivo</h1>") }
            output.use { out -> FileInputStream(tempPath).use { input -> input.copyTo(out) } }
            htmlResponse("<h1>Archivo recibido</h1><p>" + escapeHtml(target.name ?: safeName) + "</p><p><a href=\"/\">Volver al explorador</a></p>")
        } finally { tempFiles.values.forEach { runCatching { File(it).delete() } } }
    }

    private fun readPostForm(session: IHTTPSession): Map<String, String> {
        val body = HashMap<String, String>()
        session.parseBody(body)
        return decodeForm(body["postData"].orEmpty())
    }

    private fun safeEntryName(raw: String): String =
        raw.substringAfterLast("/").substringAfterLast("\\").replace(Regex("[^A-Za-z0-9._ -]"), "_").trim().take(100).trim('.')

    private fun actionResult(message: String, path: String): Response {
        val encoded = URLEncoder.encode(path, StandardCharsets.UTF_8.name())
        return htmlResponse("<h1>" + escapeHtml(message) + "</h1><p><a href=\"/browse?path=" + encoded + "\">Volver al explorador</a></p>")
    }

    private fun handleCreateFolder(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val form = readPostForm(session)
        val path = form["path"].orEmpty()
        val name = safeEntryName(form["name"].orEmpty())
        val parent = resolvePath(path) ?: return actionResult("Carpeta de destino no encontrada", "")
        if (!parent.isDirectory || name.isBlank() || name == "." || name == "..") return actionResult("Nombre o ubicación no válidos", path)
        if (parent.findFile(name) != null) return actionResult("Ya existe un elemento con ese nombre", path)
        val created = parent.createDirectory(name)
        return actionResult(if (created != null) "Carpeta creada" else "No se pudo crear la carpeta. Revisa los permisos.", path)
    }

    private fun handleRename(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val form = readPostForm(session)
        val oldPath = form["path"].orEmpty()
        val newName = safeEntryName(form["name"].orEmpty())
        val parts = oldPath.split('/').filter { it.isNotBlank() }
        val oldName = parts.lastOrNull() ?: return actionResult("Ruta no válida", "")
        val parentPath = parts.dropLast(1).joinToString("/")
        val parent = resolvePath(parentPath) ?: return actionResult("Carpeta de origen no encontrada", parentPath)
        val item = parent.findFile(oldName) ?: return actionResult("Elemento no encontrado", parentPath)
        if (newName.isBlank() || newName == "." || newName == "..") return actionResult("Nombre nuevo no válido", parentPath)
        if (newName != oldName && parent.findFile(newName) != null) return actionResult("Ya existe otro elemento con ese nombre", parentPath)
        val renamed = item.renameTo(newName)
        return actionResult(if (renamed) "Elemento renombrado" else "No se pudo renombrar. Comprueba permisos.", parentPath)
    }

    private fun handleDelete(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val form = readPostForm(session)
        val targetPath = form["path"].orEmpty()
        val parts = targetPath.split('/').filter { it.isNotBlank() }
        val name = parts.lastOrNull() ?: return actionResult("Ruta no válida", "")
        val parentPath = parts.dropLast(1).joinToString("/")
        val parent = resolvePath(parentPath) ?: return actionResult("Carpeta de origen no encontrada", parentPath)
        val item = parent.findFile(name) ?: return actionResult("Elemento no encontrado", parentPath)
        if (item.isDirectory && item.listFiles().isNotEmpty()) return actionResult("La carpeta no está vacía. Elimina primero su contenido.", parentPath)
        val deleted = item.delete()
        return actionResult(if (deleted) "Elemento eliminado" else "No se pudo eliminar. Comprueba permisos.", parentPath)
    }

    private fun decodeFormValues(body: String): Map<String, List<String>> =
        body.split("&").mapNotNull { part ->
            val pieces = part.split("=", limit = 2)
            if (pieces.size != 2) null else
                URLDecoder.decode(pieces[0], "UTF-8") to URLDecoder.decode(pieces[1], "UTF-8")
        }.groupBy({ it.first }, { it.second })

    private fun handleBatchDelete(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val body = HashMap<String, String>()
        session.parseBody(body)
        val selected = decodeFormValues(body["postData"].orEmpty())["selected"].orEmpty().distinct()
        if (selected.isEmpty()) return actionResult("No seleccionaste elementos", "")
        var deleted = 0
        var skipped = 0
        selected.forEach { targetPath ->
            val parts = targetPath.split('/').filter { it.isNotBlank() }
            val name = parts.lastOrNull()
            if (name == null) skipped++ else {
                val parent = resolvePath(parts.dropLast(1).joinToString("/"))
                val item = parent?.findFile(name)
                if (item != null && (!item.isDirectory || item.listFiles().isEmpty()) && item.delete()) deleted++ else skipped++
            }
        }
        return actionResult("Eliminados: $deleted · Omitidos: $skipped (carpetas no vacías o elementos sin permiso)", "")
    }

    private fun handleMove(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val form = readPostForm(session)
        val sourcePath = form["path"].orEmpty()
        val destinationPath = form["destination"].orEmpty()
        val parts = sourcePath.split('/').filter { it.isNotBlank() }
        val sourceName = parts.lastOrNull() ?: return actionResult("Ruta de origen no válida", "")
        val sourceParent = resolvePath(parts.dropLast(1).joinToString("/")) ?: return actionResult("Carpeta de origen no encontrada", "")
        val source = sourceParent.findFile(sourceName) ?: return actionResult("Archivo de origen no encontrado", "")
        if (!source.isFile || !source.canRead()) return actionResult("Por seguridad, esta versión solo permite mover archivos, no carpetas", parts.dropLast(1).joinToString("/"))
        val destination = resolvePath(destinationPath) ?: return actionResult("La carpeta de destino no existe", "")
        if (!destination.isDirectory || !destination.canWrite()) return actionResult("La carpeta de destino no permite escritura", destinationPath)
        if (destination.uri == sourceParent.uri) return actionResult("El archivo ya está en esa carpeta", parts.dropLast(1).joinToString("/"))
        val name = safeEntryName(source.name ?: sourceName).ifBlank { "archivo" }
        val mime = source.type ?: getMimeTypeForFile(name)
        val target = destination.createFile(mime, uniqueNameIn(destination, name))
            ?: return actionResult("No se pudo crear el archivo en el destino", destinationPath)
        try {
            val input = contentResolver.openInputStream(source.uri) ?: throw IllegalStateException("No se pudo leer el archivo original")
            val output = contentResolver.openOutputStream(target.uri, "w") ?: throw IllegalStateException("No se pudo escribir en el destino")
            input.use { inStream -> output.use { outStream -> inStream.copyTo(outStream) } }
            if (!source.delete()) {
                target.delete()
                return actionResult("Se copió el archivo, pero no se pudo borrar el original. Se canceló el movimiento.", destinationPath)
            }
        } catch (error: Exception) {
            target.delete()
            return actionResult("No se pudo mover: " + escapeHtml(error.message ?: "error de lectura/escritura"), destinationPath)
        }
        return actionResult("Archivo movido correctamente", destinationPath)
    }

    private fun uniqueNameIn(directory: DocumentFile, requestedName: String): String {
        var candidate = requestedName
        var suffix = 1
        while (directory.findFile(candidate) != null && suffix < 1000) {
            val dot = requestedName.lastIndexOf(".")
            candidate = if (dot > 0) requestedName.substring(0, dot) + " (" + suffix + ")" + requestedName.substring(dot)
            else "$requestedName ($suffix)"
            suffix++
        }
        return candidate
    }

    private fun createUniqueFile(requestedName: String, mime: String): DocumentFile? {
        var candidate = requestedName
        var suffix = 1
        while (sharedDirectory.findFile(candidate) != null && suffix < 1000) {
            val dot = requestedName.lastIndexOf(".")
            candidate = if (dot > 0) requestedName.substring(0, dot) + " (" + suffix + ")" + requestedName.substring(dot) else requestedName + " (" + suffix + ")"
            suffix++
        }
        if (sharedDirectory.findFile(candidate) != null) return null
        return sharedDirectory.createFile(mime, candidate)
    }
    private fun handlePublicShare(session: IHTTPSession): Response {
        val token = session.uri.removePrefix("/share/").substringBefore("/")
        val uri = shareTokens[token]
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Enlace no disponible")
        shareViews.incrementAndGet()
        val name = displayName(uri)
        val stream = contentResolver.openInputStream(uri)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Archivo no disponible")
        val mime = contentResolver.getType(uri) ?: getMimeTypeForFile(name)
        val length = runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getLong(0) else -1L
            } ?: -1L
        }.getOrDefault(-1L)
        shareDownloads.incrementAndGet()
        if (length > 0) downloadBytes.addAndGet(length)
        val response = if (length >= 0) {
            newFixedLengthResponse(Response.Status.OK, mime, stream, length)
        } else {
            newChunkedResponse(Response.Status.OK, mime, stream)
        }
        return response.apply {
            val safeName = name.replace("\"", "").replace("\r", "").replace("\n", "")
            addHeader("Content-Disposition", "attachment; filename=\"$safeName\"")
            addHeader("X-Content-Type-Options", "nosniff")
            addHeader("Cache-Control", "private, no-store")
        }
    }

    private fun handleDownload(session: IHTTPSession): Response {
        if (!isAuthenticated(session)) return loginPage("Inicia sesión para continuar")
        val path = session.parameters["path"]?.firstOrNull().orEmpty()
        val file = resolvePath(path)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Archivo no encontrado")
        if (!file.isFile || !file.canRead()) {
            return newFixedLengthResponse(Response.Status.BAD_REQUEST, MIME_PLAINTEXT, "La ruta no es un archivo")
        }
        val name = file.name ?: "archivo"
        val stream = contentResolver.openInputStream(file.uri)
            ?: return newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "No se pudo abrir el archivo")
        return newFixedLengthResponse(Response.Status.OK, file.type ?: getMimeTypeForFile(name), stream, file.length()).apply {
            val safeName = name.replace("\"", "").replace("\r", "").replace("\n", "")
            addHeader("Content-Disposition", "attachment; filename=\"$safeName\"")
            addHeader("X-Content-Type-Options", "nosniff")
        }
    }

    private fun dashboard(session: IHTTPSession): Response {
        val path = session.parameters["path"]?.firstOrNull().orEmpty()
        val directory = resolvePath(path)
        if (directory == null || !directory.isDirectory || !directory.canRead()) {
            return htmlResponse("<h1>Carpeta no disponible</h1><p><a href=\"/\">Volver al inicio</a></p>")
        }
        val children = directory.listFiles().filter { it.canRead() }
            .sortedWith(compareBy<DocumentFile> { !it.isDirectory }.thenBy { (it.name ?: "").lowercase() })
        val rows = if (children.isEmpty()) "<p class=\"empty\">Esta carpeta está vacía.</p>" else children.joinToString("") { item ->
            val name = item.name ?: "elemento"
            val relativePath = listOf(path.trim('/'), name).filter { it.isNotBlank() }.joinToString("/")
            val encodedPath = URLEncoder.encode(relativePath, StandardCharsets.UTF_8.name())
            val kind = if (item.isDirectory) "Carpeta" else formatSize(item.length())
            val openLink = if (item.isDirectory) "<a class=\"download\" href=\"/browse?path=$encodedPath\">Abrir</a>" else "<a class=\"download\" href=\"/download?path=$encodedPath\">Descargar</a>"
            val renameForm = "<form class=\"inline-action\" method=\"post\" action=\"/rename\"><input type=\"hidden\" name=\"path\" value=\"" + escapeHtml(relativePath) + "\"><input name=\"name\" placeholder=\"Nuevo nombre\" maxlength=\"100\" required><button type=\"submit\">Renombrar</button></form>"
            val checkbox = "<input class=\"pick\" type=\"checkbox\" name=\"selected\" form=\"bulkDeleteForm\" value=\"" + escapeHtml(relativePath) + "\">"
            val deleteForm = if (item.isDirectory && item.listFiles().isNotEmpty()) "<span class=\"hint\">Vacía para eliminar</span>" else "<form class=\"inline-action\" method=\"post\" action=\"/delete\" onsubmit=\"return confirm('¿Eliminar este elemento?')\"><input type=\"hidden\" name=\"path\" value=\"" + escapeHtml(relativePath) + "\"><button class=\"danger\" type=\"submit\">Eliminar</button></form>"
            val moveForm = if (item.isFile) "<form class=\"inline-action move-action\" method=\"post\" action=\"/move\"><input type=\"hidden\" name=\"path\" value=\"" + escapeHtml(relativePath) + "\"><input name=\"destination\" placeholder=\"Carpeta destino (vacío = raíz)\"><button type=\"submit\">Mover</button></form>" else "<span class=\"hint\">Mover carpetas próximamente</span>"
            "<div class=\"item\">" + checkbox + "<span>" + (if (item.isDirectory) "📁 " else "📄 ") + escapeHtml(name) + "</span><small>" + kind + "</small>" + openLink + renameForm + moveForm + deleteForm + "</div>"
        }
        val createFolderForm = "<form class=\"upload\" method=\"post\" action=\"/mkdir\"><input type=\"hidden\" name=\"path\" value=\"" + escapeHtml(path) + "\"><label for=\"folderName\">Crear carpeta en esta ubicación</label><input id=\"folderName\" name=\"name\" maxlength=\"100\" placeholder=\"Nombre de la carpeta\" required><button type=\"submit\">Crear carpeta</button></form>"
        val parentPath = path.trim('/').split('/').dropLast(1).filter { it.isNotBlank() }.joinToString("/")
        val parentLink = if (path.isBlank()) "" else {
            val encodedParent = URLEncoder.encode(parentPath, StandardCharsets.UTF_8.name())
            "<a class=\"back\" href=\"/browse?path=$encodedParent\">← Carpeta anterior</a>"
        }
        val sharedLinks = shareTokens.entries.joinToString("") { entry ->
            val name = displayName(entry.value)
            "<div class=\"item\"><span>🔗 ${escapeHtml(name)}</span><a class=\"download\" href=\"/share/${entry.key}\">Abrir enlace</a></div>"
        }.ifBlank { "<p class=\"empty\">No hay archivos individuales seleccionados al iniciar el servidor.</p>" }
        val stats = "<div class=\"stats\"><b>${shareViews.get()} visitas</b><b>${shareDownloads.get()} descargas</b><b>${formatSize(downloadBytes.get())} transferidos</b></div>"
        return htmlResponse(
            """
            <header><div class="brand">SolracServer</div><span class="secure">Acceso privado</span></header>
            <h1>Explorador de archivos</h1>
            <form class="upload" method="post" action="/upload" enctype="multipart/form-data">
              <label for="file">Subir archivo desde este dispositivo</label>
              <input id="file" type="file" name="file" required>
              <button type="submit">Subir archivo</button>
            </form>
            <p class="location">📂 ${escapeHtml(sharedDirectory.name ?: "Carpeta compartida")}${if (path.isBlank()) "" else " / ${escapeHtml(path)}"}</p>
            $parentLink
            $createFolderForm
            <form id="bulkDeleteForm" class="upload" method="post" action="/batch-delete" onsubmit="return confirm('¿Eliminar los elementos seleccionados? Las carpetas no vacías se omitirán.')">
              <b>Acciones múltiples</b><p>Marca los elementos que quieras eliminar en esta carpeta.</p>
              <button class="danger" type="submit">Eliminar seleccionados</button>
            </form>
            <section class="items">$rows</section>
            <h2>Enlaces individuales</h2><section class="items">$sharedLinks</section>
            <h2>Actividad de enlaces</h2>$stats
            <footer>${children.size} elemento(s) · Enlaces aleatorios activos durante esta sesión del servidor.</footer>
            """.trimIndent()
        )
    }

    private fun resolvePath(relativePath: String): DocumentFile? {
        var current = sharedDirectory
        if (relativePath.isBlank()) return current
        for (segment in relativePath.split('/')) {
            if (segment.isBlank() || segment == "." || segment == ".." || segment.contains('\\')) return null
            current = current.findFile(segment) ?: return null
        }
        return current
    }

    private fun displayName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "archivo"
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) name = cursor.getString(0) ?: name
            }
        }
        return name
    }

    private fun formatSize(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024 * 1024 -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }

    private fun isAuthenticated(session: IHTTPSession): Boolean =
        session.cookies.read("SOLRAC_SESSION") == sessionToken

    private fun loginPage(message: String = ""): Response = htmlResponse(
        """
        <main class="login"><div class="brand">SolracServer</div><h1>Iniciar sesión</h1>
        <p>Introduce la contraseña mostrada en la aplicación Android.</p><p class="error">${escapeHtml(message)}</p>
        <form method="post" action="/login"><input type="password" name="password" placeholder="Contraseña" required autofocus>
        <button type="submit">Entrar</button></form></main>
        """.trimIndent()
    )

    private fun htmlResponse(content: String): Response = newFixedLengthResponse(
        Response.Status.OK, "text/html; charset=utf-8",
        """
        <!doctype html><html lang="es"><head><meta name="viewport" content="width=device-width, initial-scale=1">
        <meta charset="utf-8"><meta name="color-scheme" content="dark"><title>SolracServer</title>
        <style>
        *{box-sizing:border-box}body{font-family:system-ui,sans-serif;max-width:900px;margin:28px auto;padding:0 18px;background:#0b1220;color:#e5edf7}
        header{display:flex;justify-content:space-between;align-items:center;border-bottom:1px solid #263449;padding-bottom:18px}
        .brand{font-size:22px;font-weight:750;color:#7dd3fc}.secure{font-size:12px;color:#86efac;background:#123326;padding:6px 10px;border-radius:20px}
        h1{font-size:25px;margin:28px 0 8px}h2{font-size:18px;margin:28px 0 10px}.location{color:#9fb0c5;overflow-wrap:anywhere}
        .items{display:grid;gap:10px;margin-top:16px}.item{display:flex;align-items:center;gap:12px;padding:14px;background:#172337;border:1px solid #263449;border-radius:12px;color:#e5edf7;text-decoration:none;min-width:0}
        .folder{border-color:#31506d}.filename,.item span{overflow-wrap:anywhere;flex:1}.item small{color:#9fb0c5;white-space:nowrap}
        .download,button{background:#075985;color:white;text-decoration:none;border:0;border-radius:8px;padding:9px 12px;font:inherit}
        .back{display:inline-block;margin-top:12px;color:#7dd3fc}.empty{color:#9fb0c5;padding:18px}.stats{display:flex;gap:10px;flex-wrap:wrap}.stats b{background:#172337;padding:12px;border-radius:9px}
        footer{margin-top:24px;color:#8293a9;font-size:13px}.login{max-width:420px;margin:12vh auto;background:#172337;padding:26px;border-radius:18px}
        input{width:100%;padding:13px;border-radius:9px;border:1px solid #42536a;background:#0b1220;color:white;font:inherit;margin:10px 0}
        .upload{margin:18px 0;padding:16px;background:#172337;border:1px solid #263449;border-radius:12px}.upload label{display:block;font-weight:650}
        button{width:100%;cursor:pointer}.error{color:#fca5a5;min-height:20px}
        .inline-action{display:flex;gap:5px;align-items:center;max-width:240px}.inline-action input{min-width:70px;margin:0;padding:8px;font-size:12px}.inline-action button{width:auto;padding:8px;font-size:12px;white-space:nowrap}
        .danger{background:#991b1b}.hint{font-size:11px;color:#fbbf24;max-width:100px}.item{flex-wrap:wrap}.pick{width:22px;margin:0;flex:0 0 22px}.move-action{min-width:220px}.move-action input{flex:1}
        </style></head><body>$content</body></html>
        """.trimIndent()
    )

    private fun decodeForm(body: String): Map<String, String> = body.split("&").mapNotNull { part ->
        val pieces = part.split("=", limit = 2)
        if (pieces.size != 2) null else URLDecoder.decode(pieces[0], "UTF-8") to URLDecoder.decode(pieces[1], "UTF-8")
    }.toMap()

    private fun escapeHtml(value: String): String = value.replace("&", "&amp;").replace("<", "&lt;")
        .replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;")
}

package com.solrac.server

import android.app.Activity
import android.app.AlertDialog
import android.os.Build
import android.content.pm.PackageManager
import android.content.Intent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.ClipboardManager
import android.content.ClipData
import android.provider.OpenableColumns
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.text.InputType
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.content.ContextCompat
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

class MainActivity : Activity() {
    private var server: LocalHttpServer? = null
    private var selectedTreeUri: Uri? = null
    private val selectedFileUris = mutableListOf<Uri>()
    private lateinit var content: LinearLayout
    private lateinit var serverStatus: TextView
    private lateinit var addressText: TextView
    private lateinit var passwordText: TextView
    private lateinit var folderText: TextView
    private lateinit var startButton: Button
    private lateinit var navButtons: List<TextView>
    private var currentTab = TAB_SITE
    private var pendingServerStart = false
    private var tunnelReceiverRegistered = false

    private val tunnelReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            server = ServerForegroundService.activeServer
            if (currentTab == TAB_SITE || currentTab == TAB_LINKS) refreshCurrentTab()
        }
    }

    private val yellow = Color.rgb(255, 245, 0)
    private val orange = Color.rgb(255, 87, 24)
    private val ink = Color.rgb(25, 25, 25)
    private val muted = Color.rgb(95, 86, 40)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        server = ServerForegroundService.activeServer
        selectedTreeUri = getPreferences(MODE_PRIVATE).getString(KEY_TREE_URI, null)?.let(Uri::parse)
        selectedFileUris.addAll(getPreferences(MODE_PRIVATE).getStringSet(KEY_FILE_URIS, emptySet()).orEmpty().mapNotNull {
            runCatching { Uri.parse(it) }.getOrNull()
        })
        buildApp()
        showTab(TAB_SITE)
    }

    private fun buildApp() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(yellow)
        }
        ViewCompat.setOnApplyWindowInsetsListener(root) { view, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            view.setPadding(0, systemBars.top, 0, systemBars.bottom)
            insets
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(22), dp(22), dp(22), dp(12))
        }
        header.addView(label("SOLRACSERVER", 13f, ink, true))
        header.addView(label("Tu servidor, bajo control.", 25f, ink, true).apply {
            setPadding(0, dp(5), 0, dp(3))
        })
        header.addView(label("Publica tu sitio y comparte tus archivos.", 14f, muted, false))
        root.addView(header)

        val scroll = ScrollView(this)
        content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(8), dp(18), dp(18))
        }
        scroll.addView(content)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))

        val nav = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setBackgroundColor(ink)
            setPadding(dp(3), dp(8), dp(3), dp(8))
        }
        val names = listOf("Sitio", "Archivos", "Enlaces", "Estadísticas", "Ajustes")
        val icons = listOf("⌂", "▤", "↗", "▥", "⚙")
        navButtons = names.mapIndexed { index, name ->
            TextView(this).apply {
                text = "${icons[index]}\n$name"
                textSize = 11f
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                setPadding(dp(3), dp(5), dp(3), dp(5))
                setOnClickListener { showTab(index) }
                nav.addView(this, LinearLayout.LayoutParams(0, -2, 1f))
            }
        }
        root.addView(nav)
        setContentView(root)
    }

    private fun showTab(tab: Int) {
        currentTab = tab
        navButtons.forEachIndexed { index, view ->
            view.setTextColor(if (index == tab) yellow else Color.WHITE)
            view.setTypeface(null, if (index == tab) Typeface.BOLD else Typeface.NORMAL)
        }
        content.removeAllViews()
        when (tab) {
            TAB_SITE -> showSite()
            TAB_FILES -> showFiles()
            TAB_LINKS -> showLinks()
            TAB_STATS -> showStats()
            TAB_SETTINGS -> showSettings()
        }
    }

    private fun showSite() {
        sectionTitle("Sitio web")
        card {
            addView(label("PUBLICACIÓN WEB", 12f, orange, true))
            addView(label("Tu página web, alojada desde tu teléfono.", 19f, ink, true))
            addView(label("El servidor y los archivos compartidos pueden publicarse mediante una dirección HTTPS de ngrok.", 14f, muted, false))
            addView(actionButton("Seleccionar carpeta del sitio") { chooseFolder() })
            addView(label("La dirección pública se genera al iniciar el servidor y se detiene al apagarlo.", 13f, muted, false))
        }
        card {
            addView(label("Túnel ngrok", 17f, ink, true))
            addView(label("Estado: ${ServerForegroundService.activeTunnelStatus}", 14f, muted, true))
            val publicUrl = ServerForegroundService.activeTunnelUrl
            addView(label(publicUrl ?: "La URL pública aparecerá aquí cuando Cloudflare conecte.", 13f, if (publicUrl != null) ink else muted, publicUrl != null))
            if (publicUrl != null) {
                addView(actionButton("Copiar URL pública") {
                    val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("URL pública SolracServer", publicUrl))
                })
            }
            addView(label("El túnel se conecta usando el SDK integrado para Android ARM64.", 12f, muted, false))
        }
        card {
            addView(label("Servidor local", 17f, ink, true))
            addView(serverStatusView())
            addView(addressView())
            addView(passwordView())
            addView(startServerButton())
        }
        card {
            addView(label("Seguridad", 16f, ink, true))
            addView(label("ngrok publica temporalmente el servidor mediante HTTPS. Cualquiera que tenga la URL podrá abrir el panel; los enlaces compartidos seguirán sujetos a sus tokens.", 13f, muted, false))
        }
    }

    private fun showFiles() {
        sectionTitle("Archivos")
        card {
            addView(label("CARPETA COMPARTIDA", 12f, orange, true))
            addView(folderView())
            addView(actionButton("Elegir carpeta desde Android") { chooseFolder() })
            addView(label("También puedes añadir archivos individuales para compartirlos por separado.", 13f, muted, false))
            addView(actionButton("Seleccionar archivos") { chooseFiles() })
            addView(label("Archivos seleccionados: ${selectedFileUris.size}", 15f, ink, true))
            if (server?.isAlive == true && selectedFileUris.isNotEmpty()) {
                addView(label("Para modificar esta lista, primero detén el servidor. Los enlaces de la sesión actual permanecerán activos hasta detenerlo.", 12f, muted, false))
            }
            selectedFileUris.toList().forEach { uri ->
                val fileRow = LinearLayout(this@MainActivity).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                }
                fileRow.addView(
                    label("• ${displayName(uri)}", 13f, muted, false),
                    LinearLayout.LayoutParams(0, -2, 1f)
                )
                fileRow.addView(actionButton("Quitar") {
                    if (server?.isAlive == true) {
                        statusServerMessage("Detén el servidor antes de modificar los archivos seleccionados.")
                    } else {
                        selectedFileUris.remove(uri)
                        persistSelectedFiles()
                        refreshCurrentTab()
                    }
                })
                addView(fileRow)
            }
            if (selectedFileUris.isNotEmpty()) {
                addView(actionButton("Limpiar selección") {
                    if (server?.isAlive == true) {
                        statusServerMessage("Detén el servidor antes de limpiar la selección.")
                    } else {
                        selectedFileUris.clear()
                        persistSelectedFiles()
                        refreshCurrentTab()
                    }
                })
            }
        }
        card {
            addView(label("Compartir archivos", 17f, ink, true))
            addView(label("Selecciona archivos individuales, genera enlaces públicos y controla cuándo dejan de estar disponibles.", 14f, muted, false))
            addView(label("Inicia el servidor y abre la dirección local desde otro dispositivo. El panel web privado ahora incluye un formulario para subir archivos a la carpeta compartida.", 14f, muted, false))
        }
    }

    private fun showLinks() {
        sectionTitle("Enlaces compartidos")
        card {
            addView(label("Administrar enlaces", 18f, ink, true))
            addView(label("Los enlaces usan la URL pública de ngrok cuando el túnel está conectado; de lo contrario usan tu dirección local. Puedes revocar cualquier enlace.", 13f, muted, false))
            val activeServer = server
            val links = activeServer?.getShareLinks().orEmpty()
            if (activeServer?.isAlive != true || links.isEmpty()) {
                addView(label("No hay enlaces activos. Selecciona archivos e inicia el servidor.", 14f, muted, false))
            } else {
                links.forEach { (token, name) ->
                    val baseUrl = ServerForegroundService.activeTunnelUrl ?: "http://${findLocalIpv4()}:8080"
                    val url = "$baseUrl/share/$token"
                    card {
                        addView(label(name, 15f, ink, true))
                        addView(label(url, 12f, muted, false))
                        addView(actionButton("Copiar enlace") {
                            val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
                            clipboard.setPrimaryClip(ClipData.newPlainText("Enlace SolracServer", url))
                        })
                        addView(actionButton("Revocar enlace") {
                            AlertDialog.Builder(this@MainActivity)
                                .setTitle("Revocar enlace")
                                .setMessage("El enlace de $name dejará de funcionar inmediatamente. El archivo original no se eliminará.")
                                .setNegativeButton("Cancelar", null)
                                .setPositiveButton("Revocar") { _, _ ->
                                    activeServer.revokeShareLink(token)
                                    refreshCurrentTab()
                                }
                                .show()
                        })
                    }
                }
            }
        }
    }

    private fun showStats() {
        sectionTitle("Estadísticas")
        val activeServer = server
        val stats = activeServer?.getStatistics()
        card {
            addView(label("Actividad de esta sesión", 18f, ink, true))
            if (activeServer?.isAlive != true || stats == null) {
                addView(label("Inicia el servidor para comenzar a registrar actividad.", 14f, muted, false))
            } else {
                addView(label("Visitas a enlaces: ${stats.views}", 17f, ink, true))
                addView(label("Descargas iniciadas: ${stats.downloads}", 17f, ink, true))
                addView(label("Datos transferidos: ${formatBytes(stats.bytesTransferred)}", 17f, ink, true))
                addView(label("Enlaces activos: ${stats.activeLinks}", 17f, ink, true))
                addView(label("Los contadores se reinician cuando detienes el servidor. El tráfico se estima usando el tamaño declarado del archivo.", 12f, muted, false))
            }
            addView(actionButton("Actualizar estadísticas") { refreshCurrentTab() })
        }
    }

    private fun formatBytes(bytes: Long): String = when {
        bytes < 1024 -> "$bytes B"
        bytes < 1024L * 1024L -> String.format("%.1f KB", bytes / 1024.0)
        bytes < 1024L * 1024L * 1024L -> String.format("%.1f MB", bytes / (1024.0 * 1024.0))
        else -> String.format("%.2f GB", bytes / (1024.0 * 1024.0 * 1024.0))
    }

    private fun showSettings() {
        sectionTitle("Ajustes")
        card {
            addView(label("Personalización", 18f, ink, true))
            addView(label("Idioma", 13f, muted, true))
            addView(disabledButton("Español · Más idiomas próximamente"))
            addView(label("Tema", 13f, muted, true))
            addView(disabledButton("Amarillo y naranja · Temas próximamente"))
        }
        card {
            addView(label("Túnel ngrok", 18f, ink, true))
            addView(label("Authtoken de ngrok", 13f, muted, true))
            val tokenInput = EditText(this@MainActivity).apply {
                hint = "Pega aquí tu Authtoken"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                setSingleLine(true)
                textSize = 14f
            }
            addView(tokenInput)
            addView(label(
                if (NgrokTokenStore.hasToken(this@MainActivity)) "Authtoken guardado de forma cifrada en este teléfono." else "Todavía no hay un Authtoken configurado.",
                12f, muted, false
            ))
            addView(actionButton("Guardar Authtoken") {
                val token = tokenInput.text.toString().trim()
                if (token.isBlank()) {
                    AlertDialog.Builder(this@MainActivity)
                        .setMessage("Pega tu Authtoken de ngrok antes de guardarlo.")
                        .setPositiveButton("Aceptar", null)
                        .show()
                } else {
                    try {
                        NgrokTokenStore.save(this@MainActivity, token)
                        tokenInput.text?.clear()
                        if (server?.isAlive == true) {
                            val restart = Intent(this@MainActivity, ServerForegroundService::class.java)
                                .setAction(ServerForegroundService.ACTION_RESTART_TUNNEL)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(restart) else startService(restart)
                        }
                        AlertDialog.Builder(this@MainActivity)
                            .setMessage("Authtoken guardado de forma cifrada. ${if (server?.isAlive == true) "Se está reiniciando el túnel." else "Se usará al iniciar el servidor."}")
                            .setPositiveButton("Aceptar", null)
                            .show()
                        refreshCurrentTab()
                    } catch (error: Exception) {
                        AlertDialog.Builder(this@MainActivity)
                            .setMessage("No se pudo guardar el Authtoken: ${error.message ?: "error"}")
                            .setPositiveButton("Aceptar", null)
                            .show()
                    }
                }
            })
            addView(actionButton("Eliminar Authtoken guardado") {
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Eliminar Authtoken")
                    .setMessage("El túnel ngrok dejará de conectarse. ¿Continuar?")
                    .setNegativeButton("Cancelar", null)
                    .setPositiveButton("Eliminar") { _, _ ->
                        NgrokTokenStore.clear(this@MainActivity)
                        if (server?.isAlive == true) {
                            val restart = Intent(this@MainActivity, ServerForegroundService::class.java)
                                .setAction(ServerForegroundService.ACTION_RESTART_TUNNEL)
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(restart) else startService(restart)
                        }
                        refreshCurrentTab()
                    }
                    .show()
            })
            addView(label("Proveedor: ngrok Java SDK · Android ARM64", 13f, muted, false))
            addView(label("Estado: ${ServerForegroundService.activeTunnelStatus}", 14f, muted, false))
            addView(label("El Authtoken nunca se guarda en el repositorio ni se muestra nuevamente después de guardarlo.", 12f, muted, false))
        }
        card {
            addView(label("Opciones técnicas", 18f, ink, true))
            addView(label("Puerto local: 8080", 14f, muted, false))
            addView(label("Servidor: NanoHTTPD", 14f, muted, false))
            addView(label("Arquitectura nativa: arm64-v8a", 14f, muted, false))
        }
    }

    private fun sectionTitle(title: String) {
        content.addView(label(title, 24f, ink, true).apply {
            setPadding(dp(3), dp(10), 0, dp(12))
        })
    }

    private fun card(block: LinearLayout.() -> Unit) {
        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(17), dp(16), dp(17), dp(16))
            setBackgroundColor(Color.WHITE)
            block()
        }
        val params = LinearLayout.LayoutParams(-1, -2)
        params.bottomMargin = dp(13)
        content.addView(panel, params)
    }

    private fun label(textValue: String, size: Float, color: Int, bold: Boolean): TextView =
        TextView(this).apply {
            text = textValue
            textSize = size
            setTextColor(color)
            if (bold) setTypeface(null, Typeface.BOLD)
            setPadding(0, dp(4), 0, dp(7))
        }

    private fun actionButton(textValue: String, action: () -> Unit): Button =
        Button(this).apply {
            text = textValue
            isAllCaps = false
            setTextColor(Color.WHITE)
            setBackgroundColor(orange)
            setOnClickListener { action() }
        }

    private fun disabledButton(textValue: String): Button =
        Button(this).apply {
            text = textValue
            isAllCaps = false
            isEnabled = false
        }

    private fun serverStatusView(): TextView {
        serverStatus = label(if (server?.isAlive == true) "● Servidor activo" else "○ Servidor detenido", 14f, ink, true)
        return serverStatus
    }

    private fun addressView(): TextView {
        addressText = label("Dirección: ${ServerForegroundService.activeAddress ?: "—"}", 13f, muted, false)
        return addressText
    }

    private fun passwordView(): TextView {
        passwordText = label("Contraseña: ${ServerForegroundService.activePassword ?: "—"}", 13f, muted, false)
        return passwordText
    }

    private fun folderView(): TextView {
        folderText = label("Carpeta: ${getSharedRoot().name ?: "Documents privado"}", 14f, ink, true)
        return folderText
    }

    private fun startServerButton(): Button {
        startButton = actionButton(if (server?.isAlive == true) "Detener servidor" else "Iniciar servidor") {
            toggleServer()
        }
        return startButton
    }

    private fun chooseFolder() {
        if (server?.isAlive == true) {
            statusServerMessage("Detén el servidor antes de cambiar la carpeta.")
            return
        }
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT_TREE).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_FOLDER)
    }

    @Deprecated("Deprecated in Android API; retained for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK || data == null) return
        if (requestCode == REQUEST_FILES) {
            val picked = linkedSetOf<Uri>()
            data.clipData?.let { clip ->
                for (index in 0 until clip.itemCount) picked.add(clip.getItemAt(index).uri)
            }
            data.data?.let { picked.add(it) }
            picked.forEach { uri ->
                try {
                    val flags = data.flags and (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                    contentResolver.takePersistableUriPermission(uri, flags)
                    if (uri !in selectedFileUris) selectedFileUris.add(uri)
                } catch (_: Exception) { }
            }
            persistSelectedFiles()
            refreshCurrentTab()
            return
        }
        if (requestCode != REQUEST_FOLDER) return
        val uri = data.data ?: return
        val flags = (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) or
            (data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
            selectedTreeUri = uri
            getPreferences(MODE_PRIVATE).edit().putString(KEY_TREE_URI, uri.toString()).apply()
            refreshCurrentTab()
        } catch (error: Exception) {
            statusServerMessage("No se pudo guardar el acceso: ${error.message ?: "error"}")
        }
    }

    private fun refreshCurrentTab() = showTab(currentTab)

    private fun chooseFiles() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(intent, REQUEST_FILES)
    }

    private fun persistSelectedFiles() {
        getPreferences(MODE_PRIVATE).edit()
            .putStringSet(KEY_FILE_URIS, selectedFileUris.map { it.toString() }.toSet())
            .apply()
    }

    private fun displayName(uri: Uri): String {
        var name = uri.lastPathSegment ?: "Archivo"
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0) name = cursor.getString(index) ?: name
                }
            }
        }
        return name
    }

    private fun getSharedRoot(): DocumentFile {
        val tree = selectedTreeUri?.let { DocumentFile.fromTreeUri(this, it) }
        if (tree != null && tree.canRead()) return tree
        val fallback = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: File(filesDir, "documents")
        if (!fallback.exists()) fallback.mkdirs()
        return DocumentFile.fromFile(fallback)
    }

    private fun toggleServer() {
        if (server?.isAlive != true &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            pendingServerStart = true
            statusServerMessage("Necesitas permitir las notificaciones para mostrar el estado permanente del servidor.")
            requestPermissions(
                arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                REQUEST_NOTIFICATIONS
            )
            return
        }
        if (server?.isAlive == true) {
            startService(Intent(this, ServerForegroundService::class.java).setAction(ServerForegroundService.ACTION_STOP))
            server = null
            refreshCurrentTab()
            return
        }
        val password = (100000 + SecureRandom().nextInt(900000)).toString()
        try {
            val newServer = LocalHttpServer(8080, getSharedRoot(), contentResolver, password, selectedFileUris.toList())
            newServer.start()
            ServerForegroundService.activeServer = newServer
            val address = "http://${findLocalIpv4()}:8080"
            ServerForegroundService.activeAddress = address
            ServerForegroundService.activePassword = password
            val serviceIntent = Intent(this, ServerForegroundService::class.java)
                .setAction(ServerForegroundService.ACTION_START)
                .putExtra(ServerForegroundService.EXTRA_ADDRESS, address)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) startForegroundService(serviceIntent)
            else startService(serviceIntent)
            server = newServer
            refreshCurrentTab()
            addressText.text = "Dirección: $address"
            passwordText.text = "Contraseña: $password"
        } catch (error: Exception) {
            ServerForegroundService.activeServer?.stop()
            ServerForegroundService.activeServer = null
            server = null
            stopService(Intent(this, ServerForegroundService::class.java))
            statusServerMessage("No se pudo iniciar: ${error.message ?: "error desconocido"}")
            refreshCurrentTab()
        }
    }

    @Deprecated("Deprecated in Android API; retained for broad Android compatibility")
    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode != REQUEST_NOTIFICATIONS) return

        val granted = grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        if (granted && pendingServerStart) {
            pendingServerStart = false
            toggleServer()
        } else if (!granted) {
            pendingServerStart = false
            statusServerMessage("Notificaciones desactivadas. Activa el permiso para ver el servidor en línea.")
            AlertDialog.Builder(this)
                .setTitle("Permiso de notificaciones")
                .setMessage("Android necesita este permiso para mostrar la notificación permanente de SolracServer. Puedes activarlo en los ajustes de la aplicación y después iniciar el servidor.")
                .setPositiveButton("Entendido", null)
                .show()
        }
    }

    private fun statusServerMessage(message: String) {
        if (::serverStatus.isInitialized) serverStatus.text = message
    }

    private fun findLocalIpv4(): String = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress ?: "127.0.0.1"
    } catch (_: Exception) { "127.0.0.1" }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    override fun onResume() {
        super.onResume()
        server = ServerForegroundService.activeServer
        if (!tunnelReceiverRegistered) {
            val filter = IntentFilter(ServerForegroundService.ACTION_TUNNEL_UPDATE)
            if (Build.VERSION.SDK_INT >= 33) {
                ContextCompat.registerReceiver(this, tunnelReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            } else {
                registerReceiver(tunnelReceiver, filter)
            }
            tunnelReceiverRegistered = true
        }
        if (::serverStatus.isInitialized && (currentTab == TAB_SITE || currentTab == TAB_LINKS)) refreshCurrentTab()
    }

    override fun onPause() {
        if (tunnelReceiverRegistered) {
            unregisterReceiver(tunnelReceiver)
            tunnelReceiverRegistered = false
        }
        super.onPause()
    }

    override fun onDestroy() {
        // El servidor pertenece al servicio en primer plano y no se detiene al cerrar esta pantalla.
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_NOTIFICATIONS = 4101
        private const val REQUEST_FOLDER = 4102
        private const val REQUEST_FILES = 4103
        private const val KEY_TREE_URI = "shared_tree_uri"
        private const val KEY_FILE_URIS = "selected_file_uris"
        private const val TAB_SITE = 0
        private const val TAB_FILES = 1
        private const val TAB_LINKS = 2
        private const val TAB_STATS = 3
        private const val TAB_SETTINGS = 4
    }
}

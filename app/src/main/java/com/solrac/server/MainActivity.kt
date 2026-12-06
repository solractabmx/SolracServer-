package com.solrac.server

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

class MainActivity : Activity() {
    private var server: LocalHttpServer? = null
    private var selectedTreeUri: Uri? = null
    private lateinit var statusText: TextView
    private lateinit var addressText: TextView
    private lateinit var passwordText: TextView
    private lateinit var folderText: TextView
    private lateinit var toggleButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        selectedTreeUri = getPreferences(MODE_PRIVATE).getString(KEY_TREE_URI, null)?.let(Uri::parse)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            gravity = Gravity.CENTER_HORIZONTAL
        }
        val title = TextView(this).apply { text = "SolracServer"; textSize = 28f }
        statusText = TextView(this).apply {
            text = "Servidor detenido"; textSize = 18f
            setPadding(0, 32, 0, 24)
        }
        folderText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 8, 0, 16)
        }
        val chooseFolderButton = Button(this).apply {
            text = "Seleccionar carpeta compartida"
            setOnClickListener { chooseFolder() }
        }
        addressText = TextView(this).apply {
            text = "Dirección: —"; textSize = 16f
            setPadding(0, 8, 0, 8)
        }
        passwordText = TextView(this).apply {
            text = "Contraseña: —"; textSize = 16f
            setPadding(0, 8, 0, 24)
        }
        toggleButton = Button(this).apply {
            text = "Iniciar servidor"
            setOnClickListener { toggleServer() }
        }
        val info = TextView(this).apply {
            text = "Elige una carpeta con el selector de Android. Los dispositivos autorizados podrán ver y descargar sus archivos desde la misma red Wi-Fi."
            textSize = 14f
            setPadding(0, 28, 0, 0)
        }
        listOf(title, statusText, folderText, chooseFolderButton, addressText, passwordText, toggleButton, info)
            .forEach { layout.addView(it) }
        setContentView(layout)
        updateFolderLabel()
    }

    private fun chooseFolder() {
        if (server?.isAlive == true) {
            statusText.text = "Detén el servidor antes de cambiar la carpeta"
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
        if (requestCode != REQUEST_FOLDER || resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        val flags = (data.flags and Intent.FLAG_GRANT_READ_URI_PERMISSION) or
            (data.flags and Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        try {
            contentResolver.takePersistableUriPermission(uri, flags)
            selectedTreeUri = uri
            getPreferences(MODE_PRIVATE).edit().putString(KEY_TREE_URI, uri.toString()).apply()
            updateFolderLabel()
            statusText.text = "Carpeta compartida seleccionada"
        } catch (error: Exception) {
            statusText.text = "No se pudo guardar el acceso: ${error.message ?: "error"}"
        }
    }

    private fun updateFolderLabel() {
        val root = selectedTreeUri?.let { DocumentFile.fromTreeUri(this, it) }
        folderText.text = "Carpeta: ${root?.name ?: "Documents privado de SolracServer"}"
    }

    private fun getSharedRoot(): DocumentFile {
        val tree = selectedTreeUri?.let { DocumentFile.fromTreeUri(this, it) }
        if (tree != null && tree.canRead()) return tree
        val fallback = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: File(filesDir, "documents")
        if (!fallback.exists()) fallback.mkdirs()
        return DocumentFile.fromFile(fallback)
    }

    private fun toggleServer() {
        if (server?.isAlive == true) {
            server?.stop()
            server = null
            statusText.text = "Servidor detenido"
            addressText.text = "Dirección: —"
            passwordText.text = "Contraseña: —"
            toggleButton.text = "Iniciar servidor"
            return
        }
        val password = (100000 + SecureRandom().nextInt(900000)).toString()
        try {
            server = LocalHttpServer(8080, getSharedRoot(), contentResolver, password).also { it.start() }
            statusText.text = "Servidor activo · Puerto 8080"
            addressText.text = "Dirección: http://${findLocalIpv4()}:8080"
            passwordText.text = "Contraseña: $password"
            toggleButton.text = "Detener servidor"
        } catch (error: Exception) {
            server = null
            statusText.text = "No se pudo iniciar: ${error.message ?: "error desconocido"}"
        }
    }

    private fun findLocalIpv4(): String = try {
        NetworkInterface.getNetworkInterfaces().toList()
            .flatMap { it.inetAddresses.toList() }
            .filterIsInstance<Inet4Address>()
            .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
            ?.hostAddress ?: "127.0.0.1"
    } catch (_: Exception) { "127.0.0.1" }

    override fun onDestroy() {
        server?.stop()
        server = null
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_FOLDER = 4102
        private const val KEY_TREE_URI = "shared_tree_uri"
    }
}

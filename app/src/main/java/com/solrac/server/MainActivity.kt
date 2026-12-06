package com.solrac.server

import android.app.Activity
import android.os.Bundle
import android.os.Environment
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.net.Inet4Address
import java.net.NetworkInterface
import java.security.SecureRandom

class MainActivity : Activity() {
    private var server: LocalHttpServer? = null
    private lateinit var statusText: TextView
    private lateinit var addressText: TextView
    private lateinit var passwordText: TextView
    private lateinit var toggleButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val documents = getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS)
            ?: filesDir.resolve("documents")
        documents.mkdirs()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(32, 48, 32, 32)
            gravity = Gravity.CENTER_HORIZONTAL
        }

        val title = TextView(this).apply {
            text = "SolracServer"
            textSize = 28f
        }
        statusText = TextView(this).apply {
            text = "Servidor detenido"
            textSize = 18f
            setPadding(0, 32, 0, 24)
        }
        addressText = TextView(this).apply {
            text = "Dirección: —"
            textSize = 16f
            setPadding(0, 8, 0, 8)
        }
        passwordText = TextView(this).apply {
            text = "Contraseña: —"
            textSize = 16f
            setPadding(0, 8, 0, 24)
        }
        toggleButton = Button(this).apply {
            text = "Iniciar servidor"
            setOnClickListener { toggleServer(documents) }
        }
        val info = TextView(this).apply {
            text = "Conecta otro dispositivo a la misma red Wi-Fi y abre la dirección indicada. " +
                "La primera versión comparte la carpeta privada Documents de SolracServer."
            textSize = 14f
            setPadding(0, 28, 0, 0)
        }

        listOf(title, statusText, addressText, passwordText, toggleButton, info).forEach {
            layout.addView(it)
        }
        setContentView(layout)
    }

    private fun toggleServer(directory: java.io.File) {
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
            server = LocalHttpServer(8080, directory, password).also { it.start() }
            val ip = findLocalIpv4()
            statusText.text = "Servidor activo · Puerto 8080"
            addressText.text = "Dirección: http://$ip:8080"
            passwordText.text = "Contraseña: $password"
            toggleButton.text = "Detener servidor"
        } catch (error: Exception) {
            server = null
            statusText.text = "No se pudo iniciar: ${error.message ?: "error desconocido"}"
        }
    }

    private fun findLocalIpv4(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && it.isSiteLocalAddress }
                ?.hostAddress ?: "127.0.0.1"
        } catch (_: Exception) {
            "127.0.0.1"
        }
    }

    override fun onDestroy() {
        server?.stop()
        server = null
        super.onDestroy()
    }
}

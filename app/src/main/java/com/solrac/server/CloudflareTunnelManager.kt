package com.solrac.server

import android.content.Context
import android.os.Build
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs a Cloudflare Quick Tunnel inside the app process.
 *
 * Cloudflare does not publish an Android build. The official Linux ARM binary is
 * downloaded on first use, checksum-verified, then patched for Android's missing
 * /etc/resolv.conf (the resolver reads the app-provided file through stdin).
 */
class CloudflareTunnelManager(
    context: Context,
    private val onStatus: (status: String, publicUrl: String?) -> Unit
) {
    private val appContext = context.applicationContext
    private val stopped = AtomicBoolean(false)

    @Volatile
    private var process: Process? = null

    @Volatile
    private var worker: Thread? = null

    @Volatile
    var publicUrl: String? = null
        private set

    @Volatile
    var status: String = "Desconectado"
        private set

    fun start() {
        if (worker?.isAlive == true) return
        stopped.set(false)
        worker = Thread({ runTunnel() }, "SolracServer-Cloudflare").apply {
            name = "SolracServer-Cloudflare"
            start()
        }
    }

    fun stop() {
        stopped.set(true)
        process?.destroy()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching { process?.destroyForcibly() }
        }
        process = null
        publicUrl = null
        publish("Detenido", null)
    }

    private fun runTunnel() {
        try {
            publish("Preparando Cloudflare…", null)
            val binary = ensureBinary()
            if (stopped.get()) return

            val resolver = File(appContext.filesDir, "cloudflare-resolv.conf")
            resolver.writeText("nameserver 1.1.1.1\nnameserver 8.8.8.8\n")

            publish("Conectando con Cloudflare…", null)
            val command = listOf(
                binary.absolutePath,
                "tunnel",
                "--no-autoupdate",
                "--protocol", "http2",
                "--edge-ip-version", "4",
                "--url", "http://127.0.0.1:8080"
            )
            val builder = ProcessBuilder(command)
                .redirectErrorStream(true)
                .redirectInput(resolver)
            builder.environment()["GODEBUG"] = "netdns=go"
            process = builder.start()

            val urlPattern = Regex("https://[a-zA-Z0-9-]+\\.trycloudflare\\.com")
            process?.inputStream?.bufferedReader()?.use { reader ->
                while (!stopped.get()) {
                    val line = reader.readLine() ?: break
                    val match = urlPattern.find(line)?.value
                    if (match != null && publicUrl == null) {
                        publicUrl = match
                        publish("Conectado", match)
                    } else if (line.contains("Registered tunnel connection", ignoreCase = true) && publicUrl != null) {
                        publish("Conectado", publicUrl)
                    }
                }
            }
            val exit = runCatching { process?.waitFor() ?: -1 }.getOrDefault(-1)
            process = null
            if (!stopped.get()) {
                publish("Túnel desconectado (código $exit)", null)
            }
        } catch (error: Exception) {
            if (!stopped.get()) publish("Error Cloudflare: ${error.message ?: "no se pudo iniciar"}", null)
        }
    }

    private fun ensureBinary(): File {
        val abi = Build.SUPPORTED_ABIS.firstOrNull()
        val asset: String
        val expectedSha256: String
        when (abi) {
            "arm64-v8a" -> {
                asset = "cloudflared-linux-arm64"
                expectedSha256 = "113022beb797eb4bb1fa4a32f451aac7ea013dbfad1a55ee22b59c424bf2d373"
            }
            "armeabi-v7a" -> {
                asset = "cloudflared-linux-arm"
                expectedSha256 = "df03c66aee487f6b4e51329ae170eb1179ccfd967bf0bca9e992966bc36a04a0"
            }
            else -> throw IllegalStateException("Arquitectura no compatible: ${abi ?: "desconocida"}. Se requiere ARM64 o ARMv7.")
        }

        val version = "2026.12.0"
        val destination = File(appContext.filesDir, "cloudflared-$version-$asset")
        if (destination.exists() && destination.canExecute()) return destination

        val temp = File(appContext.cacheDir, "cloudflared-download.tmp")
        val downloadUrl = "https://github.com/cloudflare/cloudflared/releases/download/$version/$asset"
        val connection = (URL(downloadUrl).openConnection() as HttpURLConnection).apply {
            connectTimeout = 20000
            readTimeout = 60000
            requestMethod = "GET"
            setRequestProperty("User-Agent", "SolracServer/0.6.7")
        }
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                throw IllegalStateException("Descarga de Cloudflare falló: HTTP ${connection.responseCode}")
            }
            connection.inputStream.use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
        } finally {
            connection.disconnect()
        }

        val actualHash = sha256(temp)
        if (!actualHash.equals(expectedSha256, ignoreCase = true)) {
            temp.delete()
            throw SecurityException("La verificación SHA-256 del ejecutable falló.")
        }

        val bytes = temp.readBytes()
        val target = "/etc/resolv.conf".toByteArray(Charsets.US_ASCII)
        val replacement = "//proc/self/fd/0".toByteArray(Charsets.US_ASCII)
        if (target.size != replacement.size) {
            temp.delete()
            throw IllegalStateException("No se pudo preparar el ejecutable para Android.")
        }
        var patches = 0
        var index = 0
        while (index <= bytes.size - target.size) {
            var match = true
            for (offset in target.indices) {
                if (bytes[index + offset] != target[offset]) {
                    match = false
                    break
                }
            }
            if (match) {
                for (offset in replacement.indices) bytes[index + offset] = replacement[offset]
                patches++
                index += target.size
            } else {
                index++
            }
        }
        if (patches == 0) {
            temp.delete()
            throw IllegalStateException("El ejecutable no contiene la ruta DNS esperada; se canceló por seguridad.")
        }

        destination.writeBytes(bytes)
        temp.delete()
        if (!destination.setExecutable(true, true)) {
            destination.delete()
            throw IllegalStateException("Android no permitió ejecutar cloudflared.")
        }
        return destination
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(32 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count < 0) break
                digest.update(buffer, 0, count)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun publish(newStatus: String, url: String?) {
        status = newStatus
        publicUrl = url
        onStatus(newStatus, url)
    }
}

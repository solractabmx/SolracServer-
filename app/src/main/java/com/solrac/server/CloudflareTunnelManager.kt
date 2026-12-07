package com.solrac.server

import android.content.Context
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the Cloudflare Quick Tunnel executable packaged as an Android native
 * library. Android blocks execution from ordinary app data folders, so the
 * binary is extracted by the package manager into nativeLibraryDir.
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
            start()
        }
    }

    fun stop() {
        stopped.set(true)
        process?.destroy()
        runCatching { process?.destroyForcibly() }
        process = null
        publicUrl = null
        publish("Detenido", null)
    }

    private fun runTunnel() {
        try {
            publish("Preparando Cloudflare…", null)

            val nativeDir = File(appContext.applicationInfo.nativeLibraryDir)
            val binary = sequenceOf(
                File(nativeDir, "libcloudflared.so"),
                File(appContext.applicationInfo.dataDir, "lib/libcloudflared.so")
            ).firstOrNull { it.isFile && it.length() > 1024L }

            if (binary == null) {
                val files = nativeDir.listFiles()?.joinToString { it.name } ?: "(vacío o inaccesible)"
                val abis = android.os.Build.SUPPORTED_ABIS.joinToString()
                throw IllegalStateException(
                    "No se encontró el ejecutable. ABI: $abis. Carpeta nativa: ${nativeDir.absolutePath}. Archivos detectados: $files. Comprueba que Gradle haya empaquetado jniLibs y reinstala el APK."
                )
            }
            if (!binary.canExecute()) {
                throw IllegalStateException(
                    "Android extrajo cloudflared, pero no concedió permiso de ejecución."
                )
            }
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
            if (!stopped.get()) publish("Túnel desconectado (código $exit)", null)
        } catch (error: Exception) {
            if (!stopped.get()) {
                publish("Error Cloudflare: ${error.message ?: "no se pudo iniciar"}", null)
            }
        }
    }

    private fun publish(newStatus: String, url: String?) {
        status = newStatus
        publicUrl = url
        onStatus(newStatus, url)
    }
}
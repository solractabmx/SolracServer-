package com.solrac.server

import android.content.Context
import com.ngrok.Forwarder
import com.ngrok.Session
import java.net.URL
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the ngrok Java agent SDK in-process. The Android ARM64 JNI library is
 * packaged as libngrok_java.so by the repository's GitHub Actions build.
 */
class NgrokTunnelManager(
    context: Context,
    private val onStatus: (status: String, publicUrl: String?) -> Unit
) {
    private val appContext = context.applicationContext
    private val stopped = AtomicBoolean(false)

    @Volatile private var worker: Thread? = null
    @Volatile private var session: Session? = null
    @Volatile private var forwarder: Forwarder.Endpoint? = null

    @Volatile var publicUrl: String? = null
        private set

    @Volatile var status: String = "Desconectado"
        private set

    fun start(authtoken: String) {
        if (authtoken.isBlank()) {
            publish("Configura tu Authtoken de ngrok en Ajustes.", null)
            return
        }
        if (worker?.isAlive == true) return
        stopped.set(false)
        worker = Thread({ runTunnel(authtoken) }, "SolracServer-ngrok").apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        stopped.set(true)
        runCatching { forwarder?.close() }
        runCatching { session?.close() }
        forwarder = null
        session = null
        publicUrl = null
        publish("Detenido", null)
    }

    private fun runTunnel(authtoken: String) {
        try {
            publish("Preparando ngrok…", null)
            // The custom Android build returns JNI_VERSION_1_6, accepted by Android ART.
            System.loadLibrary("ngrok_java")
            if (stopped.get()) return

            publish("Conectando con ngrok…", null)
            val activeSession = Session.connect(Session.withAuthtoken(authtoken))
            session = activeSession
            if (stopped.get()) {
                activeSession.close()
                return
            }

            val activeForwarder = activeSession.httpEndpoint()
                .forward(URL("http://127.0.0.1:8080"))
            forwarder = activeForwarder
            val url = activeForwarder.url
            publicUrl = url
            publish("Conectado", url)

            // This call blocks until the endpoint is closed.
            activeForwarder.join()
            if (!stopped.get()) publish("Túnel desconectado.", null)
        } catch (error: Throwable) {
            if (!stopped.get()) {
                val detail = error.message?.take(180)?.replace(Regex("[\\r\\n]"), " ")
                    ?: error.javaClass.simpleName
                publish("Error ngrok: $detail", null)
            }
        } finally {
            runCatching { forwarder?.close() }
            runCatching { session?.close() }
            forwarder = null
            session = null
        }
    }

    private fun publish(newStatus: String, url: String?) {
        status = newStatus
        publicUrl = url
        onStatus(newStatus, url)
    }
}

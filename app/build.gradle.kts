import java.io.File
import java.net.URL
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val cloudflaredVersion = "2026.12.0"
val generatedCloudflaredDir = layout.buildDirectory.dir("generated/cloudflared/jniLibs")

android {
    namespace = "com.solrac.server"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.solrac.server"
        minSdk = 24
        targetSdk = 35
        versionCode = 14
        versionName = "0.6.8"
    }

    sourceSets.getByName("main").jniLibs.srcDir(generatedCloudflaredDir)

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions { jvmTarget = "17" }
}

val prepareCloudflared by tasks.registering {
    val outputDirectory = generatedCloudflaredDir
    outputs.dir(outputDirectory)

    doLast {
        val assets = listOf(
            Triple(
                "arm64-v8a",
                "cloudflared-linux-arm64",
                "113022beb797eb4bb1fa4a32f451aac7ea013dbfad1a55ee22b59c424bf2d373"
            ),
            Triple(
                "armeabi-v7a",
                "cloudflared-linux-arm",
                "df03c66aee487f6b4e51329ae170eb1179ccfd967bf0bca9e992966bc36a04a0"
            )
        )

        val root = outputDirectory.get().asFile
        assets.forEach { (abi, asset, expectedHash) ->
            val destination = File(root, "$abi/libcloudflared.so")
            if (destination.exists() && destination.length() > 0L) {
                destination.delete()
            }
            destination.parentFile?.mkdirs()

            val downloadUrl = "https://github.com/cloudflare/cloudflared/releases/download/$cloudflaredVersion/$asset"
            val temp = File(destination.parentFile, "${destination.name}.download")
            URL(downloadUrl).openConnection().apply {
                connectTimeout = 20000
                readTimeout = 120000
            }.getInputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }

            val digest = MessageDigest.getInstance("SHA-256")
            val actualHash = temp.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            check(actualHash.equals(expectedHash, ignoreCase = true)) {
                "SHA-256 no válido para $asset. Se canceló la preparación de Cloudflare."
            }

            val bytes = temp.readBytes()
            val target = "/etc/resolv.conf".toByteArray(Charsets.US_ASCII)
            val replacement = "//proc/self/fd/0".toByteArray(Charsets.US_ASCII)
            check(target.size == replacement.size) { "Longitud de parche DNS no válida." }

            var patched = 0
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
                    patched++
                    index += target.size
                } else {
                    index++
                }
            }
            check(patched > 0) { "No se encontró la ruta DNS esperada dentro de $asset." }
            destination.writeBytes(bytes)
            destination.setExecutable(true, false)
            temp.delete()
        }
    }
}

tasks.named("preBuild").configure {
    dependsOn(prepareCloudflared)
}

dependencies {
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.core:core-ktx:1.15.0")
}
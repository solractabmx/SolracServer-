import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import java.io.File
import java.net.URL
import java.security.MessageDigest

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

val ngrokSdkVersion = "1.2.0-SNAPSHOT"
val ngrokGeneratedDir = layout.buildDirectory.dir("generated/ngrok")
val ngrokNativeDir = ngrokGeneratedDir.map { it.dir("jniLibs") }
val ngrokJarFile = ngrokGeneratedDir.map { it.file("ngrok-java-$ngrokSdkVersion.jar") }
val ngrokJar = ngrokJarFile.get().asFile

android {
    namespace = "com.solrac.server"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.solrac.server"
        minSdk = 24
        targetSdk = 35
        versionCode = 16
        versionName = "0.7.0"
    }

    sourceSets.getByName("main").jniLibs.srcDir(ngrokNativeDir)

    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions { jvmTarget = "17" }
}

val prepareNgrokSdk by tasks.registering {
    val outputDirectory = ngrokGeneratedDir
    outputs.dir(outputDirectory)

    doLast {
        val root = outputDirectory.get().asFile
        val nativeDirectory = File(root, "jniLibs/arm64-v8a")
        nativeDirectory.mkdirs()
        root.mkdirs()

        fun downloadVerified(name: String, destination: File) {
            val base = "https://github.com/solractabmx/SolracServer-/releases/download/ngrok-android-native-v1/"
            val temp = File(destination.parentFile, "${destination.name}.download")
            URL(base + name).openConnection().apply {
                connectTimeout = 20000
                readTimeout = 120000
                setRequestProperty("User-Agent", "SolracServer-Android")
            }.getInputStream().use { input ->
                temp.outputStream().use { output -> input.copyTo(output) }
            }
            val expected = URL(base + "$name.sha256").openConnection().getInputStream()
                .bufferedReader().use { it.readText().trim().substringBefore(" ") }
            val digest = MessageDigest.getInstance("SHA-256")
            val actual = temp.inputStream().use { input ->
                val buffer = ByteArray(32 * 1024)
                while (true) {
                    val count = input.read(buffer)
                    if (count < 0) break
                    digest.update(buffer, 0, count)
                }
                digest.digest().joinToString("") { "%02x".format(it) }
            }
            check(actual.equals(expected, ignoreCase = true)) {
                "La verificación SHA-256 falló para $name. Vuelve a ejecutar la compilación."
            }
            if (destination.exists()) destination.delete()
            check(temp.renameTo(destination)) { "No se pudo instalar $name en el directorio de compilación." }
        }

        downloadVerified("ngrok-java-$ngrokSdkVersion.jar", ngrokJarFile.get().asFile)
        downloadVerified("libngrok_java.so", File(nativeDirectory, "libngrok_java.so"))
    }
}

tasks.named("preBuild").configure {
    dependsOn(prepareNgrokSdk)
}

// CodeAssist and some Android build frontends do not always propagate preBuild
// ordering to Kotlin compilation. Make the generated SDK an explicit prerequisite.
tasks.withType<KotlinCompile>().configureEach {
    dependsOn(prepareNgrokSdk)
}

tasks.withType<JavaCompile>().configureEach {
    dependsOn(prepareNgrokSdk)
}

dependencies {
    implementation(files(ngrokJar))
    implementation("org.nanohttpd:nanohttpd:2.3.1")
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.core:core-ktx:1.15.0")
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
}

# SolracServer

Servidor HTTP local para Android, desarrollado principalmente en Kotlin.

## Primera versión (0.1.0)

- Inicia y detiene un servidor HTTP en el puerto 8080.
- Muestra la dirección local y una contraseña temporal de seis dígitos.
- Permite entrar desde otro dispositivo conectado a la misma red Wi-Fi.
- Muestra y permite descargar archivos de la carpeta privada Documents de la aplicación.
- No requiere permisos amplios de almacenamiento.

## Compilar

Abre el repositorio como proyecto Android en Android Studio o CodeAssist y sincroniza Gradle.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Uso

1. Instala y abre la aplicación.
2. Pulsa **Iniciar servidor**.
3. Desde otro dispositivo en la misma Wi-Fi, abre la dirección mostrada.
4. Introduce la contraseña temporal que aparece en la aplicación.

La primera versión comparte únicamente la carpeta privada de documentos de SolracServer. La carga de archivos, selección de carpetas mediante el selector del sistema, ejecución en segundo plano y acceso remoto seguro se implementarán en siguientes etapas.

**Importante:** esta versión usa HTTP sin cifrado y está pensada únicamente para una red local de confianza. No la expongas directamente a Internet.

# SolracServer

Servidor de archivos local para Android, desarrollado principalmente en Kotlin.

## Versión 0.3.0

- Servidor HTTP local en el puerto 8080.
- Contraseña temporal de seis dígitos para entrar al panel.
- Selector de carpetas del sistema Android (Storage Access Framework).
- Guarda el permiso de lectura de la carpeta seleccionada para reutilizarlo después de cerrar la app.
- Explorador web con navegación por subcarpetas.
- Ordena primero las carpetas y muestra el tamaño de los archivos.
- Permite descargar archivos de cualquier subcarpeta dentro de la carpeta compartida.
- Si no eliges una carpeta, utiliza Documents privado de SolracServer.

## Compilar y probar

Abre el repositorio en CodeAssist o Android Studio y sincroniza Gradle. Instala la nueva versión, pulsa **Seleccionar carpeta compartida**, concede acceso a una carpeta de prueba y después inicia el servidor. Desde otro dispositivo en la misma Wi-Fi abre la dirección mostrada e introduce la contraseña. Prueba entrar a varias subcarpetas y descargar un archivo.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Seguridad

Esta versión utiliza HTTP sin cifrado y está pensada para redes locales de confianza. No publiques el puerto directamente en Internet. El acceso remoto mediante Cloudflare Tunnel u otro túnel se agregará en una fase posterior, con autenticación y controles adicionales. El panel web sigue siendo de solo lectura: no permite subir, borrar ni modificar archivos.

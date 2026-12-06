# SolracServer

Servidor de archivos local para Android, desarrollado principalmente en Kotlin.

## Versión 0.6.0

- Interfaz con cinco secciones: Sitio, Archivos, Enlaces, Estadísticas y Ajustes.
- Selector de carpetas y selector múltiple de archivos de Android.
- Permisos persistentes para los archivos seleccionados.
- Servidor HTTP local con contraseña de acceso al panel.
- Explorador web con navegación por subcarpetas y descarga de archivos.
- Generación de enlaces individuales con identificadores UUID aleatorios para los archivos seleccionados.
- Enlaces individuales descargables sin iniciar sesión; el acceso se concede únicamente a quien tenga el identificador.
- Sección Enlaces de la app muestra los enlaces activos y permite copiarlos.
- El panel web muestra los enlaces individuales y métricas básicas de descargas y bytes transferidos.

## Limitaciones actuales

- Los enlaces se generan al iniciar el servidor y dejan de funcionar al detenerlo o reiniciarlo.
- Los enlaces son URLs de red local; todavía no son públicos desde Internet.
- No hay revocación individual ni persistencia de enlaces después de reiniciar.
- No hay carga desde navegador ni eliminación de archivos.
- Las métricas viven en memoria y se reinician al detener el servidor.
- La sección Sitio todavía no publica una web HTML5.
- Cloudflare Tunnel y proveedores alternativos todavía no están integrados.
- La sección Ajustes todavía no aplica cambios de idioma o tema.

## Compilar y probar

Abre el repositorio en CodeAssist o Android Studio, sincroniza Gradle y compila. Selecciona algunos archivos individuales, inicia el servidor y abre la sección **Enlaces**. Copia un enlace y ábrelo desde otro dispositivo conectado a la misma red Wi-Fi. Comprueba que descarga el archivo.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Seguridad

El servidor usa HTTP sin cifrado y está pensado únicamente para redes locales de confianza. Los enlaces individuales son secretos tipo bearer: cualquier persona que obtenga uno puede descargar el archivo mientras el servidor siga activo. No publiques el puerto 8080 ni habilites un túnel público todavía. Antes de publicar en Internet añadiremos HTTPS, expiración/revocación, controles de abuso y autenticación adecuada.

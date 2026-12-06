# SolracServer

Servidor de archivos local para Android, desarrollado principalmente en Kotlin.

## Versión 0.6.2

- Interfaz con cinco secciones: Sitio, Archivos, Enlaces, Estadísticas y Ajustes.
- Selector de carpetas y selector múltiple de archivos de Android.
- Permisos persistentes para archivos seleccionados.
- Servidor HTTP local con contraseña para el panel privado.
- Explorador web con navegación por subcarpetas y descarga de archivos.
- Enlaces individuales con identificadores aleatorios para archivos seleccionados.
- Sección Enlaces: muestra enlaces activos, permite copiarlos y revocarlos individualmente.
- Revocar un enlace invalida su URL inmediatamente sin borrar el archivo original.
- Sección Estadísticas: muestra visitas a enlaces, descargas iniciadas, bytes estimados transferidos y enlaces activos.
- Botón para actualizar las estadísticas manualmente.

## Limitaciones actuales

- Los enlaces se generan al iniciar el servidor y dejan de funcionar al detenerlo o reiniciarlo.
- Los enlaces solo funcionan dentro de la red local; todavía no son públicos desde Internet.
- Las estadísticas son de la sesión actual y se reinician al detener el servidor.
- Los bytes transferidos se estiman con el tamaño declarado del archivo; no son una medición exacta del tráfico completado.
- No hay carga desde navegador ni eliminación de archivos.
- La sección Sitio todavía no publica una web HTML5.
- Cloudflare Tunnel y proveedores alternativos todavía no están integrados.
- La sección Ajustes todavía no aplica cambios de idioma o tema.

## Compilar y probar

Abre el repositorio en CodeAssist o Android Studio, sincroniza Gradle y compila. Selecciona archivos individuales, inicia el servidor, abre **Enlaces**, copia una URL y ábrela desde otro dispositivo en la misma Wi-Fi. Comprueba que la descarga funciona, revoca el enlace y confirma que deja de estar disponible. En **Estadísticas**, actualiza los contadores después de probar una descarga.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Seguridad

El servidor usa HTTP sin cifrado y está pensado únicamente para redes locales de confianza. Los enlaces individuales son secretos tipo bearer: cualquier persona que obtenga uno puede descargar el archivo mientras siga activo. No publiques el puerto 8080 ni habilites un túnel público todavía. Antes de publicar en Internet añadiremos HTTPS, expiración, autenticación adecuada y controles de abuso.

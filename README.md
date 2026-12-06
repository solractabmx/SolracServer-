# SolracServer

Servidor de archivos y sitio web local para Android, desarrollado principalmente en Kotlin.

## Versión 0.4.0

- Interfaz reorganizada en cinco secciones: Sitio, Archivos, Enlaces, Estadísticas y Ajustes.
- Barra de navegación inferior.
- Selector de carpetas Android conservado.
- Inicio y detención del servidor local desde la sección Sitio.
- Explorador web con navegación por subcarpetas y descarga de archivos.
- Las secciones de publicación pública, enlaces, estadísticas avanzadas y personalización están preparadas como interfaz, pero sus funciones todavía están pendientes.

## Compilar y probar

Abre el repositorio en CodeAssist o Android Studio, sincroniza Gradle y compila. Instala la app, navega por las cinco pestañas y prueba seleccionar una carpeta e iniciar/detener el servidor desde Sitio.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Seguridad y funciones pendientes

Esta versión utiliza HTTP sin cifrado y está pensada para redes locales de confianza. No publiques el puerto directamente en Internet. La interfaz de túneles públicos, creación de sitios HTML5, enlaces individuales, carga/eliminación de archivos, métricas y ajustes de idioma/tema aún no tienen backend funcional. Se implementarán por etapas con autenticación y controles de acceso antes de habilitar exposición pública.

# SolracServer

Servidor de archivos y sitio web local para Android, desarrollado principalmente en Kotlin.

## Versión 0.5.0

- Interfaz con cinco secciones: Sitio, Archivos, Enlaces, Estadísticas y Ajustes.
- Barra de navegación inferior.
- Selector de carpetas Android con permiso persistente.
- Selector de múltiples archivos individuales mediante el selector oficial de Android.
- Guarda las URI seleccionadas para conservar la selección al cerrar y volver a abrir la app.
- Inicio y detención del servidor local desde la sección Sitio.
- Explorador web con navegación por subcarpetas y descarga de archivos de la carpeta compartida.

## Funciones en desarrollo

- Publicar un sitio HTML5 desde una carpeta seleccionada.
- Crear enlaces individuales de descarga y revocarlos.
- Carga de archivos desde el navegador.
- Eliminar y administrar archivos con confirmación.
- Estadísticas persistentes de visitas, descargas y tráfico.
- Ajustes funcionales de idioma, tema y opciones técnicas.
- Integración de túneles remotos (Cloudflare Tunnel u otro proveedor).

## Compilar y probar

Abre el repositorio en CodeAssist o Android Studio, sincroniza Gradle y compila. En la pestaña Archivos, prueba **Seleccionar archivos**, elige varios documentos y comprueba que la selección se conserva al cerrar y abrir la app.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Seguridad

El servidor actual utiliza HTTP sin cifrado y está pensado para redes locales de confianza. No publiques el puerto directamente en Internet. El selector de archivos ya guarda referencias persistentes, pero todavía no crea enlaces públicos individuales. La exposición remota se habilitará solo después de incorporar autenticación, revocación de enlaces y controles de acceso.

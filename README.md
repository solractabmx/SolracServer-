# SolracServer

Servidor de archivos local para Android, desarrollado principalmente en Kotlin.

## Versión 0.6.6

- Interfaz con cinco secciones: Sitio, Archivos, Enlaces, Estadísticas y Ajustes.
- Selector de carpetas y selector múltiple de archivos de Android.
- Servidor HTTP local con contraseña para el panel privado.
- Explorador web con navegación por subcarpetas y descarga de archivos.
- Administrador de archivos desde el panel web: crear carpetas, renombrar, mover archivos entre carpetas y eliminar elementos.
- Notificación persistente «SolracServer · EN LÍNEA» con dirección local y acción para detener el servidor.
- Servicio Android en primer plano para mantener el servidor activo al salir de la pantalla principal. Las acciones requieren sesión autenticada y respetan los permisos del proveedor Android.
- El movimiento de archivos copia el contenido al destino y después elimina el original; si falla la copia, se conserva el original. En esta versión no se mueven carpetas.
- Carga de archivos desde el panel web mediante formulario multipart autenticado.
- Los archivos se guardan en la carpeta compartida seleccionada; si no permite escritura, la carga informa el error.
- Evita sobrescribir archivos: genera un nombre alternativo cuando ya existe uno igual.
- Enlaces individuales con identificadores aleatorios, copia y revocación.
- Estadísticas de sesión: visitas, descargas iniciadas, bytes estimados y enlaces activos.

## Limitaciones actuales

- La administración de archivos se realiza desde el panel web; la selección múltiple solo elimina archivos y carpetas vacías. No hay eliminación recursiva ni movimiento de carpetas.

- La carga desde navegador está implementada para un archivo por envío y todavía no tiene barra de progreso.
- El servicio en primer plano mantiene el servidor mientras Android conserve el proceso; no garantiza ejecución tras un reinicio del teléfono o cierre forzado de la app.
- Los enlaces se generan al iniciar el servidor y dejan de funcionar al detenerlo o reiniciarlo.
- Los enlaces solo funcionan dentro de la red local; todavía no son públicos desde Internet.
- Las estadísticas se reinician al detener el servidor.
- La sección Sitio todavía no publica una web HTML5.
- Cloudflare Tunnel y proveedores alternativos todavía no están integrados.
- Los ajustes de idioma y tema todavía no son funcionales.

## Probar la carga

1. Abre el proyecto en CodeAssist o Android Studio, sincroniza Gradle y compila.
2. Inicia SolracServer y anota la dirección local y el PIN.
3. Desde otro dispositivo conectado a la misma Wi-Fi, abre la dirección local e inicia sesión.
4. Usa el formulario **Subir archivo** del panel web.
5. Comprueba que el archivo aparezca en el explorador.

La carpeta compartida debe permitir escritura. Si Android concedió acceso de solo lectura, selecciona otra carpeta con permiso de escritura.

- Paquete: `com.solrac.server`
- SDK mínimo: Android 7.0 (API 24)
- SDK de compilación: 35
- Lenguaje: Kotlin
- Servidor HTTP: NanoHTTPD

## Seguridad

El servidor usa HTTP sin cifrado y está pensado únicamente para redes locales de confianza. No publiques el puerto 8080 ni habilites un túnel público todavía. La carga de archivos está protegida por la sesión del panel, pero antes de exponerla a Internet se deben añadir HTTPS, límites de tamaño, protección contra abuso y autenticación reforzada.

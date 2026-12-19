# Plan de migración a aplicación Android nativa

Este documento resume el análisis del repositorio original y define cómo se
convierte OF Downloader en una APK independiente (sin Termux ni scripts).

## 1. Análisis del proyecto original

| Pieza | Ubicación | Qué hace hoy | Reutilizable en Android |
|---|---|---|---|
| CLI de escritorio/Termux | `ofbackup_cli.py` (3 372 líneas) | Menú terminal `of`; lanza el motor OF-Scraper como subproceso; gestiona credenciales, cola de Drive, diagnóstico y actualizaciones. | Solo la lógica de validación de credenciales y de formato (`ofbackup-auth`). El resto depende de la terminal y de subprocesos. |
| Motor de descarga | `ofscraper==3.14.7` (pip) | Descarga completa de perfiles, con pausa y reanudación de procesos. | No directamente: requiere Python. Se sustituye por un cliente nativo (ver §3). |
| Motor nativo iOS | `ios/of_ios/` (stdlib de Python) | Cliente HTTPS con firma de peticiones por reglas dinámicas, listado de suscripciones, perfiles, publicaciones y descarga de medios directos. Omite contenido bloqueado y DRM. | **Sí, es la base del motor Android**: se porta a Kotlin con la misma lógica de firma y de omisión. |
| Receptor LAN de cookies | `ofbackup_cli.py` (`receive_credentials_locally`) | Servidor HTTP en la red local que recibe la cookie desde la extensión. | No se incluye en la APK: eleva la superficie de ataque. La conexión se hace solo dentro de la app. |
| Dashboard web | `backend/web_dashboard.py`, `web/` | Panel en `127.0.0.1` con token. | No aplica: la app ya es la interfaz. |
| Prototipo Android | `android/` (Java, WebView) | Login dentro de un WebView propio, filtro de hosts, exportación de `OFBackup-auth.json`. | **Sí**: su flujo de login y su lista de hosts permitidos se portan a Kotlin. |
| Drive | `rclone` (CLI) | Sube archivos nuevos a Google Drive. | No en esta entrega (ver §6). |
| Pruebas / CI | `tests/`, `.github/workflows/ci.yml` | `unittest` para el CLI y el dashboard. | Se mantienen; la app Android tiene sus pruebas JVM en `android/src/test`. |

Credenciales que maneja el proyecto: `sess`, `auth_id`, `x-bc`, `user_agent`
(validación en `_validate_auth_values`, límites de longitud en
`ios/of_ios/config.py`). Nunca deben mostrarse ni registrarse.

## 2. Decisiones

1. **Motor nativo en Kotlin, no Python embebido.** Chaquopy o similar
   añadiría decenas de MB, un runtime de Python y su propio ciclo de
   actualizaciones. El motor iOS demuestra que el flujo completo cabe en la
   librería estándar de la plataforma (`HttpURLConnection`).
2. **Login en un WebView propio.** Es el mecanismo de autenticación autorizado
   del proyecto. Se mantiene, con el filtro de hosts del prototipo y sin leer
   cookies de otros navegadores o apps.
3. **Credenciales cifradas.** Cada valor se guarda con AES-256-GCM usando una
   clave no exportable del Android Keystore. Si el dispositivo tiene
   biometría, la clave puede exigir autenticación biométrica.
4. **Dos contraseñas independientes.** Una para entrar en la app y otra para
   la galería. Ambas se guardan como PBKDF2-HMAC-SHA256 con sal propia.
5. **Descargas en segundo plano con WorkManager** y notificación de servicio en
   primer plano. Pausar guarda el estado y detiene el trabajo; reanudar omite
   los archivos ya descargados.
6. **Almacenamiento privado.** Los medios se guardan en el almacenamiento
   interno de la app (`filesDir/media`), fuera de MediaStore y de la vista de
   otras apps.
7. **Metadatos en Room.** La galería se indexa desde Room. Cada archivo guarda
   creador, identificador de medio, tipo, fecha de publicación, fecha de
   descarga, tamaño y duración. Un índice único (creador, medio) evita duplicados.

## 3. Motor de descargas

Se porta `ios/of_ios/api.py` y `ios/of_ios/media.py`:

- Firma de peticiones con reglas dinámicas (`sign`, `time`, `app-token`), con
  las mismas validaciones de rango y tamaño.
- Endpoints: `users/me`, `subscriptions/subscribes`, `users/{usuario}`,
  `posts/{id}` y las categorías de publicaciones (timeline, archivados,
  streams).
- Medios: se descargan solo URLs directas accesibles para la cuenta. Se omiten
  contenido bloqueado (`canView`, `isLocked`), DRM y listas `.m3u8`/`.mpd`,
  igual que en el motor iOS. **No se añade ningún mecanismo para eludir
  restricciones.**

## 4. Arquitectura de módulos

Todo queda en `android/src/main/java/com/tacosandtypescript/ofdownloader/`:

```text
(raíz)        OfDownloaderApp, AppContainer, MainActivity (FLAG_SECURE)
security/     Keystore (AES-GCM), PBKDF2, bloqueo por intentos, galería, biometría
auth/         Hosts permitidos, validación y captura de la sesión, almacenamiento cifrado
engine/       Cliente firmado, reglas de firma, descarga de medios, WorkManager
data/         Room: trabajos de descarga y metadatos de archivos
gallery/      Nombres de archivo, orden, búsqueda, repositorio de la galería
settings/     Preferencias (bloqueo automático, tipo de contenido)
ui/           Navegación (AppRoot), componentes comunes, tema oscuro, biometría
ui/screens/   Pantallas Compose: bloqueo, panel, conexión, descargas, galería,
              visor, ajustes
```

Cada módulo expone una interfaz pequeña; la UI no toca Keystore, HTTP ni SQL
directamente.

## 5. Correspondencia con el proyecto original

| Función original | En la app |
|---|---|
| `of` → Cargar cookie / importar JSON | Conectar cuenta (WebView) |
| `of probar` | Comprobación de sesión al conectar (`users/me`) |
| `of perfiles` | Pestaña Descargas → suscripciones activas |
| `of usuario` / perfil por enlace | Buscar creador por usuario o enlace |
| `of publicacion` | Descargar publicación por enlace o ID |
| Descarga de perfil completo | Descargar todo el contenido del creador |
| Pausar / reanudar (P / R) | Pausar y reanudar en la lista de descargas |
| Carpeta de descargas | Galería privada y ajustes de almacenamiento |
| `of drive …` | **Pendiente** (ver §6) |
| Diagnóstico | Panel → estado de la cuenta; ninguna credencial se muestra |
| Actualizar app | Actualización normal con APK nueva |

## 6. Fuera de alcance en esta entrega

- **Google Drive.** `rclone` es un binario de escritorio y no puede ejecutarse
  dentro de la APK. Una integración nativa exige un cliente OAuth de Google
  Cloud propio, que no existe en el repositorio. Queda como tarea aparte.
- **Ubicación de almacenamiento elegible.** Se usa el almacenamiento interno
  de la app. Una carpeta SAF elegida por el usuario queda pendiente.
- **Firma para publicar.** La APK debug se firma con la clave de depuración.
  Publicarla exige un keystore propio, que no se incluye en el repositorio.

## 7. Riesgos

- **Reglas de firma de terceros.** El motor descarga reglas de dos
  repositorios de GitHub. Se validan (tamaño, rangos, longitudes), pero una
  regla incorrecta solo rompe las peticiones; no ejecuta código. Conviene
  fijar una copia empaquetada en la APK.
- **Cambios en la API de OnlyFans.** Cualquier cambio puede romper el listado
  o los medios. Es el mismo riesgo que ya tiene el motor iOS.
- **Uso dentro de las condiciones.** La app solo accede al contenido que la
  cuenta conectada ya puede ver. Los términos de OnlyFans y los derechos de
  los creadores siguen aplicando, y el README lo advierte.
- **Login con Google en WebView.** Google puede rechazar WebViews. `ConnectScreen`
  quita las marcas de WebView del User-Agent y solo navega por hosts de inicio de
  sesión; esto no está verificado en un dispositivo.

## 8. Verificación

Resultados de esta entrega:

- `./gradlew testUnlockCheckUnitTest`: 39 pruebas JVM (contraseñas, bloqueo por
  intentos, hosts permitidos, validación de sesión, firma de peticiones frente a
  una referencia calculada con `ios/of_ios/api.py`, paginación, orden y búsqueda
  de la galería, nombres de archivo). Todas pasan.
- `./gradlew assembleDebug`: APK debug generado (`of-downloader-android-debug.apk`).
- `python3 -m unittest discover -s tests`: 187 pruebas del proyecto original, todas
  pasan. Una prueba (`test_el_app_token_coincide_en_las_tres_copias`) se adaptó: la
  copia del token ahora está en `engine/SigningRules.kt`, porque el prototipo Java
  se eliminó.
- Pendiente: pruebas de UI y de dispositivo (login real, descargas reales,
  segundo plano y biometría). No se han ejecutado en un teléfono ni en un emulador.
- Pendiente: `ruff` no se ejecutó, porque no está instalado en este entorno.

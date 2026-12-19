# OF Downloader para Android

Aplicación Android nativa (Kotlin + Jetpack Compose) que reúne la descarga y la
galería privada de OF Downloader en una sola APK. No necesita Termux, Python ni
scripts. El CLI de escritorio (`ofbackup_cli.py`) no cambia.

> Uso bajo tu responsabilidad: la app solo descarga el contenido que la cuenta
> conectada ya puede ver. Los términos de OnlyFans y los derechos de los creadores
> siguen aplicando. No incluye ningún mecanismo para saltar restricciones, DRM ni
> contenido bloqueado.

## Qué hace

- **Cuenta:** solo por **importación de archivo de sesión** (`OFBackup-auth.json` u otro
  formato compatible, reconocido automáticamente). No hay inicio de sesión con Google
  ni WebView de login. La sesión se guarda cifrada con el Keystore y se muestra su
  estado (SESIÓN VÁLIDA / EXPIRADA / INVÁLIDA / INCOMPLETA / ERROR DE CONEXIÓN /
  PENDIENTE DE VERIFICACIÓN) con acciones Verificar, Reemplazar y Eliminar.
- **Mis suscripciones:** consulta de solo lectura, tarjetas de creadores, buscador,
  actualización y perfiles con publicaciones y vistas previas. La prueba de acceso
  real está bloqueada por HTTP 400; véase el [informe](../docs/ANDROID_SUSCRIPCIONES.md).
- **Descargas:** buscar un creador por usuario o enlace, elegir suscripciones,
  descargar una publicación concreta o todo el contenido de un creador. Pausar,
  reanudar y cancelar, con progreso, velocidad y reintentos. Siguen en segundo
  plano con WorkManager.
- **Galería privada:** creadores con portada y contadores; imágenes y vídeos por
  separado; búsqueda y orden; visor a pantalla completa con zoom y reproductor.
- **Reproductor integrado (Media3):** reproducir/pausar, ±10 s, barra de progreso,
  volumen, pantalla completa horizontal, recuerda la posición y avisa si el formato
  no se puede reproducir.
- **Protección:** la galería se abre con un **PIN de 6 dígitos** (teclado circular,
  animaciones, hash con sal PBKDF2), pregunta de recuperación definida por ti, biometría
  opcional y bloqueo configurable (al salir, 1, 5 o 15 min). Es independiente de la
  sesión de OnlyFans: importar, reemplazar o eliminar la sesión no toca la galería, y
  la galería funciona sin sesión y sin conexión.

## Requisitos

- Android 8.0 (API 26) o superior.
- Para compilar: JDK 17 y el Android SDK con la plataforma 37.

## Compilar

Desde la carpeta `android/`. Android Studio crea `local.properties` con la ruta
del SDK; si no lo usas, define la variable `ANDROID_HOME`.

```bash
./gradlew assembleDebug
```

La APK queda en:

```text
android/build/outputs/apk/debug/of-downloader-android-debug.apk
```

Para instalarla en un teléfono con depuración USB:

```bash
adb install -r android/build/outputs/apk/debug/of-downloader-android-debug.apk
```

Pruebas unitarias:

```bash
./gradlew testUnlockCheckUnitTest
```

## Primer uso

1. En **Ajustes → Seguridad → Crear PIN de la galería (6 dígitos)**, elige y confirma el PIN
   y, si quieres, define la pregunta de recuperación (opcional, pero sin ella un PIN
   olvidado no se puede recuperar).
2. En **Ajustes → Cuenta → Gestionar sesión → Importar sesión**, elige el archivo con el
   selector nativo. Verás qué campos se detectaron (sin sus valores), confirma para
   guardar y pulsa **Verificar sesión**. Importar solo comprueba la estructura; la
   validez real la confirma OnlyFans al verificar.
3. Opcional: borra el archivo original de Descargas cuando ya no lo necesites.
4. En **Descargas**, busca un creador o pega un enlace de publicación y elige qué
   descargar.
5. Consulta el contenido en **Galería**.

## Máxima calidad

Cada imagen y vídeo se descarga en la mejor versión que la cuenta obtiene (original > mayor resolución), sin miniaturas ni recompresión, con verificación de tamaño e integridad. Detalle: `docs/MAXIMA_CALIDAD.md`.

## Bloqueo privado e intrusos

Pantalla de bloqueo minimalista (candado, «Contenido protegido», deslizar para ver el teclado), sección **Ajustes → SEGURIDAD** y detección de intentos fallidos con alerta tras desbloquear y foto opcional cifrada. Detalle, pruebas y límites: `docs/SEGURIDAD_INTRUSOS.md`.

## Seguridad

- Las cookies solo se envían a dominios de OnlyFans. Nunca se muestran ni se
  escriben en los registros.
- Las credenciales se cifran con AES-GCM usando una clave del Android Keystore.
  Las contraseñas se guardan con PBKDF2-HMAC-SHA256 (600 000 iteraciones).
- Las pantallas están protegidas contra capturas (FLAG_SECURE).
- Las copias de seguridad de Android están desactivadas.
- **Medios cifrados en reposo (AES-256-GCM):** cada imagen, vídeo y miniatura se guarda en
  `filesDir/vault` con su propia clave, envuelta por una clave no exportable del Android
  Keystore; nombres opacos (HMAC); sin MediaStore ni carpetas públicas. Se descifra solo en
  memoria para ver o reproducir. Detalle y límites honestos: `docs/AUDITORIA_ALMACENAMIENTO.md`.
- Compartir es una excepción explícita: avisa, pide autorización y crea una copia temporal
  sin cifrar que OF Media no puede controlar una vez entregada.
- No se usa WebView para autenticar ni se piden contraseñas o cookies en pantalla:
  la sesión entra solo por archivo. Nunca se muestran cookies, tokens ni cabeceras
  de autenticación en pantalla, capturas ni registros.
- Un error de red nunca marca la sesión como inválida; EXPIRADA/INVÁLIDA solo se
  declaran cuando OnlyFans responde 401/403.

## Limitaciones

- Google Drive no está incluido en esta versión.
- La ubicación de almacenamiento es fija (privada de la app); no se puede elegir
  carpeta.
- Las reglas de firma de la API se descargan de repositorios públicos de GitHub y
  se guardan en caché durante 6 horas.
- Las pruebas unitarias pasan, pero el flujo completo (inicio de sesión real,
  descargas, segundo plano y biometría) todavía no se ha probado en un dispositivo.
- La APK debug se firma con la clave de depuración. Publicarla requiere un keystore
  propio.

Más detalles de diseño y riesgos en [docs/ANDROID_MIGRACION.md](../docs/ANDROID_MIGRACION.md).

Detalles del formato, seguridad y pruebas: [Importación Android](../docs/ANDROID_IMPORTACION.md).

## Caché de perfiles y pantalla de creador

- Al abrir un creador se muestra primero lo guardado (Room: `cached_creators`, `cached_media`) y se
  actualiza en segundo plano. Se guardan nombre, foto, publicaciones, fechas y direcciones de
  miniatura; **no** se descargan archivos por mostrarlos.
- Carga de lo más nuevo a lo más antiguo: la primera vez 4 páginas, después 2 para detectar
  publicaciones nuevas, y «Cargar publicaciones más antiguas» continúa hacia atrás.
- Deslizar hacia abajo (o «Actualizar») fuerza la consulta. Si falla la red, se conserva el caché.
- Ajustes → «Limpiar caché de perfiles y miniaturas» borra solo esos datos, no las descargas.
- Mosaicos separados de IMÁGENES y VÍDEOS; pulsación larga = selección múltiple; «Descargar todo»
  permite elegir imágenes, vídeos o ambos, solo lo no descargado, o recorrer todo el perfil.
- El cursor de paginación de OnlyFans debe llevar parte decimal; sin ella responde HTTP 400
  («Unsupported param format»). Corregido también para la descarga completa de un creador.

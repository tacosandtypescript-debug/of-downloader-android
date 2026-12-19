# OF Downloader (Android)

Aplicación Android nativa (Kotlin + Jetpack Compose) para **gestionar y organizar contenido multimedia privado**:
descarga lo que tu propia cuenta ya puede ver, lo guarda **cifrado** en una bóveda privada y lo muestra en una
galería protegida por PIN. No necesita Termux, Python ni scripts.

> **Uso responsable.** La aplicación solo descarga contenido al que la cuenta conectada ya tiene acceso legítimo.
> No incluye ningún mecanismo para saltarse restricciones de acceso, DRM ni contenido bloqueado. Los términos de
> servicio de las plataformas y los derechos de los creadores siguen aplicando. Úsala solo con tu propia cuenta y
> para uso personal.

## Características principales

- **Dos niveles de PIN independientes** (6 dígitos): PIN de inicio y PIN de la bóveda.
- **Bóveda privada cifrada** con AES-256-GCM; las claves se protegen con Android Keystore.
- **Galería privada** con álbumes por creador, visor de imágenes con deslizamiento lateral y reproductor de vídeo.
- **Descargas** con cola, pausa y reanudación, que continúan en segundo plano con notificaciones genéricas.
- **Importación desde la galería de Android** (menú «Compartir»): copia cifrada, verificación SHA-256 y sin tocar el original.
- **Sesión importada por el propio usuario**, guardada cifrada (sin WebView de inicio de sesión, sin pedir contraseñas).
- **Protección de la pantalla:** sin capturas ni grabación (`FLAG_SECURE`), tarjeta negra en «recientes» y bloqueo
  automático al salir de la app o apagar la pantalla.
- **Registro de intentos de acceso** fallidos (con foto opcional del intruso guardada en la bóveda).
- Interfaz oscura con detalles violeta, animaciones que respetan «reducir animaciones» de Android.

## Arquitectura general

Un solo módulo Gradle (`android/`) con los paquetes de `com.tacosandtypescript.ofdownloader`:

| Paquete | Responsabilidad |
|---|---|
| `auth` | Importación, validación y almacenamiento cifrado de la sesión del usuario. |
| `engine` | Cliente de la API, extracción de medios, selección de calidad y motor de descargas (WorkManager). |
| `storage` | `MediaVault`: formato `.ofm`, cifrado por fragmentos, miniaturas cifradas, migración. |
| `security` | PIN (PBKDF2), bloqueo por intentos, desbloqueo en etapas, registro de intrusiones, biometría opcional. |
| `data` | Base de datos Room (medios, trabajos, creadores en caché). |
| `gallery`, `subscriptions`, `imports`, `share` | Repositorios y flujos de galería, suscripciones, importación y compartir. |
| `ui` | Pantallas Compose, navegación, tema y animaciones. |

## Requisitos para compilar

- JDK 17.
- Android SDK con la plataforma `android-37` y `build-tools` recientes (el proyecto usa `compileSdk 37`, `minSdk 26`).
- Conexión a Internet la primera vez (Gradle descarga las dependencias).
- Un móvil Android 8.0 o superior (o un emulador) para ejecutarla.

## Configurar el entorno

```bash
export ANDROID_HOME="$HOME/Android/Sdk"      # ruta de tu Android SDK
git clone <URL-de-este-repositorio>
cd of-downloader-android/android
```

No hay secretos que configurar para compilar: el repositorio no contiene claves, sesiones ni firmas.

## Ejecutar, probar y generar la APK

```bash
cd android
./gradlew testUnlockCheckUnitTest    # pruebas unitarias (única variante de pruebas configurada)
./gradlew assembleDebug             # genera la APK de depuración
adb install -r build/outputs/apk/debug/of-downloader-android-debug.apk
```

Para una APK de lanzamiento necesitas tu **propio** almacén de claves (no se incluye ni se debe subir al repositorio);
configúralo en un archivo local ignorado por git (`keystore.properties`).

## Cómo funcionan los dos niveles de PIN

| PIN | Qué protege | Qué hace al verificarse |
|---|---|---|
| **PIN de inicio** | Entrada a la aplicación. | Solo abre la app. **No** recupera claves ni descifra nada de la bóveda. |
| **PIN de la bóveda** | Creadores, Descargas, Galería, álbumes, visor e importación. | Recupera las claves de la bóveda, abre el índice y concede acceso. |

- Los dos PIN son independientes: cambiar uno no cambia el otro, y el PIN de inicio no abre la bóveda.
- Creadores, Descargas y Galería comparten **el mismo** PIN de bóveda y el mismo desbloqueo.
- Los PIN nunca se guardan en claro: se derivan con PBKDF2-HMAC-SHA256 (600 000 iteraciones, sal aleatoria).
- Tras 5 intentos fallidos hay bloqueo temporal creciente.
- Al salir de la app, apagar la pantalla o pasar a «recientes», la app se bloquea y al volver pide primero el PIN de
  inicio y después el de la bóveda. Los ajustes permiten configurar el bloqueo automático y la biometría opcional
  (comodidad adicional, no sustituye a los PIN).
- La animación de desbloqueo muestra etapas reales (verificación, claves, bóveda, índice, acceso concedido); no
  inventa porcentajes ni introduce esperas artificiales.

## Cómo se protege y cifra la bóveda privada

- Cada archivo se guarda como `.ofm`: cabecera `OFM1` y datos en fragmentos cifrados con **AES-256-GCM**.
- La clave de datos está envuelta con una clave de **Android Keystore** (no sale del dispositivo).
- Las miniaturas también se guardan cifradas; los nombres de archivo no revelan el contenido.
- Los archivos se descifran **solo en memoria y bajo demanda**; no se crean copias en claro ni cachés de disco con
  contenido privado. Al bloquear se vacían las cachés en memoria.
- La sesión del usuario (cookies/cabeceras) se guarda cifrada con Keystore y nunca se muestra en pantalla ni en registros.
- Las notificaciones de descarga son genéricas y con visibilidad secreta (sin nombres ni miniaturas).
- Si algo falla al abrir la bóveda, no se borra ni modifica nada: solo se muestra un error genérico.

Detalles técnicos en [`docs/DOBLE_PIN.md`](docs/DOBLE_PIN.md), [`docs/AUDITORIA_ALMACENAMIENTO.md`](docs/AUDITORIA_ALMACENAMIENTO.md)
y [`docs/SEGURIDAD_INTRUSOS.md`](docs/SEGURIDAD_INTRUSOS.md).

## Descargas y galería

- **Descargas:** se crean trabajos por creador, publicación o selección; el motor usa WorkManager, con pausa y reanudación. Cada archivo se cifra al terminar y se registra en la base de datos para
  poder volver a sincronizar sin duplicar.
- **Calidad:** el selector elige la mayor calidad que la propia cuenta puede obtener (ver
  [`docs/MAXIMA_CALIDAD.md`](docs/MAXIMA_CALIDAD.md)).
- **Galería:** álbumes por creador, orden, favoritos, selección múltiple, compartir (con aviso, porque saca el archivo
  de la bóveda) y borrado con confirmación. El álbum «personal» recibe lo importado desde la galería de Android
  ([`docs/IMPORTAR_DESDE_GALERIA.md`](docs/IMPORTAR_DESDE_GALERIA.md)).

## Qué funciones requieren una sesión configurada por el propio usuario

Descargar, consultar suscripciones y ver perfiles de creadores requieren que **tú** importes un archivo de sesión de
tu cuenta (ver [`docs/ANDROID_IMPORTACION.md`](docs/ANDROID_IMPORTACION.md)). Sin sesión, la galería, la bóveda, la
importación desde Android y los ajustes de seguridad siguen funcionando. El repositorio **no incluye** ninguna sesión,
cookie ni credencial; los archivos de ejemplo de `android/src/test/resources` son datos ficticios.

## Limitaciones conocidas

- La descarga en la mayor calidad se ha implementado según la lógica documentada, pero **no se ha verificado
  sistemáticamente con archivos reales** de todos los tipos.
- No se ha probado a gran escala (decenas de creadores, miles de archivos).
- La protección `FLAG_SECURE` impide capturas de pantalla y grabación, incluso en compilaciones de depuración.
- Los cambios en la API de la plataforma pueden requerir actualizar las reglas de firma.
- Las pruebas reales se han hecho en un único dispositivo.
- `android/build.gradle` incluye una variante `unlockCheck` solo para pruebas internas del desbloqueo.
- La carpeta raíz conserva el **CLI de escritorio** original (Python) y su documentación
  ([`docs/README_CLI_ESCRITORIO.md`](docs/README_CLI_ESCRITORIO.md)); no se necesita para la aplicación Android.

## Seguridad del repositorio

Consulta [`SECURITY.md`](SECURITY.md). Nunca subas sesiones, cookies, PIN, claves de cifrado, keystores, bases de datos,
APK ni contenido multimedia; el `.gitignore` los excluye.

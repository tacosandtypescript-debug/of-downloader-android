# OF Downloader para Android

> **Descarga rápida (v0.4.0):** [of-downloader-android-v0.4.0.apk](https://github.com/tacosandtypescript-debug/of-downloader-android/releases/download/v0.4.0/of-downloader-android-v0.4.0.apk) · [Notas de la versión](https://github.com/tacosandtypescript-debug/of-downloader-android/releases/tag/v0.4.0) · Extensión de Chrome 1.2.0: [repositorio](https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions) · [ZIP](https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions/raw/main/artifacts/of_downloader_exporter-chrome-1.2.0.zip)
>
> La APK está firmada con la clave de depuración que ya usaban las versiones 0.3.x (todavía no hay firma de producción independiente); así se actualiza sin perder la bóveda.

OF Downloader es una aplicación Android que guarda en una **bóveda privada cifrada** el contenido de tu propia cuenta de OnlyFans al que ya tienes acceso, y lo muestra dentro de la app, protegido con PIN.

Lo que **no** hace, dicho desde el principio:

- No salta restricciones de acceso, DRM ni contenido que la cuenta no pueda ver.
- No pide tu contraseña ni abre un inicio de sesión dentro de la app: usas un archivo de sesión que exportas tú.
- No copia nada a la galería del teléfono: el contenido queda en el almacenamiento privado de la app.

Úsala solo con tu propia cuenta y para uso personal. Los términos de servicio de OnlyFans y los derechos de los creadores siguen aplicando.

![Pantalla de bloqueo de OF Downloader](docs/img/pantalla-bloqueo.png)

*Pantalla de bloqueo, capturada en el dispositivo de prueba. Se ha recortado la barra de estado. No muestra datos de cuenta.*

## Índice

- [1. Presentación](#1-presentación)
- [2. Estado de verificación](#2-estado-de-verificación)
- [3. Funciones por sección](#3-funciones-por-sección)
  - [Inicio](#inicio)
  - [Creadores](#creadores)
  - [Descargas](#descargas)
  - [Galería](#galería)
- [4. Añadir contenido a la bóveda desde Compartir](#4-añadir-contenido-a-la-bóveda-desde-compartir)
- [5. Seguridad y privacidad](#5-seguridad-y-privacidad)
  - [Los dos PIN](#los-dos-pin)
  - [Cómo se guarda la bóveda](#cómo-se-guarda-la-bóveda)
  - [Compartir: la única salida en claro](#compartir-la-única-salida-en-claro)
  - [Pantalla, recientes y bloqueos](#pantalla-recientes-y-bloqueos)
  - [Registro de intentos de acceso](#registro-de-intentos-de-acceso)
  - [Sesión y red](#sesión-y-red)
- [6. Ajustes](#6-ajustes)
- [7. Calidad de las descargas](#7-calidad-de-las-descargas)
- [8. Interfaz y experiencia](#8-interfaz-y-experiencia)
- [9. Instalación y compilación](#9-instalación-y-compilación)
- [10. Preguntas frecuentes](#10-preguntas-frecuentes)
- [11. Límites y pendientes](#11-límites-y-pendientes)
- [12. Documentación y repositorio](#12-documentación-y-repositorio)

## 1. Presentación

| | |
|---|---|
| **Plataforma** | Android 8.0 o superior (`minSdk 26`) |
| **Idioma** | Español |
| **Tecnología** | Kotlin, Jetpack Compose (Material 3), Room, WorkManager, Media3 |
| **Acceso** | PIN de inicio (opcional después del primer uso) y PIN de la bóveda de 6 dígitos |
| **Almacenamiento** | Bóveda privada `.ofm`, cifrada con AES-256-GCM |

Con la app puedes:

- Ver las suscripciones de tu cuenta, con su contenido ya guardado y el contenido nuevo.
- Descargar publicaciones, creadores o una selección a la bóveda.
- Importar fotos y vídeos desde **Compartir** de Android.
- Ver tu galería privada por creador, con visor de imágenes y reproductor de vídeo.

## 2. Estado de verificación

Cada función de este documento lleva una marca:

| Marca | Significado |
|---|---|
| ✅ **Verificado** | Probado en el dispositivo de prueba (Android 13). |
| 🟡 **Implementado** | Existe en el código y tiene pruebas automáticas o revisión de código, pero no hay una prueba completa en el dispositivo. |
| ⏳ **No verificado** | No se ha probado en el dispositivo. No lo des por garantizado. |

Las pruebas automáticas actuales son **173 pruebas unitarias**, que pasan en la última ejecución. Cubren, entre otras cosas, el formato de la bóveda, el cálculo de PIN, el bloqueo por intentos, la selección de calidad y las reglas de importación.

## 3. Funciones por sección

La app tiene cinco secciones: **Inicio**, **Creadores**, **Descargas**, **Galería** y **Ajustes**. Creadores, Descargas y Galería, junto con la importación desde Compartir, piden el PIN de la bóveda.

### Inicio

Pantalla de resumen. Muestra el estado de la sesión, las estadísticas de la bóveda, el descargador rápido de enlaces y accesos rápidos.

| Elemento | Qué hace | Estado |
|---|---|---|
| Estado de la sesión | Muestra si la sesión es válida, caducada, rechazada, incompleta o si hay un error de conexión. | ✅ Válida y error de red. ⏳ Caducada y rechazada solo en parte. |
| Tarjetas de resumen | Archivos guardados, creadores en la galería, espacio usado y descargas completadas. | ✅ Se muestran en pantalla. |
| Descargador rápido | Pegas el enlace de un vídeo, la app lo analiza y lo guarda **cifrado** en la bóveda, en el álbum «Descargador rápido». Admite enlaces directos a un archivo `.mp4`, `.m4v`, `.mov` o `.webm` servido por HTTPS. Los enlaces de X se reconocen, pero **no se descargan**: falta la integración con su API oficial. La bandeja guarda solo la forma del enlace sin parámetros; si cierras la app mientras descarga, la descarga queda interrumpida y hay que volver a pegar el enlace. | 🟡 Probado en el dispositivo: enlace directo guardado cifrado, repetición detectada, enlace de X rechazado con su motivo e historial conservado tras cerrar la app. **Sin comprobar:** cancelar una descarga en curso, reintentar tras una interrupción real y reproducir el vídeo guardado. |
| Accesos rápidos | Llevan a Creadores, Galería y Descargas. El cuarto botón es «Conectar cuenta» o «Revisar conexión». | ✅ |

### Creadores

Lista las suscripciones activas de tu cuenta. **Requiere sesión importada** (ver [Preguntas frecuentes](#10-preguntas-frecuentes)).

| Acción | Qué hace | Estado |
|---|---|---|
| Carga de suscripciones | Muestra las suscripciones activas de la cuenta. | ✅ |
| Actualizar lista | Vuelve a leer las publicaciones de la API y actualiza la caché local. | 🟡 |
| Cargar publicaciones más antiguas | Lee más páginas hacia atrás en el tiempo. | 🟡 |
| Descargar solo contenido nuevo | Descarga lo que aún no está en la bóveda. | 🟡 |
| Descargar todo | Descarga todas las publicaciones del creador. | 🟡 |
| Descargar todo el perfil | Descarga el perfil completo, con el filtro que elijas (fotos, vídeos o ambos). | ⏳ Volumen grande no probado. |
| Selección múltiple | Pulsación larga sobre un elemento y «Seleccionar todo». | 🟡 |

Cada publicación indica su estado:

- **Nuevo: aún no descargado.**
- **Descargado: ya está en tu galería privada.**

Las publicaciones se guardan en una caché local (Room). Al abrir un creador por primera vez se leen hasta 4 páginas de la API, en las siguientes actualizaciones hasta 12, y al cargar más antiguas, hasta 6 más.

### Descargas

Panel de trabajos de descarga, dividido en **Activas**, **Listas** y **Fallidas**.

| Acción | Qué hace | Estado |
|---|---|---|
| Nueva descarga | Busca un usuario o pega un enlace de `onlyfans.com`, o descarga una publicación concreta por su enlace o ID. | 🟡 |
| Descargar todo en máxima calidad | Crea una descarga por creador, con confirmación previa. Los archivos ya guardados se omiten. | 🟡 |
| Pausar / Reanudar | Detiene el trabajo y lo retoma desde el último bloque completo. | 🟡 |
| Cancelar | Detiene el trabajo y lo marca como cancelado. No borra los archivos ya guardados. | 🟡 |
| Reintentar | Vuelve a intentar una descarga fallida. | 🟡 |
| Quitar terminadas del historial | Limpia de la lista las descargas terminadas. | 🟡 |

Comportamientos importantes:

- **Integridad.** Una imagen y un vídeo descargados se guardaron y se abrieron correctamente. ✅
- **Notificación.** Es genérica: no muestra el nombre del creador ni miniaturas, y su visibilidad es secreta. 🟡
- **Reinicio de la app.** Las descargas que quedaron en curso pasan a pausadas; las reanudas tú. 🟡
- **Segundo plano.** Las descargas usan un servicio en primer plano. Descargar con la pantalla apagada o durante mucho tiempo **no está verificado**. ⏳

### Galería

Tu contenido guardado, organizado por álbumes. **Requiere el PIN de la bóveda.**

- **Álbumes por creador**, creados automáticamente con las descargas. 🟡
- **Álbum personal**, donde van las importaciones desde Compartir por defecto. Desde la galería no se pueden crear, renombrar ni borrar álbumes. Un álbum personal nuevo se crea al importar, eligiendo «Nuevo álbum». 🟡
- **Favoritos.** 🟡
- **Visor de imágenes.** Deslizas entre archivos. ✅ El zoom de 1× a 5× está implementado. 🟡
- **Reproductor de vídeo.** Reproducir y pausar, saltar 10 segundos, barra de progreso y pantalla completa, probados en el dispositivo. ✅ El volumen y el brillo están implementados. 🟡
- **Selección múltiple.** Pulsación larga para elegir varios elementos. 🟡
- **Compartir.** Muestra un aviso y pide PIN de la bóveda, o huella si la activaste. Ver [Compartir: la única salida en claro](#compartir-la-única-salida-en-claro). ✅ Aviso y copia temporal. ⏳ Huella en este flujo.
- **Borrar.** Pide confirmación con el aviso «Se borrará del dispositivo. No se puede deshacer.». Borrar desde la app elimina el archivo y su miniatura. ✅

## 4. Añadir contenido a la bóveda desde Compartir

Así añades fotos y vídeos a tu bóveda desde la galería o el gestor de archivos de Android.

**Antes de empezar:** la app debe estar instalada y tener creado el PIN de la bóveda.

```mermaid
flowchart LR
    A[Galería o gestor de archivos] -->|Compartir| B[OF Downloader]
    B --> C{Bóveda desbloqueada?}
    C -- no --> D[Pide el PIN de la bóveda]
    D --> C
    C -- sí --> E[Pantalla de importación]
    E -->|Guardar en bóveda privada| F[Copia cifrada y verificación]
    F --> G[(Bóveda privada)]
```

1. **Selecciona** una o varias fotos o vídeos en la galería o en el gestor de archivos de Android.
2. **Pulsa Compartir** (o el icono de enviar) y elige **OF Downloader**. La app acepta imágenes y vídeos, uno o varios a la vez.
3. **Desbloquea la app** si te lo pide. Los archivos quedan en espera hasta que la app esté desbloqueada. Nada se lee antes de ese momento.
4. **Elige el destino.** Por defecto es el «Álbum personal». También puedes elegir un álbum existente o crear uno con «Nuevo álbum».
5. **Pulsa «Guardar en bóveda privada».** Cada archivo se copia cifrado, se descifra de nuevo y se compara su tamaño y su SHA-256 con el original. Solo si coincide, pasa a la bóveda.
6. **Revisa el resultado.** La app indica qué archivos se importaron y cuáles fallaron. Un archivo que falla no deja copia a medias, y el resto sigue importándose.
7. **Comprueba en Galería.** Los archivos aparecen en el álbum elegido. Los originales de tu galería **no se modifican ni se borran**: si quieres quitarlos, bórralos tú desde la app correspondiente.

Reglas de la importación:

- Solo se procesa una importación a la vez. Si ya hay una en curso, la app te lo indica.
- La importación no toca tus descargas, tu sesión ni tus PIN.
- **Estado:** 🟡 Implementado. Las reglas de importación tienen pruebas unitarias. No hay una prueba automática del flujo completo ni se ha documentado una prueba física de importación de medios. ⏳

## 5. Seguridad y privacidad

### Los dos PIN

| | PIN de inicio | PIN de la bóveda |
|---|---|---|
| **Qué protege** | La entrada a la app. | Creadores, Descargas, Galería, importación desde Compartir y el diálogo de compartir. |
| **Cómo se crea** | En el asistente de primer uso, que exige crearlo para continuar. Después puedes desactivarlo en Ajustes. | En Ajustes, con «Crear PIN» (6 dígitos). Hasta entonces, Creadores, Descargas y la galería quedan cerrados. |
| **Recuperación** | **No hay.** Si lo olvidas, hay que reinstalar la app, y eso borra la bóveda. | Solo si configuraste antes una **pregunta de recuperación**. Sin ella, el PIN no se puede restablecer. |
| **Intentos fallidos** | Cuenta para el registro de intentos (ver más abajo). | Mismo bloqueo temporal que el PIN de inicio. |

Detalles de los dos PIN:

- Los PIN **no se guardan en claro**. Se derivan con PBKDF2-HMAC-SHA256, con 600 000 iteraciones y una sal aleatoria. 🟡 Comprobado con pruebas unitarias.
- **Bloqueo por intentos.** Los 4 primeros fallos no tienen espera. A partir del quinto, la espera es de 30 segundos y se duplica en cada fallo, hasta un máximo de 15 minutos. 🟡
- Los dos PIN son independientes. Cambiar uno no cambia el otro, y el PIN de inicio no abre la bóveda.
- Creadores y Descargas usan el **mismo** PIN y el mismo desbloqueo que la Galería. 🟡
- La **biometría** (huella o rostro) es una comodidad opcional y no sustituye a los PIN. ⏳ No se ha probado en el dispositivo.

### Cómo se guarda la bóveda

```mermaid
flowchart LR
    K["Android Keystore (clave no exportable)"] -->|envuelve| FK["Clave aleatoria de cada archivo"]
    FK --> F["Archivo .ofm: bloques AES-256-GCM de 64 KiB"]
    M["Miniatura"] -->|AES-256-GCM| MC["Miniatura cifrada"]
    N["Nombre lógico del archivo"] -->|HMAC-SHA256| NO["Nombre opaco"]
```

| Elemento | Estado en la bóveda |
|---|---|
| Imágenes y vídeos | **Cifrados** con AES-256-GCM, en bloques de 64 KiB, con una clave aleatoria por archivo. ✅ |
| Clave de cada archivo | Guardada **envuelta** por una clave del Android Keystore que no se puede exportar. No hay claves en el código ni en claro en el disco. ✅ |
| Miniaturas | **Cifradas** con el mismo formato. ✅ |
| Nombres de archivo | Opacos (HMAC-SHA256). No revelan creador, fecha ni publicación. ✅ |
| Carpeta `.nomedia` | Presente, pero es solo una capa extra. **No es la protección.** |
| Sesión de OnlyFans | Cifrada con Android Keystore. 🟡 |
| Base de datos (Room) | **No está cifrada.** Guarda nombres de creadores, identificadores de publicación, nombres lógicos con fecha y duración. Cifrarla exigiría SQLCipher, y no se ha hecho. ✅ Verificado tal cual. |
| Ajustes | Sin cifrar, porque no contienen contenido. |

Lo que esto **no** garantiza:

- El **cifrado no equivale a un borrado seguro**. Al borrar, la app sobrescribe el archivo con ceros y luego lo elimina. En memoria flash no se puede garantizar el borrado físico. La protección real es que el contenido está cifrado.
- Un dispositivo con acceso de superusuario (root) que controle el proceso de la app podría acceder a los datos ya descifrados en memoria. La clave del Keystore protege contra la extracción de archivos, no contra eso.

**Reproducción sin archivos en claro.** Las imágenes se descifran en memoria para mostrarlas, y los vídeos se descifran por bloques en memoria. No se crea un archivo temporal. La caché de disco de imágenes está desactivada, y al bloquear la galería se vacían las cachés en memoria. ✅

**Copias de seguridad.** La copia de seguridad de Android está desactivada (`allowBackup=false`), y las reglas de extracción excluyen todos los datos. 🟡 Comprobado en el manifiesto.

### Compartir: la única salida en claro

Compartir es una **excepción explícita**: para enviar un archivo a otra app, tiene que existir una copia en claro durante el envío.

1. Antes de compartir aparece el aviso **«Compartir saca los archivos de la privacidad»**.
2. Se pide el PIN de la bóveda, o la huella si la tienes activada.
3. Solo los archivos que elegiste se descifran a una copia temporal en la caché privada de la app. Esa copia se entrega a la otra app mediante `FileProvider`, con permiso temporal.
4. **La copia que recibe la otra app queda fuera del control de OF Downloader.**

Limpieza de la copia temporal:

- Si ninguna app puede recibir los archivos, la copia se borra al instante.
- En el envío normal, la copia se limpia al volver a la app pasados 5 minutos, o al arrancarla. Antes de borrarla, la app sobrescribe los primeros 1 MiB de cada copia.
- Como en cualquier borrado sobre flash, **no hay garantía de borrado físico**.

Verificado en el dispositivo: aviso, copia temporal y limpieza al reiniciar la app. ✅ La huella para compartir ⏳ no está probada.

### Pantalla, recientes y bloqueos

- **Capturas bloqueadas.** `FLAG_SECURE` está activo **siempre**, también en depuración. Las capturas y las grabaciones salen en negro. ✅
- **Vista de recientes.** En Android 13 y posteriores, la app desactiva la captura de la vista previa de «recientes». 🟡 Configurado en la actividad; no se ha comprobado en pantalla.
- **Bloqueo al salir.** Según el ajuste de bloqueo automático (ver [Ajustes](#6-ajustes)), la app se bloquea al salir o tras el tiempo elegido.
- **Galería.** Se vuelve a bloquear al pasar a segundo plano, salvo durante una ventana de 2 minutos tras compartir. Con «Al salir», se bloquea también al salir de su sección. 🟡
- **Inactividad.** La app comprueba la inactividad cada 15 segundos. Con «Nunca», la app no se bloquea al salir ni por inactividad, aunque la galería sigue bloqueándose al salir. 🟡
- **Pantalla apagada.** Apagar la pantalla tiene el mismo efecto que salir de la app: bloquea la galería y, según el ajuste, también la app. 🟡

### Registro de intentos de acceso

- Cuenta solo los **fallos del PIN de inicio**.
- El límite es de 1, 2 o 3 intentos fallidos (por defecto, 3). Un PIN correcto reinicia la racha.
- **Foto opcional** con la cámara frontal, desactivada por defecto. La foto se guarda cifrada en la bóveda. Necesitas dar permiso de cámara para usarla.
- El **historial** está en Ajustes. Tras desbloquear, si hay incidentes pendientes, aparece el aviso «Intento de acceso detectado».
- **Estado.** Probado en el dispositivo: límite, foto con y sin permiso, cifrado de la foto y conservación del registro. ✅ No se han probado todos los casos posibles.

### Sesión y red

- **Importar sesión mediante QR (sin red):** en el PC, la extensión «OF Downloader Exporter» (Chrome) muestra un QR cifrado y, aparte, un código de 12 caracteres. En la app: Ajustes → Gestionar sesión → «Importar sesión mediante QR», escaneas el QR con la cámara y escribes el código. Usa AES-256-GCM con clave derivada del código (PBKDF2-HMAC-SHA256, 600 000 iteraciones); el código nunca va dentro del QR; cada transferencia caduca a los 3 minutos, admite 5 intentos y se importa una sola vez; la app pide confirmación antes de reemplazar una sesión. No usa Wi-Fi, Internet ni servidores para transferir. ✅ Probado entre Chrome y el dispositivo de prueba (la prueba sin ninguna red activa en el teléfono no se ha verificado todavía ⏳). La extensión de Chrome está en su propio repositorio: [`of-downloader-browser-extensions`](https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions). Detalles en [`docs/VINCULACION_QR_SIN_RED.md`](docs/VINCULACION_QR_SIN_RED.md).
- Alternativa manual: importas un archivo de sesión (`OFBackup-auth.json`, formato `ofbackup-auth`, versión 1) generado con una extensión de navegador aparte. La app valida su formato y lo guarda cifrado con Android Keystore. ✅ La validación se probó con archivos reales y ficticios. La confirmación final de guardado no se ha probado. ⏳
- La app **no pide tu contraseña** ni usa un inicio de sesión dentro de la app.
- Las cookies y cabeceras de la sesión **solo se envían a hosts de `onlyfans.com`**.
- Un error de red **no invalida** la sesión. Solo una respuesta 401 o 403 la marca como caducada o rechazada. 🟡
- Para firmar peticiones, la app obtiene reglas de dos repositorios públicos de GitHub por HTTPS. Las guarda en caché durante 6 horas, con un máximo de 256 KB. 🟡
- El tráfico en claro está desactivado en el manifiesto (`usesCleartextTraffic=false`). 🟡
- Una búsqueda automática de patrones de secretos, sobre el árbol del proyecto y su historial de git, no encontró credenciales reales. No es una auditoría externa.

## 6. Ajustes

| Grupo | Opción | Qué hace |
|---|---|---|
| **Cuenta** | Sesión | Estado de la sesión y acceso a gestionarla. |
| | Gestionar sesión / Conectar cuenta | Importar o revisar el archivo de sesión. |
| | Bloquear la app | Bloquea la app de inmediato. |
| | Eliminar sesión de OnlyFans | Elimina la sesión guardada en este dispositivo. |
| **Seguridad** | Pedir PIN de inicio al abrir la app | Activa o desactiva el PIN de inicio. |
| | Huella o rostro para la app | Biometría opcional. ⏳ No probada. |
| | Cambiar PIN de inicio | Sustituye el PIN de inicio. |
| | Bloqueo automático | **Al salir de la app**, tras 1, 5 o 15 minutos, o **Nunca**. Cuenta el tiempo fuera de la app o sin actividad. ⏳ Los tiempos de 1, 5 y 15 minutos no están probados. |
| | Detección de intrusos | Activar, límite 1/2/3 y foto del intento con cámara frontal. |
| | Historial de intentos | Lista de los incidentes. |
| | Crear o cambiar PIN de la bóveda | PIN de 6 dígitos. |
| | Pregunta de recuperación | Permite recuperar el PIN de la bóveda. Hay que configurarla antes. |
| | Huella para la bóveda | Biometría opcional. ⏳ No probada. |
| | Bloqueo de la galería | **Al salir**, tras 1, 5 o 15 minutos. |
| | Quitar PIN de la galería | Deja la galería cerrada hasta que crees un PIN nuevo. ⏳ No está verificado qué ocurre con los archivos al quitarlo. |
| **Apariencia** | Tema | Solo tema oscuro. |
| **Configuración** | Contenido por defecto | Para descargas masivas: fotos y vídeos, solo fotos o solo vídeos. |
| **Almacenamiento y caché** | Limpiar caché de perfiles y miniaturas | Borra la caché de perfiles y miniaturas. |
| | Creadores descargados | Gestión del contenido guardado por creador. |
| **Datos** | Eliminar toda la galería | **Borra todo el contenido de la galería.** No se puede deshacer. |

## 7. Calidad de las descargas

Para cada publicación, la app elige **la mejor versión que la API de OnlyFans entrega** a tu cuenta. El orden de preferencia es:

1. **Original**, si la API lo ofrece.
2. **Versión completa.** Si hay varias versiones con resolución declarada, gana la de más píxeles (en vídeo, 1080 antes que 720 y 240).
3. **Enlace directo**.

Reglas de selección:

- No se descargan **miniaturas** ni **vistas previas**. Si la cuenta solo recibe una vista previa, el medio no se guarda y la app lo informa.
- No se descargan listas **HLS o DASH**, ni enlaces que no sean HTTPS. El contenido bloqueado o protegido por DRM sigue omitido.
- Si un original no se puede usar y hay otra versión directa, la app descarga la mejor alternativa y lo indica al terminar.

Antes de guardar, la app comprueba:

- Que el tipo de contenido es de imagen o vídeo.
- Que el primer bloque no es una página de error.
- Que el tamaño recibido coincide con el anunciado (`Content-Length` o `Content-Range`).
- La integridad del archivo cifrado: pie autenticado y longitud.

Los bytes se guardan **tal cual**: la app no recomprime, redimensiona ni convierte.

**Estado.** 🟡 Implementado, con 9 pruebas unitarias sobre la selección. ⏳ **No verificado con descargas reales**: no se ha comparado el tamaño ni la calidad frente a otras descargas. No prometas calidad máxima hasta que lo compruebes con tus archivos. Las descargas guardadas antes de este cambio no se vuelven a bajar.

## 8. Interfaz y experiencia

**Orientación.**

- **Vertical**: barra de navegación inferior.
- **Pantalla ancha** (a partir de 600 dp de ancho, en horizontal o en vertical): barra lateral de navegación y paneles de dos columnas.
- Al girar, la app conserva el estado: se probó con Descargas tras dos giros. ✅
- Verificado en horizontal: gesto de desbloqueo, teclado del PIN, Inicio (con el descargador rápido), Descargas, Creadores y Ajustes. ✅ La vista de álbumes y el visor en horizontal **no están verificados**. ⏳

**Desbloqueo.** La animación muestra etapas reales del proceso: verificación, claves, bóveda, índice y acceso concedido. No muestra porcentajes inventados ni añade esperas artificiales. Con «reducir animaciones» activo en Android, las animaciones se reducen. 🟡

**Visor y reproductor.** El visor de imágenes permite deslizar entre archivos y hacer zoom de 1× a 5×. El reproductor de vídeo tiene los controles descritos en [Galería](#galería). ✅

## 9. Instalación y compilación

Puedes descargar la APK de cada versión en la sección **Releases** del repositorio (está firmada con la clave de depuración del proyecto, no con una clave de tienda), o compilarla tú desde el código.

**Requisitos:**

- JDK 17.
- Android SDK con `compileSdk 37`.
- Un dispositivo Android 8.0 o superior, o un emulador.
- Conexión a Internet la primera vez, para descargar dependencias.

```bash
cd android
export ANDROID_HOME="$HOME/Android/Sdk"
./gradlew testUnlockCheckUnitTest
./gradlew assembleDebug
```

Para instalar la APK de depuración en un dispositivo conectado por ADB:

```bash
adb install -r android/build/outputs/apk/debug/of-downloader-android-debug.apk
```

Notas:

- **No hace falta configurar ninguna credencial propia para compilar la versión de depuración.** El repositorio no contiene sesiones, cookies ni contraseñas.
- `assembleRelease` genera la APK de la Release, firmada con la clave de depuración del proyecto (no hay clave de producción propia; así se puede actualizar sin desinstalar).
- La variante `unlockCheck` existe solo para pruebas internas del desbloqueo.

## 10. Preguntas frecuentes

**¿Necesito una cuenta de OnlyFans?**
Sí, para ver creadores, suscripciones y descargar. La galería, la bóveda y la importación desde Compartir no dependen de la sesión, así que siguen funcionando sin ella.

**¿Cómo importo mi sesión?**
Lo más sencillo es el QR (ver arriba). Si prefieres el archivo: necesitas `OFBackup-auth.json`, que genera la extensión de navegador con «Guardar archivo (importación manual)». Desde Inicio, pulsa «Conectar cuenta» y después «Importar archivo», y elige el archivo. Los detalles están en [`docs/ANDROID_IMPORTACION.md`](docs/ANDROID_IMPORTACION.md).

**Olvidé el PIN de inicio. ¿Cómo lo recupero?**
No se puede. La app no guarda el PIN, solo una huella protegida. Si reinstalas la app, se pierde la bóveda, porque está en el almacenamiento privado de la app y no hay copia de seguridad.

**Olvidé el PIN de la bóveda. ¿Cómo lo recupero?**
Solo si configuraste antes una pregunta de recuperación. Sin ella, la pantalla te indica que el PIN no se puede restablecer.

**¿Por qué no veo mis fotos y vídeos en la galería del teléfono?**
Es intencionado. Están cifrados dentro de la bóveda de la app. Se comprobó que no aparecen en la galería del sistema ni en el almacenamiento público. ✅

**¿Puedo hacer capturas de pantalla dentro de la app?**
No. `FLAG_SECURE` está activo siempre. ✅

**¿La descarga es de máxima calidad?**
Se elige la mejor versión que la API entrega a tu cuenta. No está comprobado con descargas reales, así que no lo des por garantizado. Ver [Calidad de las descargas](#7-calidad-de-las-descargas).

**¿Las descargas siguen si bloqueo el teléfono?**
⏳ No verificado. Las descargas usan un servicio en primer plano con una notificación genérica, pero no se ha probado en el dispositivo con la pantalla apagada durante mucho tiempo.

**¿Qué pasa si cierro la app durante una descarga?**
Al volver a abrirla, las descargas que estaban en curso aparecen como pausadas. Puedes reanudarlas desde Descargas. 🟡

**¿Funciona en iPhone?**
Este documento describe solo la app Android. El repositorio contiene también código de otras partes, que aquí no se describen.

**¿Tiene licencia?**
El repositorio **no incluye un archivo de licencia**. Sin una licencia publicada, no hay permiso explícito de uso, copia ni reutilización.

## 11. Límites y pendientes

| Límite | Estado |
|---|---|
| Calidad de las descargas, comparada con archivos reales | ⏳ No verificado |
| Descargas con la pantalla apagada o durante mucho tiempo | ⏳ No verificado |
| Biometría (app, bóveda y compartir) | ⏳ No probada en el dispositivo |
| Bloqueo automático de 1, 5 y 15 minutos | ⏳ No probado |
| Vista de álbumes y visor en horizontal | ⏳ No verificado |
| Descargas reanudadas al reiniciar la app | 🟡 Implementado, sin prueba en el dispositivo |
| Qué pasa con los archivos al quitar el PIN de la galería | ⏳ No verificado |
| Importación de fotos y vídeos desde Compartir, de principio a fin | 🟡 Sin prueba automática del flujo completo |
| Escala: decenas de creadores y miles de archivos | ⏳ No probada |
| Dispositivos | Probado en un único dispositivo con Android 13. |
| Base de datos (Room) | No está cifrada, como se describe en [Cómo se guarda la bóveda](#cómo-se-guarda-la-bóveda). |
| Borrado sobre flash | No hay garantía de borrado físico. |
| Reglas de firma de terceros | Si la API cambia, puede que haya que actualizarlas. |

## 12. Documentación y repositorio

- [`SECURITY.md`](SECURITY.md): cómo reportar problemas de seguridad.
- [`docs/ANDROID_IMPORTACION.md`](docs/ANDROID_IMPORTACION.md): importación de la sesión.
- [`docs/IMPORTAR_DESDE_GALERIA.md`](docs/IMPORTAR_DESDE_GALERIA.md): importación desde Compartir.
- [`docs/MAXIMA_CALIDAD.md`](docs/MAXIMA_CALIDAD.md): selección de calidad.
- [`docs/DESBLOQUEO_ANIMADO.md`](docs/DESBLOQUEO_ANIMADO.md): animación y tiempos de desbloqueo.
- [`docs/ANDROID_PRUEBA_FISICA.md`](docs/ANDROID_PRUEBA_FISICA.md): pruebas del importador en un teléfono físico.

El repositorio incluye, además de la app Android, carpetas con otras partes del proyecto (`backend/`, `web/`, `ios/`, y el CLI de escritorio), que este documento no describe. El archivo [`.gitignore`](.gitignore) excluye sesiones, cookies, bases de datos, APK y contenido multimedia.

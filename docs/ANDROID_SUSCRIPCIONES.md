# Mis suscripciones: implementación y prueba real

## Función implementada

Acceso desde **Panel → Mis suscripciones** y desde la pestaña **Mis suscripciones**.

- Verifica la sesión con `GET /api2/v2/users/me` y exige que el identificador
  devuelto corresponda a la sesión importada, sin mostrarlo.
- Consulta `GET /api2/v2/subscriptions/subscribes` con `type=active`, paginación
  por offset y límite 10, igual que el cliente existente del repositorio.
- Sigue todas las páginas, elimina duplicados y detecta páginas repetidas,
  respuestas inesperadas y errores. Un rechazo no se presenta como lista vacía.
- Muestra tarjetas con nombre, usuario, fotografía cuando la respuesta la incluya,
  estado activo procedente del filtro de la consulta y acceso al perfil.
- Incluye buscador local, actualizar, carga, lista vacía y mensajes de error.
- El perfil usa el endpoint existente de usuarios y sus publicaciones. Presenta
  texto, fechas numéricas o ISO-8601 y miniaturas de fotografías/vídeos cuando
  estén disponibles, con paginación. No tiene controles de descarga, compra ni
  reproducción automática. No solicita los archivos completos para previsualizar.
- Se añadió el transporte HTTP de Coil, que faltaba para mostrar imágenes remotas.
  Las imágenes de esta sección no se guardan en la caché de disco.

Los campos del normalizador de tarjetas se tomaron del normalizador de
suscripciones del CLI existente y de la lectura de avatar del Panel Android.
No se obtuvieron respuestas reales satisfactorias con las que confirmar esos
campos en la API actual. No hay tarjetas ficticias en la interfaz de producción.

## Seguridad y errores

Las consultas de cuenta/suscripciones/perfiles son GET. Los secretos se leen del
almacén cifrado del teléfono, no se exportan a la computadora ni se registran.
El cliente autenticado solo admite hosts de OnlyFans. Las redirecciones fuera de
OnlyFans eliminan Cookie, Authorization, user-id, x-bc, app-token, sign y time.
Los errores distinguen HTTP 401, HTTP 403, limitación 429 y otros códigos HTTP.
Solo se traducen mensajes remotos exactos de una lista conocida; nunca se muestra
el texto arbitrario de una respuesta remota ni los encabezados de autenticación.
No se modificó el algoritmo de firma existente ni se añadieron mecanismos de evasión.

## Prueba física con el archivo real

Fecha: 18 de diciembre de 2026. dispositivo de prueba, Android 13,
API 33, conectado por USB. No se utilizó un emulador para esta comprobación.

Se confirmó la importación del archivo real que ya estaba preparado en el teléfono.
La app informó de su almacenamiento cifrado. Después se realizaron desde Android:

| Consulta real | Resultado |
| --- | --- |
| Cuenta: `/api2/v2/users/me` | HTTP 400. No se pudo verificar la autenticación. |
| Suscripciones: `/api2/v2/subscriptions/subscribes?...type=active...` | HTTP 400. No se obtuvo una lista válida. |

Estos rechazos ocurrieron usando el cliente existente y la sesión real importada;
no son resultados de datos simulados. HTTP 400 confirma una respuesta del servidor
al cliente, pero por sí solo no determina si la causa es la sesión, el formato de
la petición o su aceptación por el servicio.

La nueva pantalla comprueba primero la cuenta: si esa comprobación falla, muestra
el error y no afirma que existan cero suscripciones ni intenta abrir perfiles
inventados. El detalle observado tras instalar esta versión se consigna al final.

**La prueba funcional principal no está superada:** no se pudo verificar la sesión,
contar suscripciones reales, contrastar los creadores ni cargar publicaciones
reales de sus perfiles. El diseño y las pruebas locales no sustituyen esas
comprobaciones. No se iniciaron descargas ni se compró contenido.

## Verificación local

Las pruebas de contratos usan datos ficticios únicamente en los tests. Comprueban
paginación, solapamientos, respuestas sin indicador, errores, detección de páginas
repetidas, normalización, fechas, ocultación de mensajes arbitrarios y retirada
de encabezados sensibles al cambiar de dominio.

```bash
ANDROID_HOME=$HOME/Android/Sdk ./android/gradlew -p android testUnlockCheckUnitTest assembleDebug lintDebug
```

APK: `android/build/outputs/apk/debug/of-downloader-android-debug.apk`.

## Resultado de la versión instalada y del archivo indicado posteriormente

La APK nueva se actualizó en el mismo teléfono mediante `adb install -r` con
resultado **Success** y se abrió con `am start -W`, **Status: ok**, sin borrar datos.
La pantalla real **Mis suscripciones** mostró:

> OnlyFans rechazó la consulta (HTTP 400). El servidor solicita recargar la página de origen.

> Autenticación sin verificar. No se ha cargado ninguna lista de suscripciones.

El primer mensaje traduce exclusivamente el mensaje reconocido de la respuesta
remota, sin reproducir texto arbitrario ni credenciales. No acredita una causa
más específica ni demuestra que la sesión haya caducado.

El usuario volvió a indicar `~/Descargas/OFBackup-auth.json`. Se sustituyó
el archivo de Download del teléfono mediante USB y se seleccionó con DocumentsUI.
Android reconoció el formato, versión, cuatro campos y fecha. La consulta posterior
en Mis suscripciones siguió mostrando el rechazo anterior. No se ha acreditado
acceso a suscripciones reales ni a publicaciones.

Captura física del rechazo en Mis suscripciones (captura no incluida en el repositorio por privacidad).

Verificación final: **63 pruebas locales aprobadas, 0 fallos**; APK compilada;
`lintDebug` sin errores y con 34 advertencias. Los diez tests nuevos son de
contratos y no equivalen a una prueba superada de autenticación real.

# Importación local de la extensión en Android

## Fuente revisada

La extensión ya cargada en el perfil Default de Chrome apunta a
`~/Descargas` (OF Downloader Exporter 1.0.6). Se revisaron
`manifest.json`, `popup/exporter.js`, `lib/export-data.js` y `content/session.js`.
No se reinstaló ni modificó la extensión y no se leyó el archivo de credenciales
real que pudiera existir en Descargas.

`collectAuth()` recoge `sess` y `auth_id` mediante `chrome.cookies.getAll`.
El content script obtiene `x-bc` de `localStorage.bcTokenSha` y `user_agent`
de `navigator.userAgent`. `buildExport()` construye el siguiente objeto y
`downloadExport()` lo serializa con indentación de dos espacios y salto de línea,
como Blob `application/json`. `chrome.downloads.download` solicita el nombre
`OFBackup-auth.json`, `saveAs: false`, `conflictAction: overwrite`.
La extensión también ofrece envío LAN; el importador Android no utiliza ese flujo.

Ejemplo **completamente ficticio**, idéntico al contrato del exportador:

```json
{
  "format": "ofbackup-auth",
  "version": 1,
  "created_at": "2026-12-18T12:00:00.000Z",
  "auth": {
    "sess": "FICTIONAL-SESSION-NOT-A-CREDENTIAL",
    "auth_id": "123456",
    "x-bc": "FICTIONAL-XBC",
    "user_agent": "Mozilla/5.0 Fictional Test Browser"
  }
}
```

Android ya esperaba `SessionCredentials(sess, authId, xBc, userAgent)` y almacenaba
las claves `sess`, `auth_id`, `x-bc`, `user_agent` mediante `SessionStore`.
El conversor extrae exclusivamente los nombres reales dentro de `auth` y los
valida con `SessionValidator`. No calcula x-bc, no completa campos ausentes y no
interpreta otros formatos, alias ni envoltorios LAN como si fueran exportaciones.

## Uso

1. Instala la APK compilada y desbloquea la aplicación.
2. Abre **Panel → Conectar cuenta → Importar archivo → Seleccionar archivo**.
   También puedes entrar desde el acceso Conectar cuenta de Ajustes.
3. El selector nativo solicita abrir **Descargas**; si el gestor del fabricante
   ignora la ubicación inicial, selecciona **Descargas** en su menú lateral.
4. Selecciona el archivo local `OFBackup-auth.json` que hayas copiado al teléfono.
5. Revisa la confirmación, que solo muestra el formato y la presencia de campos.
   Pulsa **Confirmar importación** para reemplazar la sesión local anterior, o
   **Cancelar** para descartarla sin guardar.
6. La pantalla informa que se guardó cifrado y que la autenticación sigue pendiente
   de tu prueba real. Esta importación no comprueba la cuenta ni inicia descargas.

El archivo se identifica por su contenido, no por su nombre o MIME. Se permiten
JSON UTF-8 con BOM opcional, hasta 64 KiB. Se rechazan JSON mal formado, comentarios,
claves duplicadas, contenido adicional, anidamiento excesivo, formatos/versiones
no compatibles, fechas incorrectas, campos ausentes, tipos incorrectos y valores
que no cumplen los límites de la sesión. Los errores solo nombran campos conocidos.

## Separación y seguridad

- `SessionFileReader`: lectura acotada y decodificación UTF-8 estricta.
- `SessionFileValidator`: JSON estricto, contrato del exportador y conversión a Android.
- `SessionFileImporter`: preparación sin guardar y confirmación explícita con un
  destino de almacenamiento inyectado; no tiene dependencias de red.
- `LocalSessionDocument`: `ACTION_OPEN_DOCUMENT`, documentos locales y abiertos
  como archivo; permiso temporal para el documento elegido, sin acceso general
  al almacenamiento ni conservación del permiso URI.
- `ImportSessionScreen`: selección, errores genéricos, confirmación y resultado.

Los datos se cifran con el almacén existente AES-256-GCM y Android Keystore.
Las copias de seguridad están desactivadas. No se copian documentos a caché ni se
registran valores, nombres de archivo o URI. Los secretos pendientes solo viven
en memoria de la pantalla; no se guardan en Bundle/rememberSaveable. Un reinicio
o recreación de la pantalla requiere volver a seleccionar el archivo.
Se limpian los buffers de bytes usados para lectura y almacenamiento; las cadenas
inmutables de JVM quedan sujetas al recolector de memoria.

La importación no crea solicitudes HTTP ni abre el WebView. Las funciones de
consulta y descarga de la aplicación conservan sus conexiones existentes y solo
se utilizan al salir de este flujo y usarlas. El documento original sigue en
Descargas, fuera del almacén cifrado de la app; el usuario puede eliminarlo tras
importarlo. El filtro local del selector depende de que el proveedor Android
respete `EXTRA_LOCAL_ONLY`.

## Pruebas reproducibles

Los archivos de `android/src/test/resources/session-import/` son ficticios.
`valid-extension-v1.json` se contrastó ejecutando `buildExport()` directamente
desde el código local de la extensión con esos valores de prueba.

```bash
ANDROID_HOME=$HOME/Android/Sdk ./android/gradlew -p android testUnlockCheckUnitTest assembleDebug lintDebug
```

Las pruebas JVM comprueban lectura, límites, UTF-8, reconocimiento exacto de campos,
conversión, errores, ocultación de valores y ausencia de escritura antes de confirmar.
Robolectric comprueba el Intent nativo, ubicación Descargas, filtro local, URI
seleccionada y cancelación. Posteriormente se probó el selector y la validación
con el archivo real en un teléfono físico por ADB; véase el
[informe de prueba física](ANDROID_PRUEBA_FISICA.md). El guardado final y la
autenticación de esa sesión siguen pendientes del usuario.

APK: `android/build/outputs/apk/debug/of-downloader-android-debug.apk`.

Resultado de esta entrega: **53 pruebas aprobadas, 0 fallos** (10 pruebas nuevas),
`assembleDebug` correcto y `lintDebug` sin errores (33 advertencias).
Se verificó la firma de depuración de la APK con `apksigner`.
Para completar el análisis estático también se corrigieron tres errores existentes
en galería/visor: acceso a la actividad mediante `LocalActivity` y uso de la constante
admitida para mostrar barras transitorias en modo inmersivo.

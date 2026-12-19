# Prueba del importador en teléfono físico

Fecha: 18 de diciembre de 2026. Control mediante ADB sobre el teléfono USB;
no se utilizó un emulador ni Robolectric en este recorrido.

## Dispositivo e instalación

- Android 13, API 33.
- ADB detectó dos conexiones del mismo equipo, USB y Wi-Fi. Se eligió USB.
- APK: `android/build/outputs/apk/debug/of-downloader-android-debug.apk`.
- Paquete: `com.tacosandtypescript.ofdownloader`, versión 0.3.0, código 3.
- `adb install -r`: **Success**, actualización sin desinstalar ni borrar datos.
- La fecha original de instalación permaneció en 2026-12-18 18:36:20;
  la actualización quedó en 2026-12-18 19:42:22 (reloj del teléfono).
- Apertura mediante `am start -W`: **Status: ok**. Se observó el Panel y el
  mensaje de que no había una cuenta conectada.

## Recorrido observado

| Comprobación | Resultado físico |
| --- | --- |
| Panel → Conectar cuenta | Correcto; aparece el menú de conexión. |
| Conectar cuenta → Importar archivo | Correcto; botón Seleccionar archivo disponible. |
| Selector nativo | Se abrió DocumentsUI de Android, paquete `com.google.android.documentsui`. |
| Acceso a Descargas | Abrió Download, en almacenamiento local del teléfono. |
| JSON ficticio mal formado | Mostró «El archivo no contiene un objeto JSON válido (sin claves duplicadas ni contenido adicional).» |
| JSON ficticio sin x-bc | Mostró «Falta el campo x-bc o debe ser texto no vacío.» |
| Reintentar tras errores | Permitió abrir el selector otra vez y seguir navegando. |
| Cancelar el selector con Atrás | Volvió a la app y mostró «Selección cancelada. No se ha importado ningún dato.» |
| Archivo real | Se localizó y seleccionó `OFBackup-auth.json` en Download mediante el selector. |
| Procesamiento real | Llegó a la confirmación: formato ofbackup-auth, versión 1, cuatro campos obligatorios y fecha reconocidos. |
| Confirmación | Solo muestra texto informativo y botones; no muestra valores de credenciales. |
| Respuesta de la interfaz | Navegación, selección, errores y reintentos respondieron; no se observaron bloqueos o cierres. |
| Comprobación de proceso | App activa y en primer plano al terminar; 0 FATAL EXCEPTION y 0 señales fatales en el búfer de fallos del proceso actual. |

El archivo real no estaba inicialmente en Download del teléfono. El usuario aclaró
que se encontraba en Descargas del PC. Se transfirió ese archivo al teléfono por
ADB/USB, sin abrirlo en el PC, sin copiarlo de vuelta y sin enviarlo a servicios
externos. El selector nativo terminó encontrándolo en el listado de Download.
Las capturas de ese listado general se omitieron para no incluir otros nombres
de archivos personales.

Los dos errores se provocaron con archivos ficticios en una carpeta temporal
creada exclusivamente para esta prueba. No se guardaron credenciales ficticias.
Al terminar se eliminaron únicamente esos tres archivos de prueba, su carpeta
vacía y el XML temporal de inspección de la interfaz. Se conservaron los datos
de la aplicación y el archivo real copiado a Download.

## Capturas reales sin credenciales

- Menú Conectar cuenta (captura no incluida en el repositorio por privacidad).
- Importar archivo (captura no incluida en el repositorio por privacidad).
- Selector nativo con archivos ficticios (captura no incluida en el repositorio por privacidad).
- Error de JSON (captura no incluida en el repositorio por privacidad).
- Error de campo ausente (captura no incluida en el repositorio por privacidad).
- Cancelación del selector (captura no incluida en el repositorio por privacidad).
- Confirmación del archivo real (captura no incluida en el repositorio por privacidad).

## Estado final y alcance

El teléfono queda en **Confirmar importación**, con el archivo real preparado.
Para guardarlo, el usuario debe pulsar **Confirmar importación**; para descartarlo,
**Cancelar**. No se pulsó el botón de confirmación durante esta prueba.
La pantalla advierte que confirmar sustituye la sesión local anterior.

Se ha probado físicamente la instalación, apertura, navegación, selección,
validación real y confirmación previa. **No se ha probado el guardado final de
esta sesión ni la autenticación de la cuenta.** Tampoco se iniciaron descargas.
La ausencia de fallos durante este recorrido no acredita estabilidad prolongada
ni equivale a una captura de tráfico de red.

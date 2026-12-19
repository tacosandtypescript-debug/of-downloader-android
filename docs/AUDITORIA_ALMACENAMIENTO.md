# Auditoría de almacenamiento privado y cifrado

Dispositivo: dispositivo de prueba, Android 13. Build debug. Fecha: 2026-12-18.
Las comprobaciones se hicieron con listados de archivos, cabeceras, entropía y consultas a MediaStore;
**no se copió ni se mostró contenido privado** (capturas con la zona de contenido pixelada).

## Qué está cifrado y qué no

| Elemento | Estado |
|---|---|
| Imágenes y vídeos descargados | **Cifrados** AES-256-GCM, por bloques de 64 KiB, clave aleatoria por archivo |
| Miniaturas (imágenes y fotograma de vídeo) | **Cifradas** con el mismo formato (`vault/t/`) |
| Clave de cada archivo | Guardada **envuelta** en la cabecera por una clave AES-256 no exportable del Android Keystore (alias `of_media_master`). Ninguna clave en el código ni en claro en disco |
| Nombres de archivo | Opacos: HMAC-SHA256 con clave secreta (en la bóveda cifrada de secretos). No revelan creador, fecha ni publicación |
| `.nomedia` | Presente en `vault/`, **solo como capa extra**; no es la protección |
| Sesión de OnlyFans, respuesta de recuperación | Cifradas con Keystore (ya antes) |
| **Base de datos Room** (nombre/usuario del creador, ids de publicación, nombre lógico con fecha, duración) | **NO cifrada.** Está en almacenamiento privado, fuera de copias de seguridad, pero no cifrada. Cifrarla exigiría SQLCipher; no se ha hecho |
| Ajustes | No cifrados (no contienen contenido) |

## Formato `.ofm`
Cabecera (72 B): `OFM1`, IV de envoltura, clave de archivo envuelta (+etiqueta), prefijo de nonce.
Bloque *i*: AES-GCM con nonce = prefijo‖*i* y la cabecera como AAD. Pie autenticado con la longitud total.
- Cada bloque se autentica **antes** de entregar datos: un bit alterado, un bloque reordenado, un archivo
  truncado o ampliado, o una clave maestra distinta se **rechazan** (probado en 11 pruebas unitarias).
- Acceso aleatorio: el vídeo se puede buscar (seek) sin descifrar todo.

## Reproducción y visualización sin archivos en claro
- Imágenes y miniaturas: se descifran a un `Bitmap` en memoria (`VaultImage`); Coil ya no lee archivos.
- Vídeo: `VaultDataSource` (Media3) descifra bloque a bloque en memoria. No hay archivo temporal.
- Caché de disco de Coil **desactivada** (las vistas previas remotas de creadores ya no se guardan en
  `cache/`; se recargan de la red). Se borra la caché antigua al arrancar.
- Las cachés de memoria se vacían al pasar a segundo plano con la galería bloqueada.

## Descargas
El flujo de red se cifra al escribirse en `<nombre>.ofm.part` (nunca hay copia en claro). La reanudación
tras pausa/corte se conserva (se retoma desde el último bloque completo). Al terminar se cierra el pie,
se verifica la longitud y se renombra. El motor, los reintentos y la cola no cambian.

## Migración (archivos que ya existían en claro)
Para cada archivo: cifrar → descifrar todo y comparar SHA-256 con el original → comprobar longitud →
actualizar la ruta en la base de datos → solo entonces sobrescribir con ceros y borrar el original.
Si algo falla, el original se conserva y se reintenta en el siguiente arranque. Es idempotente.
Resultado en el dispositivo de prueba: 3 archivos (1 imagen, 2 vídeos) migrados, 0 fallos; `files/media` ya no existe.

## Compartir (excepción explícita)
Aviso previo («saca los archivos de la privacidad… OF Media no puede controlarla»), después PIN/biometría.
Solo los archivos elegidos se descifran a una copia temporal en `cache/share/` y se entregan por
`FileProvider` con permiso temporal. La copia se borra (sobrescrita) a los 5 min como máximo y al reiniciar.
**La copia que recibe otra app queda fuera de nuestro control.** Nada se exporta automáticamente.

## Otras protecciones
- `allowBackup=false` + `fullBackupContent` y `dataExtractionRules` excluyen todo (nube y transferencia).
- Notificación de descargas: sin nombre de creador, sin miniaturas, visibilidad `SECRET`.
- Borrado: sobrescritura con ceros + `delete()`. **En memoria flash/F2FS no garantiza el borrado físico**;
  el contenido ya estaba cifrado, que es la protección real.
- `FLAG_SECURE` (capturas y «recientes») se aplica **solo en builds release**; en el build debug instalado
  está desactivado a propósito (para poder documentar la interfaz). **Pendiente de tu decisión** si
  quieres activarlo también en debug.

## Resultados de la auditoría en el dispositivo de prueba
| Prueba | Resultado |
|---|---|
| Antes: archivos en claro | Había JPEG/MP4 reales (cabeceras `FFD8FFE0` y `ftyp`) en `files/media/<creador>/…` |
| Descargar 1 imagen y 1 vídeo | OK, ambos aparecen como `.ofm` |
| MediaStore (imágenes, vídeo, archivos) propiedad de la app | **0 filas** |
| `/sdcard`: archivos nuevos, `Android/data`, `Android/media` de la app | **Nada** |
| Cabecera de los `.ofm` | `OFM1`, entropía 7,999–8,000 bits/byte; sin firmas `moov`/`ftyp`/`JFIF`/`Exif` (una coincidencia de 3 bytes `FFD8FF` aparece por azar en archivos de decenas de MB, esperable en datos aleatorios) |
| `cache/` | Sin imágenes ni vídeos (quedan restos de WebView antiguo: código JS y registros ANR, no medios) |
| Abrir imagen desde la app | OK |
| Reproducir vídeo, incluido seek | OK; los fotogramas avanzan, sin errores de integridad |
| Cerrar, reabrir y repetir | OK, los 3 archivos siguen disponibles |
| El PIN protege el acceso | OK: la galería pide PIN tras cada reinicio |
| Aviso de compartir y copia temporal | OK; la copia temporal se borró al reiniciar la app |
| Borrado desde la app | OK: se elimina el `.ofm` y su miniatura |

## No verificado
- No se abrieron las apps Galería del sistema ni Google Fotos: se comprobó lo que ellas indexan (MediaStore y almacenamiento público).
- No se probó el envío real a otra app, ni el desbloqueo biométrico.
- La clave del Keystore no exige autenticación de usuario por uso: protege contra extracción de archivos,
  no contra un dispositivo con root controlando el proceso de la app.

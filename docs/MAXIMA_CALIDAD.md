# Descarga en máxima calidad

Una única selección (`engine/MediaQuality.kt`, usada por `MediaExtraction.classify`) sirve a descargas individuales, masivas y a la sincronización de contenido nuevo (`CreatorCache` y `DownloadJobRunner` pasan por ella). El motor de descargas, el cifrado y la bóveda no cambian.

## Qué versión se elige
- Candidatas: `files.source`, `source`, `original` (nivel **original**); `files.full` y sus `sources[]`, `videoSources` (por altura: 1080 > 720 > 240; `source`/`original` = original); `url`/`src`/`download` directos.
- Nunca: `thumb`, `preview`, `squarePreview`, ni listas HLS/DASH; tampoco enlaces no-HTTPS. Una URL que la API da como miniatura no se descarga aunque aparezca también como «directa».
- Orden: si dos versiones declaran resolución, gana la de más píxeles; si no, original > completa > directa; luego mayor tamaño declarado.
- Si la cuenta solo recibe miniatura/vista previa, el medio no se guarda (estado PREVIEW_ONLY) y se informa; no se sustituye el original por una vista previa.
- Si hay un original anunciado que no se puede usar (p. ej. solo en HLS) y existe otra versión directa, se descarga la mejor alternativa y se informa al terminar: «Completada. N con la mejor alternativa…».
- Contenido bloqueado/DRM sigue omitido; no se intenta eludir nada.

## Verificación antes de guardar (`MediaDownloader`)
- `Content-Type` debe ser imagen, vídeo u octet-stream (si no, fallo).
- El primer bloque no puede ser una página de error (HTML/JSON/texto).
- Tamaño recibido = tamaño anunciado (`Content-Length` / `Content-Range`), salvo con `Content-Encoding`; si no coincide se descarta y se reintenta.
- Verificación de integridad cifrada ya existente (pie autenticado + longitud).
- Se guardan los bytes tal cual: sin recompresión, redimensionado ni conversión. Las miniaturas cifradas de la galería son solo para mostrar y no sustituyen al archivo.

## Pruebas
`MediaQualityTest` (9 casos: original > completa, ignora miniatura, resolución de vídeo más alta, `sources[]`, solo vista previa, miniatura repetida como directa, original en HLS con alternativa, bloqueado, no-HTTPS, comprobaciones de integridad) y los existentes. Suite total 109/109.

## No verificado
- No he hecho una descarga real para comparar tamaños con la versión anterior: no la pedías y la estructura exacta de la respuesta de OnlyFans solo la conozco por los campos que el proyecto ya manejaba y por el formato documentado; si la API usa otros campos, la selección caerá en `files.full`/`url` como antes.
- Las descargas ya guardadas antes de este cambio no se vuelven a bajar.

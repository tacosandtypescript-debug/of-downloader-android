# AGREGADO 9 — Optimización, caché y navegación (informe)

Medido en dispositivo de prueba (Android 13), compilación debug, bóveda de 170 medios reales (80+32 imágenes, 58 vídeos).
Recorrido de prueba: 3 vueltas Creadores→Descargas→Inicio, Galería (PIN), creador, pestaña, desplazar, abrir visor, volver.

## Cargas repetidas detectadas (análisis antes de tocar)
1. Creadores (suscripciones) volvía a pedir `me()` + todas las páginas de suscripciones a OnlyFans en CADA entrada a la pestaña.
2. Inicio llamaba a `verify()` (API) en cada entrada.
3. Galería de un creador: pestaña, búsqueda, orden y favoritos eran `remember`: se perdían al abrir el visor; la lista arrancaba vacía (pantalla «No hay…») y la posición de desplazamiento no se recuperaba.
4. Cada pantalla abría su propia consulta Room (31 en el recorrido) con lista inicial vacía.

## Cambios
- `GalleryRepository`: consultas compartidas (`creatorsState`, `favoritesState`, `creatorMediaState`, `DownloadManager.jobsState`) con último valor en memoria 60 s y agrupación de ráfagas (120 ms).
- `UiCache` (solo memoria): suscripciones (10 min) y verificación de cuenta (5 min), ligadas a la cuenta; se vacía al bloquear la app junto con la caché de imágenes descifradas.
- Galería: `rememberSaveable` + `LazyGridState` elevado; precarga acotada de 6 miniaturas tras las visibles; calentamiento de álbumes y del primer creador tras el desbloqueo.
- `VaultImage`: si la miniatura ya está en RAM se dibuja en el primer cuadro.
- Visor (turno anterior): miniatura inmediata + imagen a 2048 px máx.

## Resultados del recorrido (antes → después)
| Métrica | Antes | Después |
|---|---|---|
| Llamadas `me()` a la API | 9 | 2 |
| Peticiones HTTP a la API | 13 | 3 |
| Consultas Room de álbumes | 31 | 0 (compartida y ya caliente) |
| Consultas Room de medios del creador | 6 | 1 |
| Primer cuadro de la galería del creador | `items=0` (vacío) 59–240 ms, lista a ~240–310 ms | lista ya presente en el primer cuadro (+62 ms) |
| Pestaña al volver del visor | se reiniciaba a Imágenes | se conserva |
| Posición al volver del visor | perdida | conservada (índice 126 de 138 en la prueba) |

Desplazamiento de la rejilla (138 elementos, 18 pasadas): 732 cuadros, 8,6 % con retraso, p50 10 ms, p90 16 ms, p99 48 ms. PSS 182 MB al arrancar → 247 MB tras desplazar (Java 21 MB, gráficos 70 MB). CPU en reposo 0 %.
No existe medición «antes» de RAM/CPU de desplazamiento (no se conservó una compilación previa): se informa solo el «después».

## Cifrado
340 archivos `.ofm` (170 medios + 170 miniaturas): todos con cabecera `OFM1`, ninguna firma JPEG/PNG/MP4 en los primeros 256 B de 30 muestreados; 0 temporales `.part/.tmp`; `cache/` solo contiene 2 archivos de bloqueo vacíos. No se cambió AES-256-GCM, Keystore, PIN, sesión, cookies ni descargas.

## No realizado / límites
- No se probaron 10 ni 50 creadores, ni galerías de 500 o 1.000 archivos: solo hay 2 álbumes y 170 medios reales; no se generaron datos falsos.
- Los avatares remotos siguen sin caché en disco (decisión de seguridad previa: sin copias en claro); solo caché de memoria de Coil.
- Las suscripciones no se guardan en disco: tras reiniciar la app se vuelven a pedir una vez.

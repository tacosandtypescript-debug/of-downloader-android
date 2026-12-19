# Informe de pruebas — dispositivo de prueba (Android 13)

APK: `android/build/outputs/apk/debug/of-downloader-android-debug.apk` (debug, ~32 MiB).
Pruebas unitarias: 71 ejecutadas, 0 fallos.

| # | Prueba | Resultado |
|---|--------|-----------|
| 1 | Importar sesión correcta | OK — vista previa sin valores, confirmación, SESIÓN VÁLIDA |
| 2 | Archivo malformado | OK — error claro, la sesión previa no se toca |
| 3 | Faltan campos obligatorios | OK — "Falta el campo sess…" |
| 4 | Verificar sesión válida | OK — OnlyFans confirmó la autenticación |
| 5 | Sesión expirada/rechazada | PARCIAL — no se pudo provocar un 401/403 real; con valores falsos OnlyFans respondió 400 (firma) y la app lo trató como ERROR DE CONEXIÓN. EXPIRADA/INVÁLIDA solo verificadas con pruebas unitarias |
| 6 | Error de red ≠ inválida | OK — sin Internet: ERROR DE CONEXIÓN, sesión intacta |
| 7 | Reemplazar y eliminar sesión | OK — la galería no cambia |
| 8 | Descargas intactas | OK — md5 de los 3 archivos idéntico antes/después |
| 9 | Imágenes y vídeos | OK tras corregir 3 fallos (visor se cerraba, decodificador ocupado → fallback, rotación recreaba la actividad). Play/pausa, ±10 s, barra, pantalla completa horizontal verificados; imagen abre correctamente |
| 10 | Crear/confirmar/cambiar PIN | OK — también PIN antiguo rechazado tras el cambio |
| 11 | Bloquear/desbloquear galería; recuperación | OK |
| 12 | Reiniciar app (force-stop) | OK — sesión, PIN y archivos persisten |

No probado: biometría (sin huella/rostro registrado en las pruebas), opciones de bloqueo de 1/5/15 min, diálogo de compartir con PIN.

# AGREGADO 10 — Doble PIN y protección de la bóveda

- PIN de inicio (APP) y PIN de la bóveda (GALLERY): hashes PBKDF2-HMAC-SHA256 600.000 it. con sal, independientes. El PIN de inicio no recupera claves ni descifra (`prepare` vacío en `LockScreen`).
- `VaultLocked`/`VaultGate`: Creadores, Descargas, Galería, álbumes, visor e importación («Compartir») usan el mismo PIN y el mismo desbloqueo. Etapas reales: verificar → «Desencriptando bóveda privada…» (claves) → «Preparando imágenes y vídeos…» (índice) → «¡Acceso concedido!».
- Inicio oculta cifras, nombres y actividad mientras la bóveda está bloqueada.
- Bloqueo: `MainActivity.onStop` + `ACTION_SCREEN_OFF` (inmediato); por defecto «al salir» (0 min). La bóveda se bloquea al salir de su zona de pantallas.
- `FLAG_SECURE` siempre (también depuración), `setRecentsScreenshotEnabled(false)` y `TaskDescription` negro: tarjeta negra en «recientes».
- Notificaciones de descarga: genéricas y con visibilidad SECRET (sin cambios).
- Los espejos/capturas de pantalla de la app salen en negro (efecto buscado).

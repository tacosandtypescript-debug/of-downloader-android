# Importar fotos y vídeos desde «Compartir» de Android (AGREGADO 8)

- Manifiesto: `MainActivity` (singleTask) con filtros `ACTION_SEND` y `ACTION_SEND_MULTIPLE` para `image/*`, `video/*` (y `*/*` en el envío múltiple, para mezclas). Solo se aceptan URI `content://` con permiso temporal; `file://` se rechaza.
- `MainActivity.handleShare` deja las URI en `AppContainer.pendingImport` (memoria). Nada se lee hasta que la app está desbloqueada y el usuario pulsa «Guardar en bóveda privada».
- `imports/ImportManager`: lee cada URI en flujo, cifra mientras copia (AES-256-GCM, DEK protegida por Android Keystore, el mismo `VaultWriter` de las descargas), vuelve a descifrar y compara longitud y SHA-256 con el original, y solo entonces publica el archivo y su fila de índice. Si falla, borra el parcial. Nunca modifica ni borra el original.
- Destinos: «Álbum personal» (id −1000), álbumes existentes o nuevos (ids ≤ −1000; no chocan con creadores ni con Favoritos −1).
- No toca descargas, sesión, cookies, PIN ni el motor de descarga.

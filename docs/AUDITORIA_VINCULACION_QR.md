# Auditoría de la vinculación extensión ↔ OF Downloader y diseño del sistema QR

Estado: **auditoría del sistema actual. No se ha modificado ni eliminado nada.** Todo lo que se afirma como «existe» se ha leído en el código. Lo que aparece como «propuesta» no existe todavía.

## 1. Qué hay hoy

### 1.1 Dónde está la extensión

- Nombre: **OF Downloader Exporter**, versión **1.0.6** (Chrome, Manifest V3). Hay también una 1.0.7 para Firefox.
- El código vive en un **repositorio aparte**: `tacosandtypescript-debug/of-downloader-browser-extensions`. En este equipo solo está el artefacto `of_downloader_exporter-chrome-1.0.6.zip` (en Descargas) y una copia descomprimida incompleta. Las fuentes del ZIP son JavaScript sin empaquetar, así que son legibles.
- Archivos: `manifest.json`, `popup/exporter.{html,js,css}`, `content/session.js`, `lib/export-data.js`, `tests/extension.test.mjs`.
- Tecnología: JavaScript puro (módulos ES), sin frameworks ni dependencias.

### 1.2 Cómo captura la sesión

1. `content/session.js` (solo en `onlyfans.com`) responde al popup con `localStorage.bcTokenSha` (el `x-bc`) y el `User-Agent`.
2. `popup/exporter.js` lee con `chrome.cookies.getAll` las cookies `sess` y `auth_id`.
3. `lib/export-data.js` construye `{format:"ofbackup-auth", version:1, created_at, auth:{sess, auth_id, x-bc, user_agent}}`.
4. Permisos: `activeTab`, `cookies`, `downloads`; hosts `onlyfans.com`, `*.onlyfans.com` y **`http://*/*`**.

### 1.3 Las dos vías de salida actuales

| Vía | Cómo funciona | Quién la recibe |
|---|---|---|
| Archivo | Botón «Exportar»: guarda `OFBackup-auth.json` en Descargas, en texto plano. | La app Android lo importa con el selector de archivos (`SessionFileValidator`); el CLI con `of importar`. |
| Red local | Botón «Buscar OF Downloader en mi red» o enlace rápido: `fetch` por HTTP al puerto **8765**. | **Solo el CLI de Python** (`of recibir-cookie`, opción [11]). |

**Corrección importante:** la app Android **no** tiene servidor local ni participa en la red local. El mecanismo de red local existe únicamente entre la extensión y el CLI de escritorio/Termux (`ofbackup_cli.py`, función `receive_credentials_locally`). A Android solo llega por archivo.

### 1.4 Protocolo de red local (puerto 8765, HTTP sin cifrar)

- `GET /discover` → `{ok, app:"OF Downloader", version, pairing:true}`.
- `POST /pair` → devuelve un `token` (`secrets.token_urlsafe(18)`), ligado a la IP que lo pidió.
- `POST /upload` con `{code, token, auth}` → valida y guarda con `save_credentials`.
- El servidor escucha en `0.0.0.0`, dura 300 s por defecto, y se apaga tras recibir.
- Código de 6 dígitos (`secrets.randbelow`), comparado en tiempo constante.
- Filtro de origen: solo extensiones del navegador y dominios de OnlyFans, o sin `Origin` (curl).
- El QR de `of recibir-cookie --qr` solo contiene `http://IP:8765/?code=NNNNNN`, sin cookies.

### 1.5 Qué depende de la red local

- `ofbackup_cli.py`: `receive_credentials_locally`, `receiver_origin_allowed`, menú [11], comando `recibir-cookie`, `print_receiver_qr`.
- `backend/auth.py`: envoltorio (`port=8765`).
- Extensión: `findReceiver`, `candidateReceiverUrls`, `pairReceiver`, `sendLocalExport`, `parseReceiverLink`, `normalizeReceiverUrl`, `validateReceiverCode`; el bloque «Enviar directo por Wi-Fi» de `exporter.html`; el permiso `http://*/*`.
- Pruebas: `tests/test_hardening.py` (receptor), `tests/test_cli.py` (línea 963), `extension.test.mjs`.
- Documentación: `README_CLI_ESCRITORIO.md`, `INSTRUCCIONES.txt`, `PRIVACY.md` de la extensión.

### 1.6 Hallazgos de seguridad del sistema actual

| # | Gravedad | Hallazgo |
|---|---|---|
| 1 | **Alta** | `findReceiver` prueba ~1.020 direcciones (`192.168.1.x`, `192.168.0.x`, `192.168.43.x`, `10.0.0.x` y algunas fijas) y **confía en el primer equipo que responda** `app:"OF Downloader"` a `/discover`. Después le envía la sesión completa. Cualquier equipo de la red que imite esa respuesta recibiría `sess`, `auth_id`, `x-bc` y el `User-Agent`. La extensión no autentica al receptor. |
| 2 | **Alta** | Todo viaja por **HTTP sin cifrar**: la sesión completa es legible para cualquiera que capture tráfico en esa Wi-Fi. |
| 3 | Media | El código tiene 6 dígitos (1.000.000 de combinaciones) y en el código revisado **no se ve límite de intentos**. Sigue siendo válido durante todo el tiempo del receptor. |
| 4 | Media | Permiso `http://*/*`: mucho más amplio de lo necesario para el uso real. |
| 5 | Media | La vía de archivo deja `OFBackup-auth.json` en texto plano en Descargas hasta que se borra. |
| 6 | Baja | `PRIVACY.md` afirma que no hay servidores intermedios; dejará de ser cierto con un relé y habrá que actualizarlo. |

### 1.7 Infraestructura de backend existente

- `backend/` es Python **local** (`web_dashboard.py`, cola de descargas, modelos). No hay servidor público, ni servicio de emparejamiento, ni configuración de nube (`wrangler`, `fly.toml`, `render.yaml`, `Procfile`: ninguno).
- **Conclusión: no hay nada reutilizable para emparejar por internet.** Un emparejamiento entre redes distintas necesita un punto de encuentro accesible desde ambas. No se puede suponer que existe.

### 1.8 Estado de Android para escanear QR

- Tiene el permiso `CAMERA` (lo usa la foto de intrusos), pero **no** incluye CameraX ni decodificador de QR.
- `SessionManager.save(credentials)` guarda cifrado con el Keystore (`SecureVault`) y `SessionFileValidator.validate` ya comprueba el formato. El QR debe enganchar ahí, sin duplicar validación ni almacenamiento.
- `ConnectScreen` ya tiene la confirmación «Confirmar y guardar» / «Cancelar» y avisa cuando se reemplaza una sesión.

## 2. Diseño descartado y diseño vigente

La propuesta inicial con un relé en Internet y la alternativa por red local **se descartaron**: no se quiere Internet, servidores, red local, IP ni puertos. Una extensión Manifest V3 tampoco puede abrir un servidor local.

El diseño vigente transfiere la sesión **solo con códigos QR**, sin ninguna red. Está descrito, con su prueba de capacidad, en [VINCULACION_QR_SIN_RED.md](VINCULACION_QR_SIN_RED.md).

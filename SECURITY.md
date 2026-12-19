# Política de seguridad

## Qué considerar sensible

OF Downloader maneja credenciales de sesión de OnlyFans (`sess`, `auth_id`,
`x-bc`, `User-Agent`). Cualquier fallo que permita leerlas, escribirlas o
enviarlas a terceros es un problema de seguridad prioritario.

## Identificador público de la aplicación (`DEFAULT_APP_TOKEN`)

`DEFAULT_APP_TOKEN` tiene el mismo valor en `android/.../engine/SigningRules.kt`,
`backend/constants.py` e `ios/of_ios/api.py`. **No es un secreto.** Motivos comprobados en el código:

- Se envía como cabecera `app-token` en cada petición. No es una clave de HMAC: la firma `sign`
  es el SHA-1 de `static_param`, el timestamp, la ruta y el `auth_id`, y no usa el token.
- Es igual en todas las instalaciones, así que cualquiera que descompile la app lo obtiene.
- Ya estaba en el historial público del repositorio (commit `6b0c043`) y aparece en dos
  repositorios públicos de reglas de terceros.
- Por sí solo no da acceso a ninguna cuenta. La autenticación depende de `sess`, `auth_id` y
  `x-bc`, que vienen de la sesión que importa el usuario y no están en el código.

Por eso no se traslada a un servidor ni se sustituye por otro valor fijo. Si OnlyFans lo
cambiara, las reglas remotas pueden traer un `app-token` distinto, que la app usa en lugar del
valor por defecto.

Superficies que conviene revisar antes de reportar:

- `ofbackup_cli.py` — CLI de escritorio/Termux (importa `OFBackup-auth.json`; ya no tiene receptor de red).
- `backend/web_dashboard.py` — dashboard local (solo `127.0.0.1`, con token).
- `backend/auth.py` — fachada de credenciales.
- `android/` — app Android nativa (Kotlin), sin WebView.

## Cómo reportar

**No abras un issue público con cookies, capturas de terminal con secretos ni
archivos `OFBackup-auth.json`.**

Usa la pestaña **Security → Report a vulnerability** del repositorio (GitHub
Security Advisories) para que el informe llegue de forma privada.

Incluye:

1. Versión de la app (`of` o el archivo `backend/constants.py`).
2. Plataforma (Termux, Linux, Windows, a-Shell/iOS).
3. Pasos para reproducirlo, sin credenciales reales.
4. Impacto que crees que tiene.

## Transferencia de sesión extensión → app

No existe ningún receptor ni servidor de red local: se eliminó el envío por
Wi-Fi. La sesión llega a la app Android solo por QR y cámara (sin red):

- El QR contiene el paquete cifrado con AES-256-GCM; la clave sale de un código
  aleatorio de 12 caracteres (PBKDF2-HMAC-SHA256, 600.000 iteraciones) que se
  muestra aparte y nunca va dentro del QR.
- Cada transferencia caduca a los 3 minutos, admite 5 intentos de código y solo
  puede importarse una vez.
- La app pide confirmación antes de reemplazar una sesión existente.
- Quien fotografíe el QR y el código a la vez podría descifrarlos: no los
  muestres en público ni los compartas.

La importación manual de `OFBackup-auth.json` sigue disponible.

## Buenas prácticas para usuarios

- No publiques `OFBackup-auth.json`, `auth.json`, `settings.json` ni logs.
- Si una cookie se filtró, cierra esa sesión en el navegador y genera otra.
- Usa solo contenido al que tu cuenta tenga acceso legítimo.

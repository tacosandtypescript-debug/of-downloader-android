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

- `ofbackup_cli.py` — receptor HTTP local que recibe la cookie desde la extensión.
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

## Modelo de confianza del receptor local

El receptor escucha en la red local porque la extensión del navegador necesita
enviarle la cookie. Sus defensas son:

- Solo acepta peticiones de extensiones de navegador o de OnlyFans; cualquier
  web de terceros recibe `403` y no puede leer la respuesta de `/pair`.
- Compara el código y el token en tiempo constante.
- El token de emparejamiento solo vale desde la IP que lo pidió.
- Se apaga al primer uso correcto o al agotarse el tiempo.

Aun así, úsalo en una Wi-Fi de confianza o en tu propio hotspot y no lo dejes
abierto más de lo necesario.

## Buenas prácticas para usuarios

- No publiques `OFBackup-auth.json`, `auth.json`, `settings.json` ni logs.
- Si una cookie se filtró, cierra esa sesión en el navegador y genera otra.
- Usa solo contenido al que tu cuenta tenga acceso legítimo.

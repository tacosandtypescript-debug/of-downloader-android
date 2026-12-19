<p align="center">
  <img src="docs/banner.svg" alt="OF Downloader" width="100%">
</p>

<p align="center">
  <a href="https://github.com/tacosandtypescript-debug/of-downloader/actions/workflows/ci.yml">
    <img src="https://github.com/tacosandtypescript-debug/of-downloader/actions/workflows/ci.yml/badge.svg" alt="CI">
  </a>
</p>

<p align="center">
  <strong>OF Downloader · menú de terminal para Termux, Linux y Windows.</strong>
</p>

<p align="center">
  <a href="#instalación-rápida">Instalación</a>
  ·
  <a href="#dashboard-web-solo-pc">Dashboard</a>
  ·
  <a href="#extensión-del-navegador">Extensión</a>
  ·
  <a href="#conectar-la-cuenta">Conectar cuenta</a>
  ·
  <a href="#google-drive">Google Drive</a>
  ·
  <a href="#actualizar">Actualizar</a>
</p>

> [!IMPORTANT]
> OF Downloader no evita suscripciones, pagos ni restricciones. Solo organiza
> descargas de contenido disponible para tu propia cuenta. Úsalo respetando los
> derechos de los creadores, las condiciones del servicio y la ley aplicable.

## Qué hace

- Abre un menú simple con el comando `of`.
- Funciona en Termux, Linux y Windows.
- En Linux y Windows incluye un dashboard local para el navegador.
- Conecta la cuenta usando la extensión `OF Downloader Exporter`.
- Puede recibir la cookie desde la extensión por red local.
- Lista perfiles suscritos activos cuando OnlyFans los devuelve.
- Descarga perfiles completos por usuario/enlace y publicaciones por enlace.
- Incluye una variante nativa para a-Shell/iOS basada únicamente en Python
  estándar, con menú interactivo y preparación local del motor.
- Muestra progreso, resumen y logs visibles.
- Puede subir archivos nuevos a Google Drive usando `rclone`.
- Permite actualizar la app desde el menú.

Versión actual del CLI multiplataforma: `2.17.11`
Motor nativo para a-Shell/iOS: `2.18.1`

## Links rápidos

- App principal: https://github.com/tacosandtypescript-debug/of-downloader
- Extensiones: https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions
- Descargar ZIP del repo: https://github.com/tacosandtypescript-debug/of-downloader/archive/refs/heads/main.zip

## Instalación rápida

### Termux / Android

Instala Termux desde F-Droid o GitHub. No uses la versión antigua de Google Play.

```bash
pkg update -y
pkg install -y git
git clone https://github.com/tacosandtypescript-debug/of-downloader.git
cd of-downloader
bash instalar-termux.sh
of
```

### Linux

```bash
sudo apt update
sudo apt install -y git
git clone https://github.com/tacosandtypescript-debug/of-downloader.git
cd of-downloader
bash instalar-linux.sh
of
```

### Windows

Abre PowerShell:

```powershell
winget install -e --id Git.Git
git clone https://github.com/tacosandtypescript-debug/of-downloader.git "$env:USERPROFILE\of-downloader"
cd "$env:USERPROFILE\of-downloader"
powershell -NoProfile -ExecutionPolicy Bypass -File .\instalar-windows.ps1
```

Abre una terminal nueva y ejecuta:

```powershell
of
```

El instalador de Windows intenta preparar Python 3.12, FFmpeg y rclone con
`winget`. No uses Python 3.13 para esta app en Windows.

## Dashboard web (solo PC)

El dashboard está disponible únicamente en Linux y Windows. No se muestra en
Termux y el frontend bloquea navegadores móviles o tablets.

Desde el menú ejecuta `of` y elige:

```text
[13] Dashboard
```

También puede abrirse directamente:

```bash
of dashboard
```

El servidor escucha solo en `127.0.0.1` y abre una dirección similar a
`http://127.0.0.1:8766`. Si ese puerto está ocupado, prueba automáticamente los
siguientes. El terminal debe permanecer abierto mientras se usa el panel.

El navegador recibe esa dirección con la clave de la sesión en el fragmento
(`http://127.0.0.1:8766/#token=...`). Ese fragmento no se envía al servidor, así
que ninguna otra web abierta en tu PC puede leerlo ni usar el panel. Por eso,
si abres `http://127.0.0.1:8766` a mano —sin el fragmento— el panel avisa de que
falta la clave y no deja hacer nada: ábrelo siempre con `of dashboard` o con el
enlace que imprime la terminal.

Desde el dashboard se puede:

- Cargar y guardar `OFBackup-auth.json` con arrastrar y soltar.
- Probar la sesión sin mostrar los valores privados.
- Consultar las suscripciones activas.
- Añadir perfiles, enlaces o IDs a una cola secuencial.
- Pausar, reanudar o cancelar la descarga activa.
- Abrir la carpeta configurada y consultar el estado de Google Drive.

Las credenciales nunca se devuelven al navegador después de guardarlas. El
servidor escribe `sess`, `auth_id`, `auth_uid`, `x-bc`, `User-Agent` y el
`app-token` público en el archivo privado que ya usa OF-Scraper; el navegador
solo recibe de vuelta la confirmación.

## Descargar un perfil completo

La descarga de perfil recorre todo el contenido que tu cuenta puede consultar:
Timeline, archivados, fijados, historias, streams, perfil y compras. Usa todos
los posts, fuerza el reescaneo y desactiva las cachés del motor para evitar que
una ejecución anterior o incompleta oculte contenido.

Durante la descarga se muestra una barra viva con el estado y el contador
`Total descargado/total`. En perfiles completos puedes pulsar `P` y Enter para
pausar OF-Scraper y sus procesos hijos, cambiar de red y pulsar `R` y Enter para
reanudar. Si el motor no informa un total, se muestra el total descargado sin
inventar una cantidad restante.

Estos controles funcionan dentro de la CLI en Linux y Termux; el lanzador deja
el teclado al menú y Python toma el control solo durante la descarga. OF-Scraper
no puede ejecutarse dentro de a-Shell, pero el repositorio incluye un motor iOS
nativo y reducido en `ios/`, basado únicamente en Python estándar. Ese motor no
usa SSH ni Termux y descarga secuencialmente los medios directos accesibles.

Desde el menú elige `[2] Descargar perfil por usuario o enlace`, o ejecuta:

```bash
of usuario NOMBRE
of "https://onlyfans.com/NOMBRE"
```

La opción `[1]` permite elegir un perfil de tus suscripciones y muestra un
conteo previo antes de confirmar la descarga completa. Las emisiones en vivo no
se incluyen porque no son contenido histórico descargable. Los archivos ya
existentes se conservan y el resumen final distingue archivos nuevos, omitidos
y fallos.

La deteccion previa tambien consulta el area `Purchased` para identificar
contenido comprado o bloqueado cuando OnlyFans lo entrega a la sesion. Si solo
devuelve los totales del perfil, veras "medios declarados" y el detalle de
accesibles/bloqueados quedara como "no informado"; no significa que el perfil
este vacio.

## Extensión del navegador

La extensión se usa para conectar tu cuenta sin pegar cookies manualmente.

Descargas:

- Chrome / Chromium:
  https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions/raw/main/artifacts/of_downloader_exporter-chrome-1.0.6.zip
- Firefox:
  https://github.com/tacosandtypescript-debug/of-downloader-browser-extensions/raw/main/artifacts/of_downloader_exporter-firefox-1.0.7.zip

### Instalar en Chrome / Chromium

1. Descarga el ZIP de Chrome.
2. Descomprime el ZIP.
3. Abre `chrome://extensions`.
4. Activa **Modo de desarrollador**.
5. Pulsa **Cargar descomprimida**.
6. Selecciona la carpeta que contiene `manifest.json`.

Si Chrome dice que falta el manifiesto, seleccionaste la carpeta equivocada.
Entra una carpeta más adentro hasta ver `manifest.json`.

### Instalar en Firefox

Usa el ZIP de Firefox o el complemento firmado desde Mozilla Add-ons si ya está
aprobado en tu cuenta.

## Conectar la cuenta

Flujo recomendado:

1. Abre OF Downloader:

```bash
of
```

2. Elige:

```text
[11] Recibir cookie desde extension
```

3. Abre OnlyFans en el navegador donde instalaste la extensión.
4. Abre la extensión `OF Downloader Exporter`.
5. Pulsa **Buscar OF Downloader en mi red**.
6. Si encuentra el celular/PC, pulsa **Enviar a OF Downloader**.
7. Comprueba:

```bash
of probar
```

Respaldo manual si la búsqueda no funciona:

```bash
of recibir-cookie
of recibir-cookie --qr
```

Ese modo muestra enlace rápido, URL local y código temporal. El QR o enlace no
contiene la cookie; solo sirve para vincular la extensión con OF Downloader. La
cookie se envía aparte por red local y el servidor se cierra después de recibir.

## Menú principal

```text
DESCARGAS
[1] Mis perfiles
[2] Perfil por usuario
[3] Publicacion

CUENTA
[4] Cargar cookie
[5] Probar acceso

APP
[6] Carpeta
[7] Diagnostico
[8] Actualizar app
[9] Actualizar motor
[10] Drive
[11] Recibir cookie
[12] Descargar extension          (Windows y Linux)
[13] Dashboard                    (solo PC, Linux y Windows)
[0] Salir
```

## Comandos útiles

```bash
of
of perfiles
of usuario NOMBRE
of "https://onlyfans.com/..."
of probar
of diagnostico
of importar /ruta/a/cualquier/carpeta/OFBackup-auth.json
of actualizar-app
of recibir-cookie
of recibir-cookie --qr
```

En Termux, la opción de conectar cuenta abre el selector de Android y acepta
el JSON desde cualquier carpeta que Android pueda compartir con Termux. También
puedes pegar una ruta directamente con `of importar RUTA_DEL_ARCHIVO`. Si el
selector falla o devuelve un archivo vacío, la aplicación ya no sustituye el
archivo elegido por un JSON antiguo de `Descargas`.

`of probar` guarda el diagnóstico técnico de cada intento en
`~/ofbackup-auth-test.log`. El registro incluye código HTTP, duración,
arquitectura, entorno de red y la salida de OF-Scraper con credenciales
redactadas. Para compartirlo:

```bash
tail -n 120 ~/ofbackup-auth-test.log
```

## Google Drive

OF Downloader usa `rclone` para subir a Google Drive.

```bash
of drive instalar
of drive configurar
of drive activar
of drive estado
of drive subir
of drive pendientes
of drive limpiar
of drive limpiar todo
```

Por defecto:

- Remote: `gdrive`
- Carpeta en Drive: `OFDownloader`
- No borra archivos locales después de subir.
- Si falla una subida, queda en pendientes.

En Termux, `rclone` debe existir dentro del Debian interno. El lanzador ya
instala `rclone` y `qrencode` al actualizar; si faltara, puedes hacerlo a mano:

```bash
proot-distro login --shared-home ofbackup-debian -- apt-get update
proot-distro login --shared-home ofbackup-debian -- apt-get install -y rclone qrencode
```

## Rutas importantes

### Termux

- Repo (solo si instalaste con `git clone`): `~/of-downloader`
- Código y motor: `~/.local/share/ofbackup` (dentro de Debian: `/root/.local/share/ofbackup`)
- Descargas: `/root/storage/downloads/OFDownloader`
- Config privada: `/root/.config/ofbackup`
- Config OF-Scraper: `/root/.config/ofscraper`
- Logs visibles: `/root/storage/downloads/OFDownloader`
- Registros de instalación y actualización: `~/ofbackup-instalacion.log` y `~/ofbackup-actualizacion.log`

### Linux

- Repo: `~/of-downloader`
- Descargas: `~/Downloads/OFDownloader`
- Config privada: `~/.config/ofbackup`
- Config OF-Scraper: `~/.config/ofscraper`

### Windows

- Repo: `%USERPROFILE%\of-downloader`
- Descargas: `%USERPROFILE%\Downloads\OFDownloader`
- Config privada: `%USERPROFILE%\.config\ofbackup`
- Config OF-Scraper: `%USERPROFILE%\.config\ofscraper`
- Comandos: `%LOCALAPPDATA%\Programs\OFDownloader\bin`

## Actualizar

Desde el menú:

```text
[8] Actualizar OF Downloader y reiniciar
```

Manual:

```bash
cd ~/of-downloader
git pull --ff-only origin main
bash instalar-termux.sh
```

Si instalaste con `curl | sh` y no tienes `~/of-downloader`, usa el actualizador
incremental. Descarga el código de `main`, conserva la cookie, perfiles,
configuración y descargas, y solo ejecuta `pip` si cambió
`requirements/termux.txt`:

```bash
curl -fsSL https://raw.githubusercontent.com/tacosandtypescript-debug/of-downloader/main/actualizar-termux.sh | bash
```

Este comando no reinstala Debian, Python ni FFmpeg.

El actualizador guarda un registro en `~/ofbackup-actualizacion.log`. Si algo
falla, comparte solo las últimas líneas de ese archivo (nunca el JSON ni la
cookie):

```bash
tail -n 100 ~/ofbackup-actualizacion.log
```

### Aplicación Android Companion

El módulo `android/` contiene una aplicación Android independiente para iniciar
sesión dentro de su propio WebView y exportar manualmente un
`OFBackup-auth.json` compatible con OF Downloader. La aplicación no lee las
cookies privadas de Chrome ni de otras aplicaciones.

Para compilar el APK de prueba desde un entorno con Android SDK y Gradle:

```bash
cd android
gradle assembleDebug
```

Después instala `android/build/outputs/apk/debug/android-debug.apk`, inicia
sesión, pulsa **Generar archivo**, guarda el JSON mediante el selector de
Android e impórtalo con `of importar`.

Para enviarlo mediante un bot de Telegram, crea el bot en `@BotFather`, inicia
una conversación con él y ejecuta el script sin poner el token en el historial
del shell:

```bash
export TELEGRAM_BOT_TOKEN='TOKEN_NUEVO_DEL_BOT'
export TELEGRAM_CHAT_ID='TU_CHAT_ID'
python3 scripts/send_apk_telegram.py
unset TELEGRAM_BOT_TOKEN TELEGRAM_CHAT_ID
```

También puedes pedirlos de forma interactiva; el token se escribe oculto:

```bash
python3 scripts/send_apk_telegram.py --interactive
```

En Linux cambia el último comando por:

```bash
bash instalar-linux.sh
```

En Windows:

```powershell
cd "$env:USERPROFILE\of-downloader"
git pull --ff-only origin main
powershell -NoProfile -ExecutionPolicy Bypass -File .\instalar-windows.ps1
```

## Reinstalar limpio

### Termux

```bash
rm -rf ~/of-downloader
git clone https://github.com/tacosandtypescript-debug/of-downloader.git
cd of-downloader
bash instalar-termux.sh
```

Para borrar también configuración/cookies:

```bash
rm -rf /root/.config/ofbackup /root/.config/ofscraper
```

### Windows

```powershell
Remove-Item -Recurse -Force "$env:USERPROFILE\of-downloader"
Remove-Item -Recurse -Force "$env:LOCALAPPDATA\Programs\OFDownloader"
git clone https://github.com/tacosandtypescript-debug/of-downloader.git "$env:USERPROFILE\of-downloader"
cd "$env:USERPROFILE\of-downloader"
powershell -NoProfile -ExecutionPolicy Bypass -File .\instalar-windows.ps1
```

## Seguridad

- No pegues cookies en chats, issues ni capturas.
- No publiques `OFBackup-auth.json`, `auth.json` ni `config.json`.
- El QR/enlace de conexión no contiene la cookie.
- La extensión no guarda la cookie.
- Si una cookie se filtró, cierra esa sesión en el navegador y genera otra.
- Usa solo contenido al que tu cuenta tenga acceso legítimo.

## Desarrollo

La suite usa `unittest` y no necesita instalar `ofscraper` ni FFmpeg:
`psutil` es opcional (pausar y reanudar procesos). Se ejecuta en Linux,
Windows y macOS.

```bash
python -m unittest discover -s tests -v
python -m ruff check .
shellcheck --severity=warning $(git ls-files '*.sh' '*/launcher')
```

Las mismas comprobaciones corren en GitHub Actions (ver `.github/workflows/ci.yml`),
en Linux, Windows y macOS con Python 3.11, 3.12 y 3.13.
El proyecto se distribuye bajo la licencia MIT (ver `LICENSE`). Para reportar un
problema de seguridad, lee antes `SECURITY.md`; para contribuir, `CONTRIBUTING.md`.
Las notas de cada versión están en `docs/releases/` (índice en
`docs/releases/README.md`).

Archivos principales:

```text
README.md                    Documentación
ofbackup_cli.py              Menú terminal (punto de entrada Python)
instalar-*.sh / .ps1         Atajos públicos a deploy/
actualizar-termux.sh         Atajo público al actualizador Termux
of-windows.cmd               Atajo para instalaciones Windows existentes
backend/                     Constantes, models, process, progress, cola y dashboard
frontend/                    Colores y barra de progreso del CLI
web/                         HTML del dashboard
ios/                         Motor nativo para a-Shell
android/                     Companion APK (Gradle del módulo)
tests/                       Pruebas automáticas
docs/                        Instrucciones, banner y notas de versión
config/                      Ejemplo de configuración
requirements/                Dependencias desktop y Termux
deploy/                      Instaladores y lanzadores por plataforma
scripts/                     Utilidades (dashboard local, envío de APK)
```

`backend/` y `frontend/` todavía incluyen módulos sin consumidores
(`downloads`, `drive`, `profiles` y varias fachadas) que son copias a medias de
la lógica que vive en `ofbackup_cli.py`, ya desincronizadas. No los uses: están
pendientes de eliminar o de unificar con el CLI.

`backend/auth.py` es una fachada de compatibilidad: la implementación de
credenciales y del receptor local vive en `ofbackup_cli.py`, para que no haya
dos copias del mismo código sensible. Los valores compartidos (versión y
app-token) están en `backend/constants.py`.

`ofbackup_cli.py` permanece en la raíz porque el dashboard, las pruebas y
los instaladores lo importan como módulo. Los atajos `instalar-*.sh` existen
para que `curl | sh` y las guías actuales sigan funcionando.

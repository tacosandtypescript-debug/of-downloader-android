# Despliegue

Los scripts reales viven aquí. En la raíz del repositorio quedan atajos
cortos con los nombres públicos (`instalar-termux.sh`, `instalar-linux.sh`,
`instalar-windows.ps1`, `instalar-ios.sh`, `actualizar-termux.sh`) para no
romper `curl | sh`, el README y las instalaciones ya hechas.

| Plataforma | Instalar | Actualizar | Arrancar |
|---|---|---|---|
| Windows | `deploy/windows/instalar.ps1` | el propio instalador | `deploy/windows/launcher.cmd` |
| Linux | `deploy/linux/instalar.sh` | `of actualizar-app` | `deploy/linux/launcher.sh` |
| Termux | `deploy/termux/instalar.sh` | `deploy/termux/actualizar.sh` | `deploy/termux/launcher` |
| iOS / a-Shell | `deploy/ios/instalar.sh` | reinstalar el script | `ios/of-ios.py` |

Qué copia cada instalador:

- **Linux y Termux** copian `ofbackup_cli.py`, `backend/`, `frontend/` y (en
  Linux) `web/` a su entorno privado, así que el repositorio se puede borrar
  después de instalar.
- **Windows** no copia el código: crea `.venv` dentro del repositorio y escribe
  `%LOCALAPPDATA%\Programs\OFDownloader\bin\of.cmd`, un lanzador que llama de
  vuelta a `<repo>\deploy\windows\launcher.cmd`. Si borras o mueves el
  repositorio, el comando `of` deja de funcionar: vuelve a ejecutar
  `instalar-windows.ps1` desde la copia nueva.

Comandos públicos por plataforma:

- Linux: `of` y `of-downloader` (este último es el script real; `of` es un
  enlace simbólico).
- Windows: `of`.
- Termux: `of` y el alias `ofbackup`.

El alias `ofbackup` solo existe en Termux; en Linux y Windows el comando es `of`.


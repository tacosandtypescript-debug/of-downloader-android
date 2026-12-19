# Política de privacidad de OF Downloader Exporter

OF Downloader Exporter procesa localmente cuatro datos de la sesión activa:
`sess`, `auth_id`, `x-bc` y `User-Agent`.

- No transmite datos por red: no usa Wi-Fi, Bluetooth, Internet, servidores,
  direcciones IP ni puertos, y no pide permisos de acceso a sitios web que no
  sean OnlyFans.
- No incluye telemetría, publicidad ni analítica.
- No copia credenciales al portapapeles.
- No conserva credenciales en el almacenamiento de la extensión.
- Si el usuario pulsa **Generar QR para vincular OF Downloader**, la sesión se
  cifra (AES-256-GCM) en la propia página de la extensión y se muestra como QR
  durante 3 minutos. El código secreto de 12 caracteres se muestra aparte, no va
  en el QR y se borra al caducar o cancelar.
- Solo crea `OFBackup-auth.json` en la carpeta de descargas cuando el usuario
  pulsa expresamente el botón de guardar archivo.

El usuario debe importar el archivo en OF Downloader y eliminarlo después. OF
Downloader intenta eliminarlo automáticamente cuando verifica que coincide con el
archivo seleccionado.

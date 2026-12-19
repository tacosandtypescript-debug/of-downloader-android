# OF Downloader Exporter para Chrome

Extensión local para Chrome o Chromium en PC. Genera `OFBackup-auth.json`,
compatible con `of importar` y con el selector Android de OF Downloader.

## Instalar localmente

1. Descarga el ZIP desde Releases.
2. Descomprime el archivo.
3. Abre `chrome://extensions`.
4. Activa `Modo desarrollador`.
5. Pulsa `Cargar descomprimida`.
6. Elige la carpeta descomprimida que contiene `manifest.json`.

Chrome para Android no admite extensiones locales. La exportación debe hacerse
desde Chrome o Chromium en un PC.

## Uso

1. Inicia sesión en OnlyFans desde Chrome.
2. Abre `https://onlyfans.com`.
3. Pulsa el icono de `OF Downloader Exporter`.
4. Pulsa `Exportar acceso`.
5. Chrome guardará `OFBackup-auth.json` en Descargas.

El archivo contiene solo `sess`, `auth_id`, `x-bc` y `User-Agent`.

## Desarrollo

```bash
npm test
npm run lint
npm run build
```


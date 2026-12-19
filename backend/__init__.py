"""Backend compartido de OF Downloader.

Módulos en uso: constants, models, process, progress, queue y web_dashboard
(este último solo se importa al abrir el panel).

`auth` es una fachada de compatibilidad: delega todo en ofbackup_cli, donde vive
la implementación real de credenciales y del receptor local. Hoy solo la usan
las pruebas; el panel llama al CLI directamente.

Aquí había además copias sin consumidores de la lógica del CLI (downloads,
drive, profiles, diagnostics, errors, media, storage, updates). Se eliminaron
porque ya habían divergido del CLI y arreglar un fallo en una copia no arreglaba
el programa. La implementación canónica es ofbackup_cli.py: si hace falta
separar algo de ahí, se mueve y se cubre con pruebas, no se duplica.
"""

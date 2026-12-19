# Contribuir

Gracias por tomarte el tiempo de mejorar OF Downloader.

## Entorno

- Python 3.11, 3.12 o 3.13. En Windows el instalador se queda en 3.11 o 3.12
  porque 3.13 no es compatible con OF-Scraper 3.14.7, aunque la CLI lo acepte.
- La suite **no necesita** instalar `ofscraper` ni FFmpeg: usa `unittest` con
  dobles de prueba. `psutil` es opcional (pausar/reanudar procesos).
- `shellcheck` es obligatorio en CI para los scripts de shell. Se ejecuta así:

```bash
shellcheck --severity=warning $(git ls-files '*.sh' '*/launcher')
```

```bash
python -m venv .venv
.venv/bin/python -m pip install --upgrade pip psutil ruff   # Windows: .venv\Scripts\python
.venv/bin/python -m unittest discover -s tests -v
.venv/bin/python -m ruff check .
```

## Reglas del proyecto

1. **Una sola implementación de cada cosa sensible.** Si un módulo de
   `backend/` o `frontend/` es una fachada, debe limitarse a delegar en el
   CLI y no duplicar lógica de credenciales o de red.
2. **No añadas `shell=True`.** Los subprocesos usan listas de argumentos.
3. **Todo en UTF-8.** El archivo `tests/test_hardening.py` falla si aparece
   texto con doble codificación en `ofbackup_cli.py` o `web/index.html`.
4. **Nunca subas credenciales** ni activos generados (`.gitignore` ya cubre
   `OFBackup-auth*.json`, `auth.json` y los logs).
5. **Documenta los cambios en español**, igual que el resto del repositorio.

## Antes de abrir un pull request

- [ ] `python -m unittest discover -s tests -v` termina en verde.
- [ ] `ruff check .` no reporta errores (incluye imports sin usar y variables
      asignadas que no se usan).
- [ ] `shellcheck --severity=warning $(git ls-files '*.sh' '*/launcher')` pasa si
      tocaste algún script.
- [ ] Si tocas la interfaz, probaste el dashboard con `of dashboard`.
- [ ] Describiste el cambio y cómo verificarlo.

Los cambios que afecten a credenciales, a la transferencia por QR o al dashboard deben
explicar su impacto de seguridad en la descripción del PR.

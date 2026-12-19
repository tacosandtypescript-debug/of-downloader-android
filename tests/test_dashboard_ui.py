"""Regresiones del panel: contratos entre el servidor y la interfaz web.

Estas pruebas leen el código de `web/index.html` y `backend/web_dashboard.py`
para que no vuelvan a colarse los fallos que ya ocurrieron: un botón sin
listener por un id duplicado, métricas fijas que nunca se actualizan y el uso
de `event.currentTarget` después de un `await`.
"""

import ast
import io
import json
import re
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

import ofbackup_cli
from backend import constants

ROOT = Path(__file__).resolve().parents[1]
HTML = (ROOT / "web" / "index.html").read_text(encoding="utf-8")
SERVER = (ROOT / "backend" / "web_dashboard.py").read_text(encoding="utf-8")


def _element_ids() -> list[str]:
    return re.findall(r'\sid="([^"]+)"', HTML)


class DashboardMarkupTests(unittest.TestCase):
    def test_ids_son_unicos(self):
        ids = _element_ids()
        duplicates = sorted({value for value in ids if ids.count(value) > 1})
        self.assertEqual(duplicates, [], f"Ids duplicados: {duplicates}")

    def test_todos_los_selectores_de_id_existen(self):
        ids = set(_element_ids())
        referenced = set(re.findall(r"\$\('#([A-Za-z0-9_-]+)'\)", HTML))
        self.assertEqual(sorted(referenced - ids), [], "Selectores sin elemento en el HTML")

    def test_las_metricas_de_la_descarga_activa_tienen_id(self):
        # "Omitidos" y "Fallos" eran números fijos sin id: nunca se actualizaban.
        for element_id in ("skippedText", "failedText", "speedText", "etaText"):
            self.assertIn(f'id="{element_id}"', HTML)

    def test_el_panel_escribe_los_contadores_reales(self):
        self.assertIn("$('#skippedText').textContent", HTML)
        self.assertIn("$('#failedText').textContent", HTML)
        self.assertIn("activeJob.failed", HTML)
        self.assertIn("activeJob.partial_files", HTML)

    def test_no_quedan_placeholders_de_progreso(self):
        self.assertNotIn(">2.4 archivos/s<", HTML)
        self.assertNotIn(">00:25<", HTML)

    def test_el_estado_general_cuenta_el_motor(self):
        # "Todo operativo" se mostraba aunque la tarjeta de al lado dijera que
        # el motor no estaba encontrado.
        self.assertIn("data.engine_available", HTML)
        self.assertIn("'Falta el motor de descarga'", HTML)

    def test_la_cuenta_usa_el_usuario_que_envia_el_servidor(self):
        # El avatar estaba fijo en "KT" y el título en "Cuenta conectada".
        self.assertIn('data.username', HTML)
        self.assertIn('id="accountAvatar"', HTML)
        self.assertNotIn(">KT<", HTML)

    def test_el_estado_de_drive_no_se_pinta_verde_por_defecto(self):
        self.assertNotIn('id="driveConnectionMetric" style="font-size:20px;color:var(--success)"', HTML)
        self.assertIn("muted-value", HTML)

    def test_las_clases_del_aviso_de_cierre_existen_en_el_css(self):
        # El aviso usaba .desktop-only, que no estaba definido en ninguna parte.
        self.assertIn(".desktop-gate {", HTML)
        self.assertNotIn("desktop-only", HTML)


class DashboardScriptTests(unittest.TestCase):
    def test_currenttarget_se_captura_antes_del_await(self):
        # `event.currentTarget` es null después de un await: el botón se quedaba
        # deshabilitado para siempre con "Añadiendo…".
        handler = HTML.split("$('#addDownload').addEventListener", 1)[1].split("});", 1)[0]
        self.assertIn("const button = event.currentTarget;", handler)
        self.assertNotIn("event.currentTarget.disabled = false", handler)

    def test_el_tipo_de_descarga_usa_el_valor_no_el_texto(self):
        self.assertNotIn("downloadType').value = 'Detectar automáticamente'", HTML)

    def test_el_aviso_de_error_se_distingue_del_normal(self):
        self.assertIn("toast.classList.toggle('error', error);", HTML)
        self.assertIn(".toast.error", HTML)

    def test_la_prueba_de_cookie_mira_el_resultado(self):
        self.assertIn("notify(data.message, true, !data.ok);", HTML)

    def test_los_errores_se_anuncian_como_error(self):
        plain = re.findall(r"notify\(error\.message, true\)", HTML)
        self.assertEqual(plain, [], "Hay errores notificados sin la marca de error")

    def test_el_sondeo_no_pisa_el_estado_nuevo(self):
        # Un sondeo en vuelo podía llegar después del refresco de una acción y
        # repintar el estado anterior.
        self.assertIn("statusSeq", HTML)
        self.assertIn("invalidateStatus()", HTML)
        self.assertIn("if (request !== statusSeq) return;", HTML)

    def test_la_barra_de_progreso_es_accesible(self):
        self.assertIn('role="progressbar"', HTML)
        self.assertIn("aria-valuenow", HTML)
        self.assertIn("setAttribute('aria-valuenow'", HTML)

    def test_el_input_de_archivo_oculto_no_esta_en_el_orden_de_tabulacion(self):
        self.assertIn('id="cookieInput"', HTML)
        self.assertIn('tabindex="-1" aria-hidden="true"', HTML)

    def test_el_menu_movil_anuncia_su_estado(self):
        self.assertIn('aria-expanded="false"', HTML)
        self.assertIn("setMenuOpen", HTML)
        self.assertIn("'Escape'", HTML)


class DashboardServerContractTests(unittest.TestCase):
    def test_events_se_sirve_por_get_como_exige_eventsource(self):
        get_block = SERVER.split("def do_GET", 1)[1].split("def do_POST", 1)[0]
        self.assertIn('path == "/api/events"', get_block)

    def test_el_html_no_lleva_el_token_incrustado(self):
        # El token se inyectaba en el documento servido, así que cualquier web
        # abierta podía leerlo con un fetch a 127.0.0.1. Ahora va en el
        # fragmento de la URL y el servidor no lo escribe.
        get_block = SERVER.split("def do_GET", 1)[1].split("def do_POST", 1)[0]
        self.assertNotIn("self.app.token", get_block)
        self.assertIn("window.location.hash", HTML)

    def test_el_navegador_recibe_el_token_en_el_fragmento(self):
        self.assertIn("#token={quote(token)}", SERVER)

    def test_el_panel_escucha_los_tres_eventos_del_servidor(self):
        for kind in ("queue_snapshot", "job_added", "job_updated"):
            self.assertIn(f"'{kind}'", HTML, f"Falta el listener de {kind}")


class ConfigExampleTests(unittest.TestCase):
    """config/example.json usaba x_bc: quien lo siguiera no podía importarlo."""

    def setUp(self):
        self.data = json.loads((ROOT / "config" / "example.json").read_text(encoding="utf-8"))

    def test_usa_las_claves_reales_del_archivo_de_acceso(self):
        self.assertNotIn("x_bc", self.data)
        self.assertIn("x-bc", self.data)

    def test_el_ejemplo_completo_se_puede_parsear(self):
        values = {
            "sess": "sesion-de-prueba",
            "auth_id": "12345",
            "user_agent": "UA/1.0",
            "x-bc": "xbc-de-prueba",
        }
        for key in ("sess", "auth_id", "auth_uid", "user_agent", "x-bc", "app-token"):
            self.assertIn(key, self.data, f"Falta {key} en el ejemplo")
        parsed = ofbackup_cli.parse_auth_export(
            {
                "format": "ofbackup-auth",
                "version": 1,
                "created_at": "2026-07-27T00:00:00Z",
                "auth": {**self.data, **values},
            }
        )
        self.assertEqual(parsed["auth_id"], "12345")
        self.assertEqual(parsed["x-bc"], "xbc-de-prueba")


class ConstantsSyncTests(unittest.TestCase):
    """Constantes que están copiadas en otras plataformas y pueden separarse.

    Solo se probaba el par CLI↔constants; las copias de iOS y Android no las
    cubría nada, y si el app-token cambia en un sitio y no en los demás, las
    peticiones de esa plataforma empiezan a fallar sin aviso.
    """

    def _leer(self, relativo: str) -> str:
        return (ROOT / relativo).read_text(encoding="utf-8")

    def test_el_app_token_coincide_en_las_tres_copias(self):
        canonico = ofbackup_cli.DEFAULT_APP_TOKEN
        copias = {
            "ios/of_ios/api.py": r'APP_TOKEN\s*=\s*"([0-9a-f]{32})"',
            # La copia Android vive ahora en el motor nativo Kotlin (el prototipo WebView se reemplazó).
            "android/src/main/java/com/tacosandtypescript/ofdownloader/engine/SigningRules.kt":
                r'DEFAULT_APP_TOKEN\s*=\s*"([0-9a-f]{32})"',
        }
        for relativo, patron in copias.items():
            encontrados = re.findall(patron, self._leer(relativo))
            self.assertEqual(len(encontrados), 1, f"No se encontró un único token en {relativo}")
            self.assertEqual(
                encontrados[0], canonico,
                f"El app-token de {relativo} no coincide con backend/constants.py",
            )

    def test_la_version_de_ofscraper_coincide_en_los_requirements(self):
        canonica = ofbackup_cli.OFSCRAPER_VERSION
        for relativo in ("requirements/desktop.txt", "requirements/termux.txt"):
            texto = self._leer(relativo)
            encontrado = re.search(r"ofscraper==([0-9.]+)", texto)
            self.assertIsNotNone(encontrado, f"Sin versión de ofscraper en {relativo}")
            self.assertEqual(encontrado.group(1), canonica, f"Versión distinta en {relativo}")

    def test_el_limite_del_archivo_de_acceso_coincide(self):
        # El límite vive en constants, en el motor de iOS y en el panel.
        limite = ofbackup_cli.MAX_AUTH_EXPORT_SIZE
        self.assertEqual(constants.MAX_AUTH_EXPORT_SIZE, limite)
        texto = self._leer("ios/of_ios/config.py")
        encontrado = re.search(r"MAX_AUTH_SIZE\s*=\s*([0-9]+)\s*\*\s*([0-9]+)", texto)
        self.assertIsNotNone(encontrado, "Sin MAX_AUTH_SIZE en ios/of_ios/config.py")
        self.assertEqual(int(encontrado.group(1)) * int(encontrado.group(2)), limite)
        # El panel escribe el mismo cálculo en línea: se comprueba el producto,
        # no un número ya resuelto.
        panel = re.search(r"file\.size > ([0-9]+) \* ([0-9]+)", self._leer("web/index.html"))
        self.assertIsNotNone(panel, "Sin comprobación de tamaño en web/index.html")
        self.assertEqual(int(panel.group(1)) * int(panel.group(2)), limite)


    def test_los_limites_de_los_campos_de_acceso_coinciden_con_ios(self):
        # La validación de credenciales está escrita en el CLI y otra vez en el
        # motor de iOS (que no puede importar el CLI). Si los límites se separan,
        # un archivo que el CLI acepta lo rechaza iOS, o al revés.
        texto = self._leer("ios/of_ios/config.py")
        bloque = re.search(r"AUTH_FIELD_LIMITS\s*=\s*\{(.*?)\}", texto, re.S)
        self.assertIsNotNone(bloque, "Sin AUTH_FIELD_LIMITS en ios/of_ios/config.py")
        limites_ios = {clave: int(valor) for clave, valor in re.findall(r'"([^"]+)":\s*(\d+)', bloque.group(1))}
        esperados = {"sess": 4096, "auth_id": 32, "x-bc": 512, "user_agent": 1024}
        self.assertEqual(limites_ios, esperados, "Los límites de iOS ya no coinciden con el CLI")
        # Y el CLI debe seguir aplicando esos mismos números.
        cli = self._leer("ofbackup_cli.py")
        for clave, limite in esperados.items():
            patron = rf'_clean_auth_value\(\s*"{re.escape(clave)}",\s*values\.get\("{re.escape(clave)}"\),\s*{limite}\s*\)'
            self.assertRegex(cli, patron, f"El CLI ya no valida {clave} con {limite}")

    def test_ios_sigue_exigiendo_auth_id_numerico(self):
        self.assertIn('cleaned["auth_id"].isdigit()', self._leer("ios/of_ios/config.py"))


class CliDeadCodeTests(unittest.TestCase):
    """El CLI no tenía forma de detectar funciones que ya no llama nadie.

    Así se acumularon cuatro (hidden_prompt, json_cookie_prompt,
    menu_banner_line y compact_count): solo se podía saber leyendo el archivo.
    """

    def test_el_cli_no_tiene_funciones_sin_referencias(self):
        arbol = ast.parse((ROOT / "ofbackup_cli.py").read_text(encoding="utf-8"))
        definidas = {n.name for n in arbol.body if isinstance(n, ast.FunctionDef)}
        usos: dict[str, int] = {}
        for nodo in ast.walk(arbol):
            if isinstance(nodo, ast.Name):
                usos[nodo.id] = usos.get(nodo.id, 0) + 1
            elif isinstance(nodo, ast.Attribute):
                usos[nodo.attr] = usos.get(nodo.attr, 0) + 1
        sin_uso = sorted(nombre for nombre in definidas if not usos.get(nombre))
        self.assertEqual(sin_uso, [], f"Funciones que ya no llama nadie: {sin_uso}")


class DiagnosticsTests(unittest.TestCase):
    """El diagnóstico llegó a comprobar archivos que ya no existían."""

    def setUp(self):
        # diagnostics() crea la carpeta de estado: redirigirla para no tocar la
        # configuración real del usuario.
        self._data = tempfile.TemporaryDirectory()
        data = Path(self._data.name)
        for name, value in (
            ("HOME", data),
            ("APP_DIR", data / ".config" / "ofbackup"),
            ("STATE_PATH", data / ".config" / "ofbackup" / "settings.json"),
            ("AUTH_PATH", data / ".config" / "ofscraper" / "main_profile" / "auth.json"),
            ("OFSCRAPER_CONFIG_PATH", data / ".config" / "ofscraper" / "config.json"),
            ("DRIVE_QUEUE_PATH", data / ".config" / "ofbackup" / "drive-pending.json"),
        ):
            patcher = mock.patch.object(ofbackup_cli, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        self.addCleanup(self._data.cleanup)

    def _diagnostics_output(self) -> str:
        output = io.StringIO()
        with redirect_stdout(output):
            ofbackup_cli.diagnostics()
        return output.getvalue()

    def test_los_modulos_que_comprueba_el_diagnostico_existen(self):
        text = self._diagnostics_output()
        self.assertIn("Módulos compartidos:", text)
        comprobados = [
            line.strip()
            for line in text.splitlines()
            if line.strip().endswith("✓") or "FALTA" in line
        ]
        self.assertTrue(comprobados, "El diagnóstico no comprobó ningún módulo")
        # Cualquier "✗ FALTA" significa que la lista se desincronizó del repo:
        # pasó al borrar backend/downloads.py y frontend/terminal.py, y el aviso
        # salía en toda instalación nueva.
        self.assertNotIn("FALTA", text, f"El diagnóstico reporta archivos ausentes:\n{text}")

    def test_el_diagnostico_no_menciona_modulos_eliminados(self):
        text = self._diagnostics_output()
        for eliminado in ("downloads.py", "terminal.py"):
            self.assertNotIn(eliminado, text)


if __name__ == "__main__":
    unittest.main()

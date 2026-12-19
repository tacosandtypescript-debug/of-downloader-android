"""Pruebas de endurecimiento: origen del receptor, fachadas y codificación."""

import io
import json
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest import mock

import ofbackup_cli
from backend import auth as backend_auth
from backend import constants

ROOT = Path(__file__).resolve().parents[1]


class NoLocalNetworkTransferTests(unittest.TestCase):
    """El envío por Wi-Fi/red local se eliminó: la sesión solo llega por QR o archivo."""

    REMOVED = (
        "receive_credentials_locally",
        "receiver_origin_allowed",
        "print_receiver_qr",
        "local_network_ip",
    )

    def test_cli_ya_no_tiene_receptor_local(self):
        for name in self.REMOVED:
            self.assertFalse(hasattr(ofbackup_cli, name), name)
            self.assertFalse(hasattr(backend_auth, name), name)
        self.assertFalse(hasattr(backend_auth.AuthService, "start_local_receiver"))

    def test_comando_recibir_cookie_ya_no_existe(self):
        text = Path(ofbackup_cli.__file__).read_text(encoding="utf-8")
        for command in ("recibir-cookie", "receive-cookie"):
            self.assertNotIn(command, text, command)

    def test_codigo_fuente_sin_servidor_ni_escaneo_de_ip(self):
        root = Path(ofbackup_cli.__file__).parent
        forbidden = ("8765", "/discover", "ThreadingHTTPServer", "BaseHTTPRequestHandler",
                     "Enviar a OF Downloader", "Buscar OF Downloader")
        for rel in ("ofbackup_cli.py", "backend/auth.py", "extension/popup/exporter.js",
                    "extension/popup/exporter.html", "extension/lib/export-data.js",
                    "extension/lib/qr-transfer.js"):
            text = (root / rel).read_text(encoding="utf-8")
            for token in forbidden:
                self.assertNotIn(token, text, f"{rel}: {token}")

    def test_manifest_sin_permiso_http_general(self):
        root = Path(ofbackup_cli.__file__).parent
        manifest = json.loads((root / "extension/manifest.json").read_text(encoding="utf-8"))
        self.assertNotIn("http://*/*", manifest["host_permissions"])
        self.assertTrue(all("onlyfans.com" in item for item in manifest["host_permissions"]))


class ConstantSourceTests(unittest.TestCase):
    def test_version_y_token_son_unicos(self):
        self.assertEqual(ofbackup_cli.APP_VERSION, constants.APP_VERSION)
        self.assertEqual(ofbackup_cli.DEFAULT_APP_TOKEN, constants.DEFAULT_APP_TOKEN)
        self.assertEqual(
            ofbackup_cli.MAX_AUTH_EXPORT_SIZE, constants.MAX_AUTH_EXPORT_SIZE
        )
        self.assertEqual(backend_auth.AuthService.APP_VERSION, constants.APP_VERSION)

    def test_la_fachada_de_auth_delega(self):
        service = backend_auth.AuthService()
        self.assertEqual(
            service.parse_cookie_header("sess=abc; auth_id=1"),
            ofbackup_cli.parse_cookie_header("sess=abc; auth_id=1"),
        )
        self.assertEqual(service.auth_path, ofbackup_cli.AUTH_PATH)
        self.assertEqual(
            service.default_export_path, ofbackup_cli.EXPORTED_AUTH_PATH
        )
        with mock.patch.object(ofbackup_cli, "test_credentials", return_value=7) as mocked:
            self.assertEqual(service.test_credentials(timeout=3), 7)
            mocked.assert_called_once_with(timeout=3)


class EncodingTests(unittest.TestCase):
    """Evita que vuelvan a colarse textos con doble codificación UTF-8."""

    # backend/web_dashboard.py contiene a propósito los literales corruptos en
    # su tabla de reparación, así que se excluye de esta comprobación.
    FILES = ("ofbackup_cli.py", "web/index.html")

    def test_sin_mojibake_en_los_archivos_de_usuario(self):
        marker = "Ã"
        for relative in self.FILES:
            text = (ROOT / relative).read_text(encoding="utf-8")
            offenders = [
                f"{relative}:{index}"
                for index, line in enumerate(text.splitlines(), start=1)
                if marker in line
            ]
            self.assertEqual(offenders, [], f"Texto mal codificado en {offenders}")

    def test_el_dashboard_normaliza_el_tipo_de_trabajo(self):
        text = (ROOT / "web" / "index.html").read_text(encoding="utf-8")
        self.assertNotIn("kind: selectedType,", text)
        self.assertIn("['profile', 'post'].includes(selectedType)", text)


if __name__ == "__main__":
    unittest.main()

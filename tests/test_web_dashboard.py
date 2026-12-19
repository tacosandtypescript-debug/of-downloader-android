import io
import json
import tempfile
import threading
import unittest
from pathlib import Path
from unittest import mock
from urllib.error import HTTPError
from urllib.request import Request, urlopen

import ofbackup_cli
from backend import web_dashboard
from backend.queue import QueueEvent, QueueEventBus, QueueStore


class DashboardAvailabilityTests(unittest.TestCase):
    def test_dashboard_is_hidden_in_termux(self):
        with mock.patch.dict(ofbackup_cli.os.environ, {"OFDOWNLOADER_PLATFORM": "TERMUX"}, clear=True):
            self.assertFalse(ofbackup_cli.desktop_dashboard_available())

    def test_dashboard_is_available_on_linux_pc(self):
        with mock.patch.dict(ofbackup_cli.os.environ, {"OFDOWNLOADER_PLATFORM": "LINUX"}, clear=True):
            self.assertTrue(ofbackup_cli.desktop_dashboard_available())

    def test_web_download_bypasses_profile_confirmation(self):
        with mock.patch.object(ofbackup_cli, "download_user", return_value=0) as download:
            self.assertEqual(ofbackup_cli.download_web_target("@demo_user"), 0)
        download.assert_called_once_with("demo_user", source="selector")

    def test_menu_shows_dashboard_only_on_pc(self):
        def render(platform):
            output = io.StringIO()
            with (
                mock.patch.dict(ofbackup_cli.os.environ, {"OFDOWNLOADER_PLATFORM": platform}, clear=True),
                mock.patch.object(ofbackup_cli.sys, "stdout", output),
                mock.patch.object(ofbackup_cli, "credentials_ready", return_value=False),
                mock.patch.object(ofbackup_cli, "get_state", return_value={"download_dir": "downloads"}),
                mock.patch("builtins.input", return_value="0"),
            ):
                ofbackup_cli.menu()
            return output.getvalue()

        self.assertIn("[13] Dashboard", render("LINUX"))
        self.assertNotIn("[13] Dashboard", render("TERMUX"))


class QueueComponentTests(unittest.TestCase):
    def test_store_limits_rows_and_ignores_invalid_payload(self):
        saved = []
        store = QueueStore(
            Path("queue.json"),
            lambda _path: {"jobs": [{"id": str(i)} for i in range(4)]},
            lambda _path, payload: saved.append(payload),
        )
        self.assertEqual([row["id"] for row in store.load(limit=2)], ["2", "3"])
        store.save([{"id": str(i)} for i in range(3)], limit=2)
        self.assertEqual([row["id"] for row in saved[-1]["jobs"]], ["1", "2"])

    def test_store_ignores_un_payload_invalido(self):
        # El nombre prometía esto y no se probaba: solo se usaba un payload
        # siempre válido.
        cases = [
            {"jobs": "no es una lista"},
            {"jobs": [{"id": "ok"}, "fila suelta", 7, None]},
            ["una lista en la raíz"],
            {},
            None,
        ]
        for payload in cases:
            with self.subTest(payload=payload):
                store = QueueStore(Path("queue.json"), lambda _path, p=payload: p, lambda _path, _p: None)
                rows = store.load()
                self.assertIsInstance(rows, list)
                self.assertTrue(all(isinstance(row, dict) for row in rows), payload)

    def test_event_bus_delivers_and_unsubscribes(self):
        bus = QueueEventBus()
        channel = bus.subscribe()
        event = QueueEvent("job_updated", "abc", {"status": "running"})
        bus.publish(event)
        self.assertEqual(bus.next(channel), event)
        bus.unsubscribe(channel)
        bus.publish(event)
        self.assertIsNone(bus.next(channel))


class DashboardServerTests(unittest.TestCase):
    def setUp(self):
        self.root = Path(__file__).resolve().parents[1]
        # Aislar el estado real del usuario: sin esto las pruebas leen y borran
        # ~/.config/ofbackup/dashboard-jobs.json y dashboard-profiles.json.
        self._data = tempfile.TemporaryDirectory()
        data = Path(self._data.name)
        for name, value in (
            ("APP_DIR", data),
            ("STATE_PATH", data / "settings.json"),
            ("DRIVE_QUEUE_PATH", data / "drive-pending.json"),
            ("AUTH_PATH", data / "ofscraper" / "main_profile" / "auth.json"),
            ("OFSCRAPER_CONFIG_PATH", data / "ofscraper" / "config.json"),
        ):
            patcher = mock.patch.object(ofbackup_cli, name, value)
            patcher.start()
            self.addCleanup(patcher.stop)
        self.addCleanup(self._data.cleanup)
        self.app = web_dashboard.DashboardApplication(self.root, "test-token")
        self.server = web_dashboard._available_server(self.app, 0)
        self.thread = threading.Thread(target=self.server.serve_forever, daemon=True)
        self.thread.start()
        self.url = f"http://127.0.0.1:{self.server.server_address[1]}"

    def tearDown(self):
        self.server.shutdown()
        self.server.server_close()
        self.thread.join(timeout=2)

    def test_el_html_no_lleva_el_token_de_sesion(self):
        # El token llegaba inyectado en el documento, así que cualquier web
        # abierta podía pedir http://127.0.0.1:PUERTO/ y leerlo. Ahora viaja
        # en el fragmento de la URL, que el servidor nunca recibe.
        text = urlopen(self.url + "/", timeout=3).read().decode("utf-8")
        self.assertNotIn("test-token", text)
        self.assertNotIn("__OFD_TOKEN__", text)
        self.assertIn("window.location.hash", text)

    def test_api_rejects_missing_token(self):
        with self.assertRaises(HTTPError) as caught:
            urlopen(self.url + "/api/status", timeout=3)
        self.assertEqual(caught.exception.code, 403)

    def test_status_never_contains_saved_cookie_values(self):
        request = Request(self.url + "/api/status", headers={"X-OFD-Token": "test-token"})
        data = json.loads(urlopen(request, timeout=3).read())
        serialized = json.dumps(data)
        self.assertNotIn('"sess"', serialized)
        self.assertNotIn('"x-bc"', serialized)

    def test_status_cuenta_los_archivos_pendientes_de_drive(self):
        # drive-pending.json guarda {"items": [...]}; leerlo como lista dejaba
        # el panel mostrando siempre 0 pendientes.
        app = self.app
        with (
            mock.patch.object(
                ofbackup_cli, "get_state", return_value={"download_dir": "downloads"}
            ),
            mock.patch.object(
                ofbackup_cli, "drive_queue", return_value=[{"local": "a"}, {"local": "b"}]
            ),
        ):
            status = app.status()
        self.assertEqual(status["drive_pending"], 2)

    def test_dashboard_parses_live_file_queue_counters(self):
        job = web_dashboard.DashboardJob(id="1", target="demo", kind="profile")
        web_dashboard.update_dashboard_job_from_line(
            job,
            "[########] 45% Fotos 12/30 · Videos 4/19 · Omitidos 2 · "
            "Velocidad 2.4/s · ETA 00:25 · C:\\downloads\\foto-12.jpg",
        )
        self.assertEqual(job.current_file, "C:\\downloads\\foto-12.jpg")
        self.assertEqual((job.processed_images, job.detected_images), (12, 30))
        self.assertEqual((job.processed_videos, job.detected_videos), (4, 19))
        self.assertEqual(job.skipped, 2)
        self.assertEqual(job.speed, "2.4/s")
        self.assertEqual(job.eta, "00:25")

    def test_public_job_does_not_copy_process_controller_locks(self):
        job = web_dashboard.DashboardJob(id="1", target="demo", kind="profile")
        job.controller = mock.Mock(lock=threading.Lock())
        public = web_dashboard._public_job(job)
        self.assertEqual(public["id"], "1")
        self.assertNotIn("controller", public)

    def test_profiles_does_not_open_interactive_cookie_flow(self):
        app = web_dashboard.DashboardApplication(Path(__file__).resolve().parents[1], "token")
        with (
            mock.patch.object(ofbackup_cli, "credentials_ready", return_value=False),
            mock.patch.object(ofbackup_cli, "get_state", return_value={"download_dir": "downloads"}),
            mock.patch.object(ofbackup_cli, "list_subscription_profiles") as list_profiles,
        ):
            result = app.profiles()
        self.assertTrue(result["needs_auth"])
        self.assertEqual(result["profiles"], [])
        list_profiles.assert_not_called()

    def test_events_route_accepts_get_porque_eventsource_solo_hace_get(self):
        # El panel abre el flujo con EventSource, que no puede enviar cabeceras
        # propias: el token va en la query y la ruta debe existir en do_GET.
        # Antes solo vivía en do_POST y el navegador recibía 404.
        url = f"{self.url}/api/events?token=test-token"
        with urlopen(url, timeout=5) as response:
            self.assertEqual(response.status, 200)
            self.assertTrue(response.headers["Content-Type"].startswith("text/event-stream"))
            first_chunk = response.read(64)
        self.assertIn(b"retry:", first_chunk)
        self.assertNotIn(b"__OFD_TOKEN__", first_chunk)

    def test_events_route_acepta_el_token_por_cabecera(self):
        request = Request(f"{self.url}/api/events", headers={"X-OFD-Token": "test-token"})
        with urlopen(request, timeout=5) as response:
            self.assertEqual(response.status, 200)
            self.assertTrue(response.headers["Content-Type"].startswith("text/event-stream"))

    def test_events_route_rechaza_get_sin_token(self):
        with self.assertRaises(HTTPError) as caught:
            urlopen(f"{self.url}/api/events", timeout=5)
        self.assertEqual(caught.exception.code, 403)

    def test_events_route_sigue_aceptando_post(self):
        request = Request(
            f"{self.url}/api/events?token=test-token", data=b"{}", method="POST"
        )
        with urlopen(request, timeout=5) as response:
            self.assertEqual(response.status, 200)
            self.assertTrue(response.headers["Content-Type"].startswith("text/event-stream"))

    def test_crear_trabajo_exige_el_token(self):
        request = Request(
            f"{self.url}/api/jobs",
            data=json.dumps({"target": "@demo_user"}).encode("utf-8"),
            method="POST",
            headers={"Content-Type": "application/json"},
        )
        with self.assertRaises(HTTPError) as caught:
            urlopen(request, timeout=5)
        self.assertEqual(caught.exception.code, 403)

    def _post_json(self, path: str, payload: dict) -> dict:
        request = Request(
            self.url + path,
            data=json.dumps(payload).encode("utf-8"),
            method="POST",
            headers={"Content-Type": "application/json", "X-OFD-Token": "test-token"},
        )
        with urlopen(request, timeout=5) as response:
            return json.loads(response.read().decode("utf-8"))

    def test_abrir_carpeta_crea_el_directorio_si_falta(self):
        # set_destination y open_download_folder no tenían ninguna prueba.
        folder = Path(self._data.name) / "descargas"
        with (
            mock.patch.object(ofbackup_cli, "get_state", return_value={"download_dir": str(folder)}),
            mock.patch.object(web_dashboard, "subprocess") as subprocess_mock,
            mock.patch.object(web_dashboard.os, "name", "posix"),
        ):
            result = self._post_json("/api/open-folder", {})
        self.assertTrue(result["ok"])
        self.assertTrue(folder.is_dir())
        subprocess_mock.Popen.assert_called_once()

    def test_cambiar_destino_guarda_el_estado(self):
        root = Path(self._data.name)
        folder = root / "nueva-carpeta"
        state_path = root / "settings.json"
        request = Request(
            self.url + "/api/settings/destination",
            data=json.dumps({"path": str(folder)}).encode("utf-8"),
            method="POST",
            headers={"Content-Type": "application/json", "X-OFD-Token": "test-token"},
        )
        with mock.patch.object(ofbackup_cli, "STATE_PATH", state_path):
            with urlopen(request, timeout=5) as response:
                result = json.loads(response.read().decode("utf-8"))
        self.assertEqual(result["path"], str(folder.resolve()))
        self.assertTrue(folder.is_dir())
        saved = json.loads(state_path.read_text(encoding="utf-8"))
        self.assertEqual(saved["download_dir"], str(folder.resolve()))

    def test_cambiar_destino_rechaza_una_ruta_vacia(self):
        request = Request(
            self.url + "/api/settings/destination",
            data=json.dumps({"path": "   "}).encode("utf-8"),
            method="POST",
            headers={"Content-Type": "application/json", "X-OFD-Token": "test-token"},
        )
        with self.assertRaises(HTTPError) as caught:
            urlopen(request, timeout=5)
        self.assertEqual(caught.exception.code, 400)

    def test_cancelar_publica_job_updated_como_pause(self):
        # pause() publicaba el evento y resume()/cancel() no: con el flujo SSE
        # activo esa asimetría dejaba el panel desactualizado hasta el sondeo.
        channel = self.app.jobs.events.subscribe()
        self.addCleanup(self.app.jobs.events.unsubscribe, channel)
        with mock.patch.object(ofbackup_cli, "get_state", return_value={"download_dir": "downloads"}):
            job = self.app.jobs.add("@demo_user")
        result = self.app.jobs.cancel(job["id"])
        self.assertEqual(result["status"], "cancelled")
        kinds = []
        while True:
            event = web_dashboard.QueueEventBus.next(channel, timeout=1.0)
            if event is None:
                break
            kinds.append(event.kind)
        self.assertIn("job_updated", kinds)


class DashboardAuthImportTests(unittest.TestCase):
    def test_import_saves_only_supported_auth_fields(self):
        export = {
            "format": "ofbackup-auth",
            "version": 1,
            "created_at": "2026-07-27T00:00:00Z",
            "auth": {
                "sess": "fake-session",
                "auth_id": "12345",
                "x-bc": "fake-xbc",
                "user_agent": "Test Browser",
                "ignored": "secret-extra",
            },
        }
        with tempfile.TemporaryDirectory() as temporary:
            root = Path(temporary)
            auth_path = root / "ofscraper" / "main_profile" / "auth.json"
            state_path = root / "settings.json"
            config_path = root / "ofscraper" / "config.json"
            app = web_dashboard.DashboardApplication(Path(__file__).resolve().parents[1], "token")
            with (
                mock.patch.object(ofbackup_cli, "AUTH_PATH", auth_path),
                mock.patch.object(ofbackup_cli, "STATE_PATH", state_path),
                mock.patch.object(ofbackup_cli, "OFSCRAPER_CONFIG_PATH", config_path),
            ):
                result = app.import_auth({"filename": "OFBackup-auth.json", "content": json.dumps(export)})
            saved = json.loads(auth_path.read_text(encoding="utf-8"))
        self.assertTrue(result["connected"])
        self.assertEqual(saved["sess"], "fake-session")
        self.assertEqual(saved["auth_id"], "12345")
        self.assertNotIn("ignored", saved)
        self.assertNotIn("secret-extra", json.dumps(result))


if __name__ == "__main__":
    unittest.main()

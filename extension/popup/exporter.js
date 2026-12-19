"use strict";

import {
  EXPORT_FILENAME,
  buildExport,
  cookieValue,
  isOnlyFansUrl
} from "../lib/export-data.js";
import { encodeQr } from "../lib/qr-encoder.js";
import {
  TTL_SECONDS,
  formatCode,
  generateCode,
  plainFromAuth,
  seal,
  toFragments,
  wipe
} from "../lib/qr-transfer.js";

const button = document.querySelector("#export");
const status = document.querySelector("#status");

function showStatus(message, kind = "") {
  status.textContent = message;
  status.className = kind;
}

async function activeOnlyFansTab() {
  const tabs = await chrome.tabs.query({ active: true, currentWindow: true });
  const tab = tabs[0];
  if (!tab || typeof tab.id !== "number" || !isOnlyFansUrl(tab.url || "")) {
    throw new Error("Abre OnlyFans en esta pestaña antes de exportar.");
  }
  return tab;
}

async function collectAuth() {
  const tab = await activeOnlyFansTab();
  const cookieOptions = { domain: "onlyfans.com" };
  if (tab.cookieStoreId) {
    cookieOptions.storeId = tab.cookieStoreId;
  }

  let session;
  try {
    session = await chrome.tabs.sendMessage(tab.id, {
      type: "ofbackup-read-session"
    });
  } catch (_error) {
    throw new Error("Recarga la pestaña de OnlyFans y vuelve a intentarlo.");
  }
  const cookies = await chrome.cookies.getAll(cookieOptions);

  const auth = {
    sess: cookieValue(cookies, "sess"),
    auth_id: cookieValue(cookies, "auth_id"),
    "x-bc": session && session.xBc ? session.xBc : "",
    user_agent: session && session.userAgent ? session.userAgent : ""
  };

  if (!auth.sess || !auth.auth_id) {
    throw new Error("No encontré una sesión activa. Inicia sesión y vuelve a intentarlo.");
  }
  if (!auth["x-bc"]) {
    throw new Error("Falta x-bc. Recarga OnlyFans, espera a que termine y prueba otra vez.");
  }
  if (!auth.user_agent) {
    throw new Error("No se pudo leer el User-Agent del navegador.");
  }
  return auth;
}

async function downloadExport(auth) {
  const payload = buildExport(auth);
  const blob = new Blob([`${JSON.stringify(payload, null, 2)}\n`], {
    type: "application/json"
  });
  const url = URL.createObjectURL(blob);
  try {
    await chrome.downloads.download({
      url,
      filename: EXPORT_FILENAME,
      conflictAction: "overwrite",
      saveAs: false
    });
  } catch (error) {
    URL.revokeObjectURL(url);
    throw error;
  }
}

button.addEventListener("click", async () => {
  button.disabled = true;
  showStatus("Leyendo la sesión local…");
  try {
    const auth = await collectAuth();
    await downloadExport(auth);
    showStatus("✓ OFBackup-auth.json guardado en Descargas.", "success");
  } catch (error) {
    showStatus(`✗ ${error.message || "No se pudo exportar."}`, "error");
  } finally {
    button.disabled = false;
  }
});


// ---- Exportar sesión mediante QR (sin red) -------------------------------------------------
const qrStartButton = document.querySelector("#qr-start");
const qrPanel = document.querySelector("#qr-panel");
const qrCanvas = document.querySelector("#qr-canvas");
const qrStep = document.querySelector("#qr-step");
const qrCodeText = document.querySelector("#qr-code");
const qrTimer = document.querySelector("#qr-timer");
const qrCancelButton = document.querySelector("#qr-cancel");
const FRAME_MS = 1100;
let qrState = null;

function drawQr(text) {
  const { size, modules } = encodeQr(text);
  const quiet = 4;
  const scale = Math.floor(qrCanvas.width / (size + quiet * 2));
  const offset = Math.floor((qrCanvas.width - size * scale) / 2);
  const ctx = qrCanvas.getContext("2d");
  ctx.fillStyle = "#fff";
  ctx.fillRect(0, 0, qrCanvas.width, qrCanvas.height);
  ctx.fillStyle = "#000";
  for (let y = 0; y < size; y += 1) {
    for (let x = 0; x < size; x += 1) {
      if (modules[y][x]) ctx.fillRect(offset + x * scale, offset + y * scale, scale, scale);
    }
  }
}

/** Borra todo rastro de la transferencia: QR, código, claves y temporizadores. */
function stopQr(message = "", kind = "") {
  if (qrState) {
    clearInterval(qrState.tick);
    clearInterval(qrState.cycle);
    wipe(qrState.packet, qrState.plain);
    qrState = null;
  }
  qrCanvas.getContext("2d").clearRect(0, 0, qrCanvas.width, qrCanvas.height);
  qrCodeText.textContent = "";
  qrStep.textContent = "";
  qrTimer.textContent = "";
  qrPanel.hidden = true;
  qrStartButton.disabled = false;
  if (message) showStatus(message, kind);
}

async function startQr() {
  qrStartButton.disabled = true;
  stopQr();
  qrStartButton.disabled = true;
  showStatus("Leyendo la sesión y cifrándola…");
  let auth = null;
  try {
    auth = await collectAuth();
    const code = generateCode();
    const plain = plainFromAuth(auth);
    const packet = await seal(plain, code);
    const frames = await toFragments(packet);
    auth = null;
    const expiresAt = Date.now() + TTL_SECONDS * 1000;
    qrState = { packet, plain, frames, index: 0, tick: 0, cycle: 0 };
    qrCodeText.textContent = formatCode(code);
    qrPanel.hidden = false;
    const show = () => {
      drawQr(frames[qrState.index]);
      qrStep.textContent = frames.length > 1
        ? `QR ${qrState.index + 1} de ${frames.length}: escanéalos todos, en cualquier orden`
        : "Escanea este QR con OF Downloader";
    };
    show();
    if (frames.length > 1) {
      qrState.cycle = setInterval(() => {
        qrState.index = (qrState.index + 1) % frames.length;
        show();
      }, FRAME_MS);
    }
    const update = () => {
      const left = Math.ceil((expiresAt - Date.now()) / 1000);
      if (left <= 0) {
        stopQr("El QR caducó y se borró. Genera otro si lo necesitas.", "error");
        return;
      }
      qrTimer.textContent = `Caduca en ${Math.floor(left / 60)}:${String(left % 60).padStart(2, "0")}`;
    };
    update();
    qrState.tick = setInterval(update, 500);
    showStatus("Escanea el QR en OF Downloader → Importar sesión mediante QR, y escribe el código.");
  } catch (error) {
    stopQr(`✗ ${error.message || "No se pudo generar el QR."}`, "error");
  }
}

qrStartButton.addEventListener("click", startQr);
qrCancelButton.addEventListener("click", () => stopQr("Transferencia cancelada. Se borraron el QR y el código."));
window.addEventListener("pagehide", () => stopQr());

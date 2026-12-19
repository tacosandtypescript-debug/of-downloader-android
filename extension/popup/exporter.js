"use strict";

import {
  EXPORT_FILENAME,
  buildExport,
  cookieValue,
  isOnlyFansUrl,
  normalizeReceiverUrl,
  parseReceiverLink,
  validateReceiverCode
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
const findReceiverButton = document.querySelector("#find-receiver");
const sendLocalButton = document.querySelector("#send-local");
const receiverLinkInput = document.querySelector("#receiver-link");
const receiverUrlInput = document.querySelector("#receiver-url");
const receiverCodeInput = document.querySelector("#receiver-code");
const status = document.querySelector("#status");
let pairedToken = "";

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

async function sendLocalExport(auth) {
  const quickLink = receiverLinkInput.value.trim();
  const receiver = quickLink
    ? parseReceiverLink(quickLink)
    : {
        receiverUrl: normalizeReceiverUrl(receiverUrlInput.value),
        code: pairedToken ? "" : validateReceiverCode(receiverCodeInput.value)
      };
  const response = await fetch(`${receiver.receiverUrl}/upload`, {
    method: "POST",
    headers: {
      "Content-Type": "application/json"
    },
    body: JSON.stringify({
      code: receiver.code,
      token: pairedToken,
      auth: buildExport(auth)
    })
  });
  let payload = {};
  try {
    payload = await response.json();
  } catch (_error) {
    payload = {};
  }
  if (!response.ok || !payload.ok) {
    throw new Error(payload.error || "OF Downloader rechazo el envio local.");
  }
  return payload;
}

function candidateReceiverUrls() {
  const urls = new Set([
    "http://127.0.0.1:8765",
    "http://localhost:8765",
    "http://192.168.43.1:8765",
    "http://172.20.10.1:8765",
    "http://10.0.0.1:8765"
  ]);
  for (const prefix of ["192.168.1", "192.168.0", "192.168.43", "10.0.0"]) {
    for (let host = 1; host <= 254; host += 1) {
      urls.add(`http://${prefix}.${host}:8765`);
    }
  }
  return [...urls];
}

async function fetchWithTimeout(url, options = {}, timeoutMs = 450) {
  const controller = new AbortController();
  const timeoutId = setTimeout(() => controller.abort(), timeoutMs);
  try {
    return await fetch(url, { ...options, signal: controller.signal });
  } finally {
    clearTimeout(timeoutId);
  }
}

async function pairReceiver(baseUrl) {
  const response = await fetchWithTimeout(`${baseUrl}/pair`, {
    method: "POST",
    headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ client: "OF Downloader Exporter" })
  }, 1200);
  const payload = await response.json();
  if (!response.ok || !payload.ok || !payload.token) {
    throw new Error("No se pudo emparejar con OF Downloader.");
  }
  pairedToken = payload.token;
  receiverUrlInput.value = baseUrl;
  receiverCodeInput.value = "";
  receiverLinkInput.value = "";
  return baseUrl;
}

async function findReceiver() {
  const candidates = candidateReceiverUrls();
  let index = 0;
  const workers = Array.from({ length: 32 }, async () => {
    while (index < candidates.length) {
      const baseUrl = candidates[index];
      index += 1;
      try {
        const response = await fetchWithTimeout(`${baseUrl}/discover`);
        const payload = await response.json();
        if (response.ok && payload.ok && payload.app === "OF Downloader") {
          return await pairReceiver(baseUrl);
        }
      } catch (_error) {
        continue;
      }
    }
    return "";
  });
  for (const worker of workers) {
    const found = await worker;
    if (found) {
      return found;
    }
  }
  throw new Error("No encontre OF Downloader. Usa el enlace rapido manual.");
}

receiverLinkInput.addEventListener("input", () => {
  const quickLink = receiverLinkInput.value.trim();
  if (!quickLink) {
    return;
  }
  try {
    const receiver = parseReceiverLink(quickLink);
    receiverUrlInput.value = receiver.receiverUrl;
    receiverCodeInput.value = receiver.code;
  } catch (_error) {
    return;
  }
});

findReceiverButton.addEventListener("click", async () => {
  findReceiverButton.disabled = true;
  sendLocalButton.disabled = true;
  showStatus("Buscando OF Downloader en la red local...");
  try {
    const found = await findReceiver();
    showStatus(`✓ Receptor encontrado: ${found}. Ya puedes enviar.`, "success");
  } catch (error) {
    showStatus(`✗ ${error.message || "No se encontro OF Downloader."}`, "error");
  } finally {
    findReceiverButton.disabled = false;
    sendLocalButton.disabled = false;
  }
});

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

sendLocalButton.addEventListener("click", async () => {
  button.disabled = true;
  sendLocalButton.disabled = true;
  showStatus("Leyendo sesion y enviando a OF Downloader...");
  try {
    const auth = await collectAuth();
    await sendLocalExport(auth);
    showStatus("✓ Enviado y guardado en OF Downloader. Ahora ejecuta of probar.", "success");
  } catch (error) {
    showStatus(`✗ ${error.message || "No se pudo enviar."}`, "error");
  } finally {
    button.disabled = false;
    sendLocalButton.disabled = false;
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

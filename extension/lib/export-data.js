export const EXPORT_FORMAT = "ofbackup-auth";
export const EXPORT_VERSION = 1;
export const EXPORT_FILENAME = "OFBackup-auth.json";

export function isOnlyFansUrl(value) {
  try {
    const url = new URL(value);
    const host = url.hostname.toLowerCase();
    return (
      url.protocol === "https:" &&
      (host === "onlyfans.com" || host.endsWith(".onlyfans.com"))
    );
  } catch (_error) {
    return false;
  }
}

export function cookieValue(cookies, name) {
  const cookie = cookies.find((item) => item.name === name);
  return cookie ? cookie.value : "";
}

export function buildExport(auth, createdAt = new Date().toISOString()) {
  return {
    format: EXPORT_FORMAT,
    version: EXPORT_VERSION,
    created_at: createdAt,
    auth: {
      sess: auth.sess,
      auth_id: auth.auth_id,
      "x-bc": auth["x-bc"],
      user_agent: auth.user_agent
    }
  };
}

export function normalizeReceiverUrl(value) {
  const trimmed = String(value || "").trim().replace(/\/+$/, "");
  if (!trimmed) {
    throw new Error("Falta la URL local que muestra OF Downloader.");
  }
  const url = new URL(trimmed);
  if (url.protocol !== "http:") {
    throw new Error("La URL debe empezar con http://");
  }
  if (!url.hostname || url.username || url.password || url.search || url.hash) {
    throw new Error("La URL local no tiene un formato valido.");
  }
  return url.origin;
}

export function validateReceiverCode(value) {
  const code = String(value || "").trim();
  if (!/^\d{6}$/.test(code)) {
    throw new Error("El codigo debe tener 6 numeros.");
  }
  return code;
}

export function parseReceiverLink(value) {
  const raw = String(value || "").trim();
  if (!raw) {
    throw new Error("Falta el enlace rapido que muestra OF Downloader.");
  }
  const url = new URL(raw);
  const code = validateReceiverCode(url.searchParams.get("code") || "");
  return {
    receiverUrl: normalizeReceiverUrl(url.origin),
    code
  };
}

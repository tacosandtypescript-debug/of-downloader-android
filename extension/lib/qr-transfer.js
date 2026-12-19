// Transferencia de sesión por QR, sin red. Formato "OF1" (ver docs/VINCULACION_QR_SIN_RED.md).
//
//  Paquete = versión(1) | creado(4, s) | ttl(2, s) | sal(16) | nonce(12) | AES-256-GCM(texto)+etiqueta(16)
//  Fragmento = OF1.<i>.<n>.<h8>.<paquete en base64url, trozo i>
//
// El código de 12 caracteres NO viaja en el QR: se muestra aparte y se teclea en el teléfono.
// Esta capa no escribe nada en disco, ni en el portapapeles, ni en el registro.
"use strict";

export const ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"; // Crockford: sin I, L, O, U
export const CODE_LENGTH = 12; // 60 bits
export const ITERATIONS = 600000;
export const TTL_SECONDS = 180;
export const FRAME_MAX_CHARS = 190; // cabe en un QR de versión ≤ 10 con corrección M
export const PACKET_VERSION = 1;
const HEADER_LENGTH = 35;

export function toBase64Url(bytes) {
  let binary = "";
  for (const b of bytes) binary += String.fromCharCode(b);
  return btoa(binary).replace(/\+/g, "-").replace(/\//g, "_").replace(/=+$/, "");
}

export function fromBase64Url(text) {
  const padded = text.replace(/-/g, "+").replace(/_/g, "/") + "=".repeat((4 - (text.length % 4)) % 4);
  const binary = atob(padded);
  const out = new Uint8Array(binary.length);
  for (let i = 0; i < binary.length; i++) out[i] = binary.charCodeAt(i);
  return out;
}

/** Código aleatorio nuevo para cada transferencia (256 es múltiplo de 32: sin sesgo). */
export function generateCode() {
  const bytes = crypto.getRandomValues(new Uint8Array(CODE_LENGTH));
  let code = "";
  for (const b of bytes) code += ALPHABET[b & 31];
  return code;
}

export function formatCode(code) {
  return code.match(/.{1,4}/g).join("-");
}

/** Mismo criterio que la app: mayúsculas, sin guiones ni espacios, O→0, I y L→1. */
export function normalizeCode(text) {
  return String(text || "").toUpperCase().replace(/[\s-]/g, "").replace(/O/g, "0").replace(/[IL]/g, "1");
}

/** Contenido mínimo: [sess, auth_id, x-bc, user_agent]. */
export function plainFromAuth(auth) {
  return new TextEncoder().encode(JSON.stringify([auth.sess, auth.auth_id, auth["x-bc"], auth.user_agent]));
}

async function deriveKey(code, salt, usage) {
  const material = await crypto.subtle.importKey("raw", new TextEncoder().encode(code), "PBKDF2", false, ["deriveKey"]);
  return crypto.subtle.deriveKey(
    { name: "PBKDF2", hash: "SHA-256", salt, iterations: ITERATIONS },
    material,
    { name: "AES-GCM", length: 256 },
    false,
    usage,
  );
}

/** Cifra `plain` (Uint8Array). Los parámetros opcionales existen solo para las pruebas con vectores fijos. */
export async function seal(plain, code, options = {}) {
  const salt = options.salt || crypto.getRandomValues(new Uint8Array(16));
  const nonce = options.nonce || crypto.getRandomValues(new Uint8Array(12));
  const created = options.created ?? Math.floor(Date.now() / 1000);
  const ttl = options.ttl ?? TTL_SECONDS;
  const header = new Uint8Array(HEADER_LENGTH);
  const view = new DataView(header.buffer);
  header[0] = PACKET_VERSION;
  view.setUint32(1, created, false);
  view.setUint16(5, ttl, false);
  header.set(salt, 7);
  header.set(nonce, 23);
  const key = await deriveKey(code, salt, ["encrypt"]);
  const sealed = new Uint8Array(
    await crypto.subtle.encrypt({ name: "AES-GCM", iv: nonce, additionalData: header, tagLength: 128 }, key, plain),
  );
  const packet = new Uint8Array(header.length + sealed.length);
  packet.set(header, 0);
  packet.set(sealed, header.length);
  return packet;
}

/** Descifra un paquete (la app Android hace lo mismo; aquí se usa en las pruebas). */
export async function open(packet, code, now = Date.now() / 1000) {
  const header = packet.slice(0, HEADER_LENGTH);
  if (header[0] !== PACKET_VERSION) throw new Error("versión no admitida");
  const view = new DataView(header.buffer, header.byteOffset);
  const created = view.getUint32(1, false);
  const ttl = view.getUint16(5, false);
  if (now < created - 60 || now > created + ttl + 60) throw new Error("QR caducado");
  const key = await deriveKey(normalizeCode(code), header.slice(7, 23), ["decrypt"]);
  return new Uint8Array(
    await crypto.subtle.decrypt(
      { name: "AES-GCM", iv: header.slice(23, 35), additionalData: header, tagLength: 128 },
      key,
      packet.slice(HEADER_LENGTH),
    ),
  );
}

export async function packetId(packet) {
  const digest = new Uint8Array(await crypto.subtle.digest("SHA-256", packet));
  return Array.from(digest.slice(0, 4), (b) => b.toString(16).padStart(2, "0")).join("");
}

/** Reparte el paquete en fragmentos numerados de a lo sumo `maxChars` caracteres. */
export async function toFragments(packet, maxChars = FRAME_MAX_CHARS) {
  const id = await packetId(packet);
  const room = maxChars - `OF1.99.99.${id}.`.length;
  const raw = Math.floor(room / 4) * 3;
  const pieces = [];
  for (let i = 0; i < packet.length; i += raw) pieces.push(packet.slice(i, i + raw));
  return pieces.map((piece, i) => `OF1.${i + 1}.${pieces.length}.${id}.${toBase64Url(piece)}`);
}

/** Sobrescribe un buffer para no dejar la clave o el texto plano en memoria más de lo necesario. */
export function wipe(...buffers) {
  for (const b of buffers) if (b && b.fill) b.fill(0);
}

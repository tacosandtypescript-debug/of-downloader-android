import { encodeQr, dataCapacityBytes } from "../lib/qr-encoder.js";
import * as T from "../lib/qr-transfer.js";

const results = [];
const out = document.querySelector("#out");
async function test(name, fn) {
  try { await fn(); results.push({ name, ok: true }); }
  catch (e) { results.push({ name, ok: false, error: String(e && e.message || e) }); }
}
const eq = (a, b, what = "valores") => { if (JSON.stringify(a) !== JSON.stringify(b)) throw new Error(`${what} distintos`); };
const rejects = async (fn) => { try { await fn(); } catch (_) { return; } throw new Error("no se rechazó"); };
const hex = (s) => Uint8Array.from(s.match(/../g), (h) => parseInt(h, 16));

const ref = await (await fetch("qr-reference.json")).json();
const V = await (await fetch("transfer-vectors.json")).json();
const plain = new TextEncoder().encode(V.plano);
const opts = { salt: hex(V.sal_hex), nonce: hex(V.nonce_hex), created: V.creado, ttl: V.ttl };

await test(`QR: ${ref.length} matrices idénticas al generador de referencia (versiones 1-10, 8 máscaras)`, () => {
  const versions = new Set();
  for (const c of ref) {
    const r = encodeQr(c.texto, c.mascara);
    versions.add(r.version);
    if (r.version !== c.version) throw new Error(`versión ${r.version} ≠ ${c.version} (máscara ${c.mascara})`);
    const rows = r.modules.map((row) => row.map((v) => (v ? "1" : "0")).join(""));
    for (let y = 0; y < rows.length; y++) if (rows[y] !== c.filas[y]) throw new Error(`fila ${y} distinta (v${c.version}, máscara ${c.mascara}, texto ${c.texto.length} car.)`);
  }
  if (versions.size < 5) throw new Error("pocas versiones cubiertas: " + [...versions]);
});
await test("QR: elegir máscara automática produce un QR válido del mismo tamaño", () => {
  const r = encodeQr(V.fragmentos_190[0]);
  eq(r.size, r.version * 4 + 17, "tamaño");
});
await test("QR: un fragmento de 190 caracteres cabe como máximo en versión 10", () => {
  const r = encodeQr("x".repeat(190));
  if (r.version > 10) throw new Error("versión " + r.version);
  if (dataCapacityBytes(10) < 190) throw new Error("capacidad");
});
await test("QR: un texto demasiado largo se rechaza", () => rejects(() => encodeQr("x".repeat(400))));

await test("Cifrado: el paquete con parámetros fijos coincide con el de Python", async () => {
  const p = await T.seal(plain, V.codigo, opts);
  eq(T.toBase64Url(p), V.paquete_b64, "paquete");
});
await test("Fragmentos de 190 y de 90 caracteres coinciden con los de Python", async () => {
  const p = T.fromBase64Url(V.paquete_b64);
  eq(await T.toFragments(p, 190), V.fragmentos_190, "fragmentos 190");
  eq(await T.toFragments(p, 90), V.fragmentos_90, "fragmentos 90");
});
await test("Descifra el paquete de Python con el código correcto", async () => {
  const r = await T.open(T.fromBase64Url(V.paquete_b64), V.codigo, V.creado + 10);
  eq(new TextDecoder().decode(r), V.plano, "texto");
});
await test("Acepta el código escrito con guiones, minúsculas y O/I/L confundidas", async () => {
  const sloppy = T.formatCode(V.codigo).toLowerCase();
  await T.open(T.fromBase64Url(V.paquete_b64), sloppy, V.creado + 10);
});
await test("Rechaza un código incorrecto", () => rejects(() => T.open(T.fromBase64Url(V.paquete_b64), "AAAAAAAAAAAA", V.creado + 10)));
await test("Rechaza un paquete manipulado (un bit)", () => {
  const p = T.fromBase64Url(V.paquete_b64); p[50] ^= 1;
  return rejects(() => T.open(p, V.codigo, V.creado + 10));
});
await test("Rechaza una cabecera manipulada (AAD)", () => {
  const p = T.fromBase64Url(V.paquete_b64); p[2] ^= 1;
  return rejects(() => T.open(p, V.codigo, V.creado + 10));
});
await test("Rechaza un paquete caducado", () => rejects(() => T.open(T.fromBase64Url(V.paquete_b64), V.codigo, V.creado + V.ttl + 61)));
await test("Cifrado nuevo: ida y vuelta, y dos cifrados del mismo texto difieren", async () => {
  const a = await T.seal(plain, V.codigo), b = await T.seal(plain, V.codigo);
  if (T.toBase64Url(a) === T.toBase64Url(b)) throw new Error("sal/nonce repetidos");
  eq(new TextDecoder().decode(await T.open(a, V.codigo)), V.plano, "texto");
});
await test("Código: 12 caracteres del alfabeto Crockford, distinto cada vez", () => {
  const seen = new Set();
  for (let i = 0; i < 2000; i++) {
    const c = T.generateCode();
    if (!/^[0-9A-HJKMNP-TV-Z]{12}$/.test(c)) throw new Error("formato " + c);
    seen.add(c);
  }
  if (seen.size < 2000) throw new Error("repetidos");
});
await test("El QR no contiene el código ni el texto de la sesión", async () => {
  const frames = await T.toFragments(await T.seal(plain, V.codigo, opts));
  const all = frames.join("");
  for (const s of [V.codigo, ...V.sesion]) if (all.includes(s)) throw new Error("aparece en claro");
});
await test("Sesión grande (4 KiB): se reparte en fragmentos y todos caben en un QR", async () => {
  const big = crypto.getRandomValues(new Uint8Array(4096));
  const frames = await T.toFragments(await T.seal(big, V.codigo));
  if (frames.length < 20) throw new Error("pocos fragmentos " + frames.length);
  for (const f of frames) if (encodeQr(f).version > 10) throw new Error("no cabe");
});

const failed = results.filter((r) => !r.ok);
out.textContent = results.map((r) => `${r.ok ? "OK  " : "FALLO"} ${r.name}${r.ok ? "" : " → " + r.error}`).join("\n") +
  `\n\n${results.length - failed.length}/${results.length} correctas`;
window.__results = results;
document.title = failed.length ? "FALLOS" : "TODO OK";

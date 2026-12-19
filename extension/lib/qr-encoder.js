// Generador de códigos QR local (modo byte, corrección M, versiones 1 a 10).
// No usa red ni librerías externas. Sigue ISO/IEC 18004; se verifica módulo a
// módulo contra un generador de referencia (tests/qr-reference.json).
"use strict";

export const MAX_VERSION = 10;
// Bloques y bytes de corrección por bloque, nivel M, versiones 1..10 (índice = versión).
const ECC_PER_BLOCK = [-1, 10, 16, 26, 18, 24, 16, 18, 22, 22, 26];
const NUM_BLOCKS = [-1, 1, 1, 1, 2, 2, 4, 4, 4, 5, 5];

function alignmentPositions(ver) {
  if (ver === 1) return [];
  const num = Math.floor(ver / 7) + 2;
  const step = ver === 32 ? 26 : Math.ceil((ver * 4 + 4) / (num * 2 - 2)) * 2;
  const result = [6];
  for (let pos = ver * 4 + 10; result.length < num; pos -= step) result.splice(1, 0, pos);
  return result;
}

function rawDataModules(ver) {
  let result = (16 * ver + 128) * ver + 64;
  if (ver >= 2) {
    const num = Math.floor(ver / 7) + 2;
    result -= (25 * num - 10) * num - 55;
    if (ver >= 7) result -= 36;
  }
  return result;
}

export function dataCapacityBytes(ver) {
  const raw = Math.floor(rawDataModules(ver) / 8);
  const data = raw - ECC_PER_BLOCK[ver] * NUM_BLOCKS[ver];
  const countBits = ver < 10 ? 8 : 16;
  return Math.floor((data * 8 - 4 - countBits) / 8);
}

// ---- Reed-Solomon sobre GF(256), polinomio 0x11D ----
function gfMul(x, y) {
  let z = 0;
  for (let i = 7; i >= 0; i--) {
    z = (z << 1) ^ ((z >>> 7) * 0x11d);
    z ^= ((y >>> i) & 1) * x;
  }
  return z;
}
function rsDivisor(degree) {
  const result = new Array(degree).fill(0);
  result[degree - 1] = 1;
  let root = 1;
  for (let i = 0; i < degree; i++) {
    for (let j = 0; j < result.length; j++) {
      result[j] = gfMul(result[j], root);
      if (j + 1 < result.length) result[j] ^= result[j + 1];
    }
    root = gfMul(root, 0x02);
  }
  return result;
}
function rsRemainder(data, divisor) {
  const result = new Array(divisor.length).fill(0);
  for (const b of data) {
    const factor = b ^ result.shift();
    result.push(0);
    divisor.forEach((coef, i) => { result[i] ^= gfMul(coef, factor); });
  }
  return result;
}

function bitsOf(value, len, out) {
  for (let i = len - 1; i >= 0; i--) out.push((value >>> i) & 1);
}

export function makeCodewords(bytes, ver) {
  const bits = [];
  bitsOf(0x4, 4, bits);
  bitsOf(bytes.length, ver < 10 ? 8 : 16, bits);
  for (const b of bytes) bitsOf(b, 8, bits);
  const rawCw = Math.floor(rawDataModules(ver) / 8);
  const dataCw = rawCw - ECC_PER_BLOCK[ver] * NUM_BLOCKS[ver];
  const capBits = dataCw * 8;
  if (bits.length > capBits) throw new Error("Los datos no caben en el QR.");
  bitsOf(0, Math.min(4, capBits - bits.length), bits);
  bitsOf(0, (8 - (bits.length % 8)) % 8, bits);
  for (let pad = 0xec; bits.length < capBits; pad ^= 0xec ^ 0x11) bitsOf(pad, 8, bits);
  const data = [];
  for (let i = 0; i < bits.length; i += 8) {
    let v = 0;
    for (let j = 0; j < 8; j++) v = (v << 1) | bits[i + j];
    data.push(v);
  }
  // Intercalado por bloques.
  const nb = NUM_BLOCKS[ver];
  const eccLen = ECC_PER_BLOCK[ver];
  const numShort = nb - (rawCw % nb);
  const shortLen = Math.floor(rawCw / nb) - eccLen;
  const div = rsDivisor(eccLen);
  const blocks = [];
  for (let i = 0, k = 0; i < nb; i++) {
    const len = shortLen + (i < numShort ? 0 : 1);
    const dat = data.slice(k, k + len);
    k += len;
    const ecc = rsRemainder(dat, div);
    if (i < numShort) dat.push(0);
    blocks.push(dat.concat(ecc));
  }
  const result = [];
  for (let i = 0; i < blocks[0].length; i++) {
    blocks.forEach((blk, j) => {
      if (i !== shortLen || j >= numShort) result.push(blk[i]);
    });
  }
  return result;
}

class Matrix {
  constructor(ver) {
    this.ver = ver;
    this.size = ver * 4 + 17;
    this.mod = Array.from({ length: this.size }, () => new Array(this.size).fill(false));
    this.fn = Array.from({ length: this.size }, () => new Array(this.size).fill(false));
    this.drawFunctionPatterns();
  }
  set(x, y, dark) { this.mod[y][x] = dark; this.fn[y][x] = true; }
  drawFunctionPatterns() {
    const n = this.size;
    for (let i = 0; i < n; i++) { this.set(6, i, i % 2 === 0); this.set(i, 6, i % 2 === 0); }
    this.finder(3, 3); this.finder(n - 4, 3); this.finder(3, n - 4);
    const pos = alignmentPositions(this.ver);
    for (let a = 0; a < pos.length; a++) {
      for (let b = 0; b < pos.length; b++) {
        if ((a === 0 && b === 0) || (a === 0 && b === pos.length - 1) || (a === pos.length - 1 && b === 0)) continue;
        this.alignment(pos[a], pos[b]);
      }
    }
    this.drawFormat(0);
    this.drawVersion();
  }
  finder(cx, cy) {
    for (let dy = -4; dy <= 4; dy++) {
      for (let dx = -4; dx <= 4; dx++) {
        const dist = Math.max(Math.abs(dx), Math.abs(dy));
        const x = cx + dx, y = cy + dy;
        if (x >= 0 && x < this.size && y >= 0 && y < this.size) this.set(x, y, dist !== 2 && dist !== 4);
      }
    }
  }
  alignment(cx, cy) {
    for (let dy = -2; dy <= 2; dy++) {
      for (let dx = -2; dx <= 2; dx++) this.set(cx + dx, cy + dy, Math.max(Math.abs(dx), Math.abs(dy)) !== 1);
    }
  }
  drawFormat(mask) {
    const data = (0 << 3) | mask; // nivel M = 00
    let rem = data;
    for (let i = 0; i < 10; i++) rem = (rem << 1) ^ ((rem >>> 9) * 0x537);
    const bits = ((data << 10) | rem) ^ 0x5412;
    const bit = (i) => ((bits >>> i) & 1) !== 0;
    for (let i = 0; i <= 5; i++) this.set(8, i, bit(i));
    this.set(8, 7, bit(6)); this.set(8, 8, bit(7)); this.set(7, 8, bit(8));
    for (let i = 9; i < 15; i++) this.set(14 - i, 8, bit(i));
    const n = this.size;
    for (let i = 0; i < 8; i++) this.set(n - 1 - i, 8, bit(i));
    for (let i = 8; i < 15; i++) this.set(8, n - 15 + i, bit(i));
    this.set(8, n - 8, true);
  }
  drawVersion() {
    if (this.ver < 7) return;
    let rem = this.ver;
    for (let i = 0; i < 12; i++) rem = (rem << 1) ^ ((rem >>> 11) * 0x1f25);
    const bits = (this.ver << 12) | rem;
    for (let i = 0; i < 18; i++) {
      const color = ((bits >>> i) & 1) !== 0;
      const a = this.size - 11 + (i % 3), b = Math.floor(i / 3);
      this.set(a, b, color); this.set(b, a, color);
    }
  }
  drawCodewords(data) {
    let i = 0;
    for (let right = this.size - 1; right >= 1; right -= 2) {
      if (right === 6) right = 5;
      for (let vert = 0; vert < this.size; vert++) {
        for (let j = 0; j < 2; j++) {
          const x = right - j;
          const upward = ((right + 1) & 2) === 0;
          const y = upward ? this.size - 1 - vert : vert;
          if (!this.fn[y][x] && i < data.length * 8) {
            this.mod[y][x] = ((data[i >>> 3] >>> (7 - (i & 7))) & 1) !== 0;
            i++;
          }
        }
      }
    }
  }
  applyMask(mask) {
    for (let y = 0; y < this.size; y++) {
      for (let x = 0; x < this.size; x++) {
        let inv;
        switch (mask) {
          case 0: inv = (x + y) % 2 === 0; break;
          case 1: inv = y % 2 === 0; break;
          case 2: inv = x % 3 === 0; break;
          case 3: inv = (x + y) % 3 === 0; break;
          case 4: inv = (Math.floor(x / 3) + Math.floor(y / 2)) % 2 === 0; break;
          case 5: inv = ((x * y) % 2) + ((x * y) % 3) === 0; break;
          case 6: inv = (((x * y) % 2) + ((x * y) % 3)) % 2 === 0; break;
          default: inv = (((x + y) % 2) + ((x * y) % 3)) % 2 === 0; break;
        }
        if (!this.fn[y][x] && inv) this.mod[y][x] = !this.mod[y][x];
      }
    }
  }
  penalty() {
    const n = this.size, m = this.mod;
    let result = 0;
    const runs = (get) => {
      for (let a = 0; a < n; a++) {
        let run = 1;
        for (let b = 1; b < n; b++) {
          if (get(a, b) === get(a, b - 1)) { run++; if (run === 5) result += 3; else if (run > 5) result++; } else run = 1;
        }
      }
    };
    runs((y, x) => m[y][x]);
    runs((x, y) => m[y][x]);
    for (let y = 0; y < n - 1; y++) for (let x = 0; x < n - 1; x++) {
      if (m[y][x] === m[y][x + 1] && m[y][x] === m[y + 1][x] && m[y][x] === m[y + 1][x + 1]) result += 3;
    }
    const pat = [true, false, true, true, true, false, true, false, false, false, false];
    const matchAt = (get, a, b) => {
      let f1 = true, f2 = true;
      for (let k = 0; k < 11; k++) { if (get(a, b + k) !== pat[k]) f1 = false; if (get(a, b + k) !== pat[10 - k]) f2 = false; }
      return f1 || f2;
    };
    for (let a = 0; a < n; a++) for (let b = 0; b + 11 <= n; b++) {
      if (matchAt((y, x) => m[y][x], a, b)) result += 40;
      if (matchAt((x, y) => m[y][x], a, b)) result += 40;
    }
    let dark = 0;
    for (const row of m) for (const v of row) if (v) dark++;
    const total = n * n;
    result += (Math.ceil(Math.abs(dark * 20 - total * 10) / total) - 1) * 10;
    return result;
  }
}

export function utf8(text) { return new TextEncoder().encode(text); }

/** Devuelve { version, size, modules: boolean[][], mask }. `mask` -1 elige la de menor penalización. */
export function encodeQr(text, mask = -1) {
  const bytes = utf8(text);
  let ver = 1;
  while (ver <= MAX_VERSION && dataCapacityBytes(ver) < bytes.length) ver++;
  if (ver > MAX_VERSION) throw new Error("El texto es demasiado largo para este QR.");
  const codewords = makeCodewords(bytes, ver);
  const build = (mk) => {
    const mx = new Matrix(ver);
    mx.drawCodewords(codewords);
    mx.applyMask(mk);
    mx.drawFormat(mk);
    return mx;
  };
  let best = null, bestMask = mask;
  if (mask >= 0) best = build(mask);
  else {
    let bestPen = Infinity;
    for (let mk = 0; mk < 8; mk++) {
      const mx = build(mk);
      const pen = mx.penalty();
      if (pen < bestPen) { bestPen = pen; best = mx; bestMask = mk; }
    }
  }
  return { version: ver, size: best.size, modules: best.mod, mask: bestMask };
}

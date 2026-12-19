"""Genera los vectores de referencia compartidos por la extensión (JavaScript) y Android (Kotlin).

Todo es sintético: el código, la sal y el contenido de la sesión están inventados y no
corresponden a ninguna cuenta. Uso:  python3 -I docs/pruebas/generar_vectores.py
"""
import base64
import hashlib
import json
import os
import struct

import qrcode
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC
from qrcode import constants, util

RAIZ = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
ITER = 600_000
CODIGO = "7K3M9QX2V8TH"  # 12 caracteres, alfabeto Crockford sin I, L, O, U (60 bits)
CREADO = 1_800_000_000
TTL = 180
SAL = bytes(range(16))
NONCE = bytes(range(100, 112))
SESION = ["TESTsess0123456789abcdefgh", "123456789", "0123456789abcdef0123456789abcdef01234567",
          "Mozilla/5.0 (X11; Linux x86_64) PruebaSintetica/1.0"]

b64 = lambda b: base64.urlsafe_b64encode(b).rstrip(b"=").decode()


def clave(codigo, sal):
    return PBKDF2HMAC(hashes.SHA256(), 32, sal, ITER).derive(codigo.encode())


def sellar(plano, codigo, sal, nonce, creado, ttl):
    cab = bytes([1]) + struct.pack(">IH", creado, ttl) + sal + nonce
    return cab + AESGCM(clave(codigo, sal)).encrypt(nonce, plano, cab)


def fragmentos(paquete, max_car):
    h8 = hashlib.sha256(paquete).hexdigest()[:8]
    sitio = max_car - len(f"OF1.99.99.{h8}.")
    crudo = (sitio // 4) * 3
    trozos = [paquete[i:i + crudo] for i in range(0, len(paquete), crudo)]
    return [f"OF1.{i + 1}.{len(trozos)}.{h8}.{b64(c)}" for i, c in enumerate(trozos)]


def matriz(texto, mascara):
    qr = qrcode.QRCode(version=None, error_correction=constants.ERROR_CORRECT_M,
                       mask_pattern=mascara, border=0)
    # Modo byte forzado: con datos solo en mayúsculas la biblioteca elegiría el alfanumérico.
    qr.add_data(util.QRData(texto.encode(), mode=util.MODE_8BIT_BYTE))
    qr.make(fit=True)
    return qr.version, ["".join("1" if v else "0" for v in fila) for fila in qr.get_matrix()]


def main():
    plano = json.dumps(SESION, separators=(",", ":")).encode()
    paquete = sellar(plano, CODIGO, SAL, NONCE, CREADO, TTL)
    vectores = {
        "descripcion": "Vectores sintéticos de OF Downloader QR v1. No corresponden a ninguna cuenta.",
        "codigo": CODIGO, "iteraciones": ITER, "creado": CREADO, "ttl": TTL,
        "sal_hex": SAL.hex(), "nonce_hex": NONCE.hex(),
        "sesion": SESION, "plano": plano.decode(),
        "paquete_b64": b64(paquete), "paquete_sha256_8": hashlib.sha256(paquete).hexdigest()[:8],
        "fragmentos_190": fragmentos(paquete, 190),
        "fragmentos_90": fragmentos(paquete, 90),
    }
    textos = ["A", "hola OF", "OF1.1.2.deadbeef." + "x" * 20, "k" * 60, "qR-" * 40,
              "".join(chr(33 + (i * 7) % 90) for i in range(150)), vectores["fragmentos_190"][0],
              "z" * 205]
    ref = []
    for t in textos:
        for m in range(8):
            ver, filas = matriz(t, m)
            ref.append({"texto": t, "mascara": m, "version": ver, "filas": filas})
    # La extensión vive en su propio repositorio (of-downloader-browser-extensions, carpeta
    # chrome/tests). Define OF_EXTENSION_TESTS para regenerar también allí sus vectores.
    destinos = [(os.environ["OF_EXTENSION_TESTS"], True)] if os.environ.get("OF_EXTENSION_TESTS") else []
    android = os.path.join(RAIZ, "android", "src", "test", "resources", "qr")
    for carpeta, con_ref in destinos + [(android, True)]:
        os.makedirs(carpeta, exist_ok=True)
        with open(os.path.join(carpeta, "transfer-vectors.json"), "w", encoding="utf-8") as f:
            json.dump(vectores, f, ensure_ascii=False, indent=1)
        if con_ref:
            with open(os.path.join(carpeta, "qr-reference.json"), "w", encoding="utf-8") as f:
                json.dump(ref, f)
    print("fragmentos de 190:", len(vectores["fragmentos_190"]), "| paquete:", len(paquete), "bytes | casos QR:", len(ref))


if __name__ == "__main__":
    main()

import os, json, struct, hashlib, base64, random, string, time, sys
import qrcode
from qrcode.util import BIT_LIMIT_TABLE
from qrcode import constants
from cryptography.hazmat.primitives.ciphers.aead import AESGCM
from cryptography.hazmat.primitives import hashes
from cryptography.hazmat.primitives.kdf.pbkdf2 import PBKDF2HMAC

ITER=600_000
ALPHA="0123456789ABCDEFGHJKMNPQRSTVWXYZ"   # Crockford base32 (sin I L O U)
b64=lambda b: base64.urlsafe_b64encode(b).rstrip(b"=").decode()
unb64=lambda s: base64.urlsafe_b64decode(s+"="*(-len(s)%4))
ECC={'L':constants.ERROR_CORRECT_L,'M':constants.ERROR_CORRECT_M,'Q':constants.ERROR_CORRECT_Q}

def min_version(nchars, ecc):
    for v in range(1,41):
        if BIT_LIMIT_TABLE[ECC[ecc]][v] >= 8*nchars+4+(8 if v<10 else 16): return v
    return None
def new_code(): return "".join(random.SystemRandom().choice(ALPHA) for _ in range(10))
def kdf(code,salt):
    return PBKDF2HMAC(hashes.SHA256(),32,salt,ITER).derive(code.replace("-","").upper().encode())
def seal(plain: bytes, code, ttl=120):
    salt=os.urandom(16); nonce=os.urandom(12)
    header=bytes([1])+struct.pack(">IH",int(time.time()),ttl)+salt+nonce      # 35 bytes, va como AAD
    return header+AESGCM(kdf(code,salt)).encrypt(nonce,plain,header)
def frames(packet, max_chars=190):
    h8=hashlib.sha256(packet).hexdigest()[:8]
    room=max_chars-len(f"OF1.99.99.{h8}.")
    raw=(room//4)*3
    chunks=[packet[i:i+raw] for i in range(0,len(packet),raw)]
    return [f"OF1.{i+1}.{len(chunks)}.{h8}.{b64(c)}" for i,c in enumerate(chunks)]
class Assembler:
    def __init__(s): s.n=None; s.h=None; s.got={}; s.dup=0
    def add(s,text):
        p=text.split(".",4)
        if len(p)!=5 or p[0]!="OF1": raise ValueError("no es un QR de OF Downloader")
        i,n,h,d=int(p[1]),int(p[2]),p[3],p[4]
        if s.n is None: s.n,s.h=n,h
        if (n,h)!=(s.n,s.h): raise ValueError("pertenece a otra transferencia")
        if not 1<=i<=n: raise ValueError("fragmento fuera de rango")
        if i in s.got:
            s.dup+=1; return
        s.got[i]=unb64(d)
    def missing(s): return [i for i in range(1,(s.n or 0)+1) if i not in s.got]
    def packet(s):
        if s.missing(): raise ValueError(f"faltan fragmentos {s.missing()}")
        pk=b"".join(s.got[i] for i in range(1,s.n+1))
        if hashlib.sha256(pk).hexdigest()[:8]!=s.h: raise ValueError("integridad: el paquete no coincide")
        return pk
def open_(packet, code, now=None):
    now=now or time.time()
    hd,ct=packet[:35],packet[35:]
    if hd[0]!=1: raise ValueError("versión no admitida")
    created,ttl=struct.unpack(">IH",hd[1:7])
    if not (created-60 <= now <= created+ttl+60): raise ValueError("QR caducado")
    return AESGCM(kdf(code,hd[7:23])).decrypt(hd[23:35],ct,hd)

rnd=lambda n:"".join(random.SystemRandom().choice(string.ascii_letters+string.digits) for _ in range(n))
def session(sizes): # misma longitud que la real; valores inventados
    a=[rnd(sizes[0]),rnd(sizes[1]),rnd(sizes[2]),"Mozilla/5.0 "+rnd(sizes[3]-12)]
    return json.dumps(a,separators=(',',':')).encode()

code=new_code()
print("== 1. Tamaño real (valores sintéticos de la misma longitud) ==")
real=session([26,9,40,101])
full=json.dumps({"format":"ofbackup-auth","version":1,"created_at":"2026-12-19T16:00:00.000Z","auth":dict(zip(["sess","auth_id","x-bc","user_agent"],json.loads(real)))},separators=(',',':')).encode()
print(f"texto plano: JSON completo {len(full)} B | formato compacto {len(real)} B")
for name,pl in (("compacto",real),("completo",full)):
    pk=seal(pl,code); one=f"OF1.1.1.{hashlib.sha256(pk).hexdigest()[:8]}.{b64(pk)}"
    print(f"  [{name}] paquete cifrado {len(pk)} B -> texto de 1 QR {len(one)} car. -> versión mínima L={min_version(len(one),'L')} M={min_version(len(one),'M')} Q={min_version(len(one),'Q')}")
    fr=frames(pk); print(f"           troceado: {len(fr)} QR, el mayor {max(map(len,fr))} car. -> versión mínima M={min_version(max(map(len,fr)),'M')}")
print("\n== 2. Capacidad: sesiones mayores (p. ej. cookies extra) ==")
for extra in (1,2,4,8,16):
    pl=session([26,9,40,101]); pl=pl+os.urandom(0)+b" "*(extra*1024-len(pl)) if extra else pl
    pk=seal(pl,code); fr=frames(pk)
    print(f"  {extra:>2} KiB de sesión -> paquete {len(pk):>6} B -> {len(fr):>3} QR de versión ≤{min_version(max(map(len,fr)),'M')} (ECC M)")
print(f"  máximo teórico de un QR v40-L en bytes: {BIT_LIMIT_TABLE[ECC['L']][40]//8}")

print("\n== 3. Ida y vuelta con el tamaño real (varios QR, desordenados, con repetidos) ==")
pk=seal(full,code); fr=frames(pk,120); print(f"  {len(fr)} QR de ≤120 car. (la sesión completa de 312 B)")
a=Assembler(); order=list(fr)+[fr[0]]; random.shuffle(order)
for t in order: a.add(t)
print("  repetidos ignorados:",a.dup, "| faltan:",a.missing())
print("  descifrado coincide:", open_(a.packet(),code)==full)

print("\n== 4. Fallos esperados ==")
def expect(name,fn):
    try: fn(); print(f"  [FALLO DE LA PRUEBA] {name}: no se rechazó"); sys.exit(1)
    except Exception as e: print(f"  OK  {name}: rechazado ({type(e).__name__}: {str(e)[:60]})")
n=len(fr); a2=Assembler()
for t in fr[:1]+fr[2:]: a2.add(t)
expect("fragmento faltante (falta el 2)",a2.packet)
bad=fr[1][:-2]+("AA" if not fr[1].endswith("AA") else "BB")
a3=Assembler()
for t in [fr[0],bad]+fr[2:]: a3.add(t)
expect("QR modificado (todos presentes; falla el hash del paquete)",a3.packet)
a4=Assembler(); a4.add(fr[0]); expect("QR de otra transferencia",lambda:a4.add(frames(seal(full,code),120)[1]))
expect("QR ajeno / incorrecto",lambda:Assembler().add("https://ejemplo.com"))
expect("código incorrecto",lambda:open_(pk,new_code()))
tam=bytearray(pk); tam[40]^=1
expect("paquete manipulado (etiqueta GCM)",lambda:open_(bytes(tam),code))
exp=seal(full,code,ttl=120); expect("QR caducado",lambda:open_(exp,code,now=time.time()+400))
print("\n== 5. Espacio de claves del código ==")
print(f"  código de 10 caracteres = {10*5} bits; PBKDF2-SHA256 x {ITER:,}")

# imágenes (datos sintéticos)
out=os.path.dirname(os.path.abspath(__file__))
def png(text,name,box=10):
    q=qrcode.QRCode(error_correction=constants.ERROR_CORRECT_M,box_size=box,border=4); q.add_data(text.encode()); q.make(fit=True)
    q.make_image(fill_color="black",back_color="white").save(os.path.join(out,name)); return q.version
pk2=seal(real,code); one=f"OF1.1.1.{hashlib.sha256(pk2).hexdigest()[:8]}.{b64(pk2)}"
print("\nimágenes:",png(one,"qr_unico_real.png",8),"(versión QR único)",png(frames(seal(full,code),120)[0],"qr_fragmento_1de3.png",8))

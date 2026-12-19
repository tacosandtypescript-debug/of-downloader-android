# Transferencia de sesión por QR, sin Internet ni red

Estado: **arquitectura y prueba de capacidad. Todavía no hay código en la app ni en la extensión.** Todo lo que se cuenta como «medido» se ejecutó con el script [`pruebas/qr_prueba_conceptual.py`](pruebas/qr_prueba_conceptual.py), con datos sintéticos de la misma longitud que una sesión real (los valores reales nunca se usan ni se muestran).

## 1. Idea

1. En el PC, la extensión lee la sesión que está autorizada a exportar (`sess`, `auth_id`, `x-bc`, `User-Agent`), la **cifra** y muestra uno o varios QR, junto con un **código de 10 caracteres**.
2. En el teléfono, «Importar sesión mediante QR» abre el lector, recoge los fragmentos, comprueba la integridad, pide el código, descifra y muestra una confirmación.
3. Solo después de confirmar, la sesión se valida y se guarda cifrada en la bóveda.

No interviene ninguna red: ni Internet, ni Wi-Fi, ni servidor, ni IP, ni puertos. El único canal es la cámara del teléfono mirando la pantalla del PC.

## 2. Tamaño real y capacidad (medido)

| Dato | Valor |
|---|---|
| Sesión real, JSON completo del archivo actual | **312 bytes** (valores: 26 + 9 + 40 + 101 caracteres) |
| Formato compacto propuesto (lista de 4 valores) | **189 bytes** |
| Paquete cifrado (cabecera 35 B + texto + etiqueta GCM 16 B) | **240 B** (compacto) · 363 B (completo) |
| Un solo QR con la sesión compacta | 337 caracteres, **versión 14** con corrección M (versión 12 con L) |
| El mismo paquete troceado | **2 QR de versión ≤ 10** (compacto) · 3 QR (completo, ≈185 car. por QR) |
| Máximo teórico de un QR (v40-L) | 2 956 bytes |
| Sesiones más grandes (cookies extra) | 1 KiB → 9 QR · 4 KiB → 33 QR · 16 KiB → 131 QR (todos ≤ v10-M) |

**Conclusión:** la sesión real cabe en **un solo QR** (versión 14), pero es denso. Es más fiable repartirla en **2 QR pequeños** (versión ≤ 10, módulos grandes, escaneo rápido incluso con cámaras modestas). El sistema escala sin cambios a sesiones muchas veces mayores mediante la secuencia numerada.

## 3. Formato

**Fragmento** (texto del QR, modo byte):

```
OF1.<i>.<n>.<h8>.<datos en base64url>
```

- `i` / `n`: número del fragmento y total. `h8`: 8 primeros hex de SHA-256 del paquete completo (identifica la transferencia).
- Tamaño de fragmento objetivo: ≤ 190 caracteres (versión ≤ 10 con corrección M). Si cabe en uno, `n = 1`.
- El teléfono acepta los fragmentos **en cualquier orden**, ignora repetidos, rechaza los de otra transferencia, muestra «3 de 5» y qué faltan.

**Paquete** (lo que se reparte en fragmentos):

```
versión(1) | creado(4, s) | ttl(2, s) | sal(16) | nonce(12) | cifrado AES-256-GCM + etiqueta(16)
```

La cabecera de 35 bytes es el *AAD* de GCM: cualquier cambio en ella invalida el descifrado.

## 4. Seguridad

### 4.1 Clave: por qué no hay par de claves en la ruta principal

El requisito es no usar una contraseña fija ni una clave incrustada en la extensión y la APK. Cumplido: la clave sale de un **código aleatorio nuevo en cada transferencia**, que no existe en ningún archivo.

Un par de claves público/privado temporal necesita que el emisor conozca la clave pública del receptor antes de cifrar. Con un canal de **una sola dirección** (PC → teléfono) eso no es posible sin una clave previa compartida. Por eso la ruta principal usa un código de transferencia; la variante con par de claves es la **ruta B** (sección 6).

### 4.2 Ruta A (principal, un solo sentido)

1. La extensión genera un código de **10 caracteres** (alfabeto sin I, L, O, U; 50 bits de entropía) con el generador criptográfico del navegador. Se muestra en pantalla, **nunca dentro del QR**.
2. Clave de 32 bytes = **PBKDF2-HMAC-SHA256**, 600 000 iteraciones, sal aleatoria de 16 bytes (la misma exigencia que el PIN de la app).
3. Cifrado **AES-256-GCM**, nonce aleatorio de 96 bits, cabecera como AAD.
4. El teléfono comprueba el SHA-256 de los fragmentos **antes** de descifrar, y la etiqueta GCM después.
5. Datos temporales: la extensión no guarda nada (ni `storage`, ni portapapeles, ni archivo) y borra los datos al caducar o cancelar. El teléfono mantiene los fragmentos solo en memoria y los borra al confirmar, cancelar o salir.

### 4.3 Límites (conviene conocerlos)

- **Quien fotografíe el QR pero no el código** tiene un paquete cifrado. Para probar códigos tendría que ejecutar 600 000 iteraciones por intento: con 50 bits el trabajo es del orden de 10¹⁵ intentos × 600 000 iteraciones, inviable en la práctica. Si fotografía **el QR y el código a la vez**, sí puede descifrar. Por eso el código se muestra aparte y la pantalla se debe proteger como cualquier secreto.
- **Un solo uso y caducidad:** el teléfono rechaza paquetes caducados (TTL de 120 s, con 60 s de tolerancia por diferencia de reloj) y recuerda los identificadores usados, por lo que un mismo QR no se importa dos veces ni tras 5 códigos erróneos. La extensión no puede «revocar» un QR que ya se escaneó; solo lo retira de la pantalla.
- No hay «autenticación mutua» de red, porque no hay red que suplantar. La protección frente a un QR falso es el código: solo un paquete cifrado con el código mostrado en tu pantalla se descifra, y siempre se pide confirmación antes de importar.

### 4.4 Ruta B (opcional, solo si el PC tiene cámara)

El teléfono muestra un QR con una clave pública **ECDH P-256 efímera** (el par se crea en el Android Keystore y se destruye al terminar); la extensión lo lee con la cámara del PC, genera su par efímero, deriva la clave con ECDH + HKDF y muestra el QR cifrado. No hay código que teclear ni fuerza bruta posible. Requiere permiso de cámara en la extensión; se plantea como mejora posterior.

## 5. Experiencia

- **PC:** «Exportar sesión mediante QR» → aviso de qué se exporta → «Generar QR». Aparecen el QR (o la secuencia animada con numeración), el código, una cuenta atrás de 2 min y «Cancelar».
- **Teléfono:** «Importar sesión mediante QR» → lector con marco y contador «2 de 5» → «Escribe el código del PC» → vista previa de la cuenta con «Confirmar y guardar» → «Sesión importada correctamente».
- La confirmación y el aviso de reemplazo son los que ya existen en `ConnectScreen`. **Una sesión nueva nunca sustituye a la actual sin confirmación**, y si algo falla la anterior sigue intacta.
- La importación manual por archivo se conserva sin cambios.

## 6. Implementación prevista

| Pieza | Trabajo |
|---|---|
| Extensión 1.1.0 | Botón, cifrado con WebCrypto, **generador de QR propio** (no hay npm ni librerías externas; se verifica contra el generador de referencia de Python), secuencia animada, cuenta atrás, borrado. Se mantienen las vías actuales hasta verificar. |
| Android | Lector (CameraX + ZXing *core*, ambas Apache-2.0, sin servicios de Google Play), ensamblador de fragmentos, descifrado, límite de intentos, registro de QR usados, pantalla de confirmación. Reutiliza `SessionFileValidator` y `SessionManager.save` (Android Keystore). |
| Pruebas | Vectores cruzados Python ↔ JavaScript ↔ Kotlin; QR válido, caducado, repetido, incorrecto, modificado, fragmento faltante, código erróneo, sesión inválida, conservación de la sesión previa; ausencia de secretos en logs. Decodificación real de imágenes QR con ZXing. Prueba física PC ↔ teléfono con el teléfono en modo avión. |

## 7. Qué demuestra y qué no esta prueba

Demuestra (ejecutado): el tamaño real cabe; el troceado, el reensamblado desordenado, la detección de repetidos, faltantes, modificados y ajenos, el rechazo de código erróneo y de paquetes manipulados o caducados, y el descifrado correcto.

**No demuestra todavía:** que la cámara de un teléfono real lea esos QR en una pantalla real, ni la implementación en JavaScript y Kotlin. Eso se verifica en la implementación, con la prueba física.

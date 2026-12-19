# Fluidez del PIN y del desbloqueo (AGREGADO 7)

Mediciones en el dispositivo de prueba (compilación debug, etiqueta `OFTrace`, solo tiempos).
Bóveda con 138 medios. «Antes» = 2 ejecuciones, «Después» = 3 ejecuciones + 1 rápida.

| Tramo | Antes | Después |
|---|---|---|
| Toque → círculo dibujado (dígitos 1–5) | 25–42 ms | 21–36 ms |
| Sexto dígito → empieza la verificación | 167–173 ms (espera artificial de 160 ms) | 2–5 ms |
| Verificación del PIN (PBKDF2, 600.000) | 4,3–4,9 s | 2,7–2,8 s |
| Claves + índice de la bóveda | 112–132 ms | 102–128 ms |
| Pausa del check «Acceso concedido» | 420 ms | 250 ms |
| Transición a la pantalla principal | ≈ 390 ms | ≈ 410 ms (incluye 220 ms de fundido y composición) |
| **Sexto dígito → pantalla principal** | **5,4–6,0 s** | **3,5–3,6 s** |

## Qué provocaba la demora
La mayor parte (≈ 80 %) era la verificación: PBKDF2 con 600.000 iteraciones usando la implementación Java del
proveedor por defecto de Android. Ahora se calcula **la misma función** con el HMAC-SHA256 nativo del sistema.
Mismas iteraciones, mismos bytes, mismo hash guardado (se comprobó con el vector RFC 7914 y contra el proveedor
estándar a 600.000 iteraciones). No se tocó AES-256-GCM, el Keystore ni el número de iteraciones.
El resto eran 160 ms de espera artificial, 420 ms de pausa y un fundido largo.

## Teclado
- Cada tecla actúa al tocar (antes, al soltar) con escala rápida.
- El PIN está en un estado aislado: solo se redibujan los círculos y la tecla de borrar.
- Tras el sexto dígito se ignoran nuevas pulsaciones (una sola verificación).
- La transición de verificación aparece de inmediato; el error aparece en cuanto termina la verificación real.

## Pruebas
Pulsaciones rápidas (8 toques seguidos: una sola verificación), PIN correcto ×4, PIN incorrecto ×2 (teclado vuelve a
funcionar y el siguiente PIN correcto entra), desbloqueos consecutivos, 138 medios intactos. Unitarias: 122/122.
No probado: bóveda vacía y error real de descifrado en el teléfono (ver AGREGADO 5).

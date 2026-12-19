# Desbloqueo con etapas reales (AGREGADO 5)

## Qué hace el desbloqueo
1. **Verificando acceso…** — comprueba el PIN con PBKDF2-HMAC-SHA256 (600.000 iteraciones). Es el coste dominante.
2. **Desencriptando tus archivos…** — prepara la bóveda en 3 pasos contados:
   recupera la clave de nombres (Keystore), prueba la cadena de claves envolviendo y desenvolviendo un valor
   aleatorio en memoria, y abre el índice. No recorre ni descifra medios, así que su coste no depende del número de archivos.
3. **¡Acceso concedido!** — confirmación de 420 ms y paso a la app.

La capa solo aparece si el proceso tarda más de 120 ms. Si falla la preparación, muestra un mensaje genérico
y no borra ni modifica nada.

## Medidas en el dispositivo de prueba (PIN correcto, bóveda con 138 medios)
| Operación | Medida |
|---|---|
| Verificación del PIN (PBKDF2, 600.000) | 3,3 s (base, código anterior) · 4,2 / 4,6 / 4,2 / 4,0 s (nuevo, 4 ejecuciones) |
| Preparación (claves + índice) | 107–133 ms |

La verificación varía entre ejecuciones (3,3–5,1 s) según el estado del teléfono. No se ha encontrado
ningún bloqueo: el tiempo restante es el coste deliberado de PBKDF2. Bajar las iteraciones acortaría la espera,
pero debilitaría la protección del PIN; no se ha cambiado sin autorización.

## Concurrencia
`UnlockController` usa un `Mutex`: una segunda petición mientras hay un desbloqueo en curso se ignora.

## Pruebas
- Unitarias (`UnlockControllerTest`, 8): flujo correcto, PIN incorrecto, bloqueo, error de preparación
  (nunca concede acceso), segunda petición concurrente, cancelación, tiempos y progreso acotado.
- En el teléfono (app real): PIN correcto (4 veces), PIN incorrecto (2 veces; la capa aparece durante la
  verificación y luego vuelve el teclado con «Contraseña incorrecta»), 138 medios sin cambios antes y después.
- Pendientes (requieren aprobar una instalación en el teléfono o vaciar datos): bóveda vacía y error real de
  descifrado. Están escritas en `src/androidTest/.../UnlockPathsTest.kt`, que se ejecuta en el paquete aislado
  `.unlockcheck` con `./gradlew connectedUnlockCheckAndroidTest`.

# Asistente de bienvenida (primera ejecución)

Se muestra antes de la pantalla de bloqueo, **solo en una instalación nueva** (sin sesión ni PIN de la app y sin la marca `onboarding_done`). Quien actualiza desde una versión anterior (ya tiene sesión o PIN) entra directo y el asistente nunca aparece. Al pulsar «Entrar a la aplicación» se guarda `onboarding_done = true` y no vuelve a salir.

Pasos: 1 Bienvenida · 2 Crear PIN de 6 dígitos de la app (obligatorio; reutiliza `PinFlowDialog`) · 3 Conectar cuenta (opcional; reutiliza `ConnectScreen`/`SessionFileImporter`, formato `ofbackup-auth` v1, valores ocultos, guardado cifrado con Keystore y verificación real contra OnlyFans; enlace de ayuda al repositorio oficial de la extensión) · 4 Resumen y «Entrar a la aplicación».

No toca descargas, galería ni cifrado existentes; no muestra ni registra secretos.

## Pruebas
- JVM: `OnboardingPolicyTest` (5 casos: instalación nueva, no repite, sesión o PIN existentes lo omiten). Suite total 100/100.
- dispositivo de prueba (datos de la app borrados con permiso del usuario): pasos 1–4 recorridos; importación del archivo con el selector de Android, vista previa sin valores, «SESIÓN VÁLIDA: OnlyFans confirmó la autenticación»; resumen «PIN activo / Conectada y verificada»; tras «Entrar» y reinicio aparece la pantalla de bloqueo, no el asistente.
- Bug encontrado y corregido durante la prueba: scroll anidado en el paso 3 (cierre de la app).

## Límites
- Si se cierra la app tras crear el PIN y antes de terminar, el asistente no se repite (ya hay PIN): la sesión se importa luego en Ajustes.
- «Cambiar PIN», recuperación del PIN de la app y biometría no están en el asistente.

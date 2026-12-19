# Bloqueo privado y detección de intrusos

## Pantalla de bloqueo
Al abrir la app (con la protección por PIN activa) solo se ve: fondo oscuro, un candado, «Contenido protegido»
y «Desliza hacia arriba» con una flecha animada. Sin nombre, logo ni información de la app.
Al deslizar hacia arriba la cortina se levanta y aparece el teclado numérico con seis círculos y borrar.
PIN incorrecto → únicamente «Contraseña incorrecta» (también durante un bloqueo temporal por exceso de fallos).
El contenido (rutas, galería, historial) solo existe en la composición **después** de desbloquear.

## Ajustes → SEGURIDAD
- **Protección de la app**: activar/desactivar PIN (6 dígitos), cambiar PIN, biometría opcional, bloqueo automático.
- **Detección de intrusos**: activar, límite de 1/2/3 fallos seguidos, foto opcional, historial.
- **Galería privada**: PIN propio de la galería (sin cambios).

## Qué se registra
Cada PIN incorrecto de la pantalla de bloqueo de la app se anota con fecha y hora en un incidente.
Los fallos seguidos se agrupan en un único incidente. Al llegar al límite elegido el incidente pasa a
«Pendiente», se reinicia la racha y (si está activada) se intenta la foto. Un PIN correcto reinicia la racha.
Si hay incidentes pendientes, tras desbloquear aparece «Intento de acceso detectado» con
VER DETALLES / DESCARTAR / ELIMINAR REGISTRO. Nunca antes de validar el PIN.

## Cámara (opcional, desactivada por defecto)
- Solo si el usuario activa «Foto del intento» y concede el permiso CAMERA en el diálogo del sistema.
- Cámara frontal, con la app en primer plano y con el indicador de cámara de Android; nunca oculta.
- Sin permiso, sin cámara o con error: el intento se registra igualmente («Sin foto» / «Foto no habilitada»).
- La foto no se envía a ningún sitio (la app no la sube ni la comparte).

## Almacenamiento
Registros en `files/security/incidents.ofm` y fotos en `files/security/p/*.ofm`, formato `.ofm`
(AES-256-GCM con clave por archivo envuelta por el Keystore). Atómico (tmp + rename); un registro
manipulado se descarta. Borrar un incidente sobrescribe y borra su foto; sin incidentes el archivo desaparece.
Sin datos sensibles en logs. Excluido de las copias de seguridad.

## Pruebas realizadas
Unitarias JVM (`IntrusionManagerTest`, 13 tests, total suite 95/95): límite 1, 2 y 3, fecha/hora, racha, correcto reinicia,
detección apagada, sin permiso de cámara, foto cifrada (sin marcador en claro, descifra al original),
log cifrado y persistente, borrado individual/total, descartar, log manipulado.

En el dispositivo de prueba (Android 13), verificado a mano:
1 PIN correcto desbloquea; 2 PIN incorrecto → solo «Contraseña incorrecta»; 3 límite 1 → aviso tras desbloquear;
4 límite 2 y 3: 1–2 fallos sin aviso, al llegar al límite aviso con el nº correcto; 5 fecha/hora en aviso e historial;
6 aviso solo tras el PIN correcto; 7 borrado individual y total (el archivo de fotos queda vacío);
8 sin permiso (denegado en el diálogo del sistema → opción sigue apagada) y con permiso (foto cifrada `OFM1`, sin cabecera JPEG, se ve en el aviso);
9 los registros sobreviven a cerrar la app/reinstalar encima; 10 con la app bloqueada solo existen la cortina y el teclado.

## Límites honestos
- Solo cuentan los fallos del PIN de la **app**; los fallos del PIN de la galería no generan incidentes.
- La base Room (metadatos de descargas) sigue sin cifrar.
- FLAG_SECURE solo en builds release (el debug lo omite).
- La foto depende del comportamiento de la cámara del dispositivo; puede salir oscura o fallar.
- No probado: «Cambiar PIN» ni biometría de la app en este ciclo; sin compartir a otra app.
- Con ≥5 fallos seguidos entra el retardo exponencial del PIN (existente) y la pantalla sigue mostrando solo «Contraseña incorrecta».

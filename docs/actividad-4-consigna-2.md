# Actividad 4 · Consigna 2

Validación del 3 de diciembre de 2026 con la variante `debug`, Firebase Emulator Suite y dos dispositivos Android independientes, `RecordatoriosA4_A` y `RecordatoriosA4_B`. Se utilizaron cuentas y datos de prueba.

| Escenario | Room | Firestore y resultado visible |
| --- | --- | --- |
| Creación con red | El dispositivo A guardó un recordatorio y confirmó la operación pendiente. | Firestore mostró un documento con el título «Revisar agenda semanal». |
| Edición sin conexión | A entró en modo avión, guardó el título nuevo y conservó una operación `ACTUALIZAR`. Tras un intento de envío sin red, quedó en `RESULTADO_INCIERTO`, a la espera de verificar el envío. | A mostró el título editado y avisó que conservó los datos locales. Mientras A seguía sin red, B consultó Firestore con la misma cuenta y comprobó que aún estaba el título original. [Captura del modo avión](evidencias/consigna-2/02-edicion-sin-red.png) |
| Reconexión y reintento | A confirmó automáticamente una edición al recuperar la conexión, con la aplicación abierta y sin otra pulsación de **Sincronizar**. Quedaron cero operaciones pendientes. | Firestore conservó un solo documento, con el mismo ID y el título editado. Al reenviar intencionalmente la misma operación devolvió el comprobante existente y mantuvo la marca de actualización. [Captura de la reconexión](evidencias/consigna-2/03-reconexion.png) |
| Aislamiento de cuentas | En el mismo dispositivo A, se cerró la sesión y se ingresó con una segunda cuenta. La base y el listado de esa cuenta estaban vacíos. | Con la segunda cuenta, Firestore rechazó una lectura directa y un intento de edición del documento de la primera con `PERMISSION_DENIED`. [Captura de la segunda cuenta](evidencias/consigna-2/04-cuenta-aislada.png) |
| Recuperación en otro dispositivo | B partió con Room vacío e importó un recordatorio con la cuenta original. | La interfaz mostró el título editado. Room y Firestore coincidieron en el ID del documento y B terminó con cero operaciones pendientes. [Captura del segundo dispositivo](evidencias/consigna-2/05-segundo-dispositivo.png) |

El [registro instrumentado](evidencias/consigna-2/registro.txt) permite cotejar el ID del documento entre las etapas y verificar las denegaciones de Firestore.

## Cómo repetir la prueba

1. Inicia Auth y Firestore con el [entorno local de la consigna 1](actividad-4-consigna-1.md) e instala la aplicación `debug` y su APK de pruebas en dos emuladores dedicados. Deja habilitados Wi-Fi y datos en el dispositivo que se desconectará.
2. Prepara el recordatorio «Revisar agenda semanal» en A para una cuenta de prueba nueva. La prueba `FlujoFirebaseRoomTest` permite hacerlo con el rol `guardar`. Si usas las pruebas automatizadas de la consigna 2, la cuenta inicial debe usar el patrón `consigna2-<caso>@example.test`.
3. Ejecuta `SincronizacionFirebaseConsigna2Test` con la fase `editar` en A. Pasa `caso` con letras minúsculas y números y `clave` con la contraseña de prueba. Para observar Firestore durante la desconexión, añade `esperarObservador=si`, ejecuta la fase `observar` en B con los mismos datos y crea desde ADB el archivo `files/observado-<caso>` dentro del espacio de la app en A con `run-as cl.actividad.recordatorios.a4.debug`. La fase de edición restablece la conexión al salir.
4. Cuando A termine, ejecuta la fase `recuperar` en B con el mismo caso. La opción `capturas=si` registra las pantallas en el almacenamiento privado de la app debug.

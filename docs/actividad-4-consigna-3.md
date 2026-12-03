# Actividad 4 · Consigna 3

Validación del 3 de diciembre de 2026 con el APK `debug`, dos cuentas sintéticas y Firebase Auth y Firestore de Firebase Emulator Suite.

| Escenario | Resultado observado |
| --- | --- |
| Registro | La interfaz creó la primera cuenta y abrió una sesión con su UID. Esa cuenta guardó y sincronizó un recordatorio privado. |
| Inicio de sesión y error | La contraseña incorrecta produjo un mensaje de acceso y dejó la sesión vacía. Con la contraseña correcta se recuperaron el mismo UID y el recordatorio propio. [Credenciales rechazadas](evidencias/consigna-3/04-credenciales-incorrectas.png) |
| Cierre y cambio de cuenta | **Cerrar sesión** volvió al acceso. La base privada de la primera cuenta se conservó para su titular. La segunda cuenta abrió una base vacía y Firestore denegó una lectura directa de la primera cuenta. [Cierre](evidencias/consigna-3/02-cierre.png) · [Segunda cuenta](evidencias/consigna-3/03-aislamiento.png) |
| Reapertura con y sin red | Después de detener el proceso Android, la app recuperó la sesión y el recordatorio sin pedir credenciales de nuevo. La prueba también pasó con Wi-Fi y datos apagados, usando Room para la misma sesión persistida. [Sesión recuperada](evidencias/consigna-3/05-reapertura.png) |
| Invalidez de sesión | Se deshabilitó la cuenta sintética en Auth Emulator. Al reabrir con red, la comprobación invalidó la sesión local y volvió al acceso sin revelar el recordatorio. Un nuevo inicio con las credenciales de esa cuenta fue rechazado. [Sesión inválida](evidencias/consigna-3/06-sesion-invalida.png) |
| Protección local | La prueba confirmó el respaldo Android deshabilitado, las exclusiones de bases, archivos y preferencias en la transferencia y la ausencia de la contraseña de prueba en las preferencias inspeccionadas. |

El [registro instrumentado](evidencias/consigna-3/registro.txt) permite comprobar el UID del registro, el acceso y ambas reaperturas.

También pasaron las 27 pruebas unitarias y 14 instrumentadas de regresión. Se repitió en dos AVD el escenario de la consigna 2 y se confirmó que la edición pendiente seguía sincronizándose al reconectar, con un solo documento en Firestore.

## Autenticación, autorización y protección local

Firebase Auth establece y restaura la identidad. Al ingresar al área de recordatorios, volver a la app o recuperar la red, la aplicación comprueba la sesión con el proveedor. Mientras la comprueba por primera vez, muestra el progreso. Una pérdida de red permite consultar la base privada del UID de la sesión persistida. Cuando el proveedor confirma que la sesión dejó de ser válida, la aplicación cierra el acceso a los datos, limpia la navegación y solicita un nuevo inicio de sesión. La invalidez remota se detecta al poder consultar al proveedor. [Sesiones de Firebase Auth](https://firebase.google.com/docs/auth/admin/manage-sessions)

Firestore autoriza las operaciones según el UID autenticado. Room separa cada cuenta en una base privada de la aplicación. La contraseña permanece en memoria durante el acceso y Firebase SDK administra sus propios tokens. Los datos de la app se excluyen de las copias y transferencias de Android. En Android 13 o superior se desactiva la vista previa de los recordatorios en aplicaciones recientes. [Copias de seguridad en Android](https://developer.android.com/identity/data/autobackup)

## Cómo repetir la prueba

Inicia los emuladores de la [consigna 1](actividad-4-consigna-1.md) e instala los APK `debug` y `androidTest` en un AVD de pruebas. La prueba `AutenticacionFirebaseConsigna3Test` recibe `faseConsigna3`, `caso` y `clave`. Usa un identificador de caso nuevo y una contraseña sintética.

1. Ejecuta `ciclo` para crear ambas cuentas, probar el acceso y capturar en el registro el UID de la primera cuenta.
2. Detén el proceso de la app y ejecuta `reabrir` pasando también `uid`. Repite con `sinred` después de apagar Wi-Fi y datos. Restablece la conexión al finalizar.
3. Deshabilita en Auth Emulator solo la cuenta sintética `consigna3-<caso>@example.test`. Detén el proceso y ejecuta `invalidar` con el mismo `uid`.
4. Pasa `capturas=si` para guardar las pantallas en el almacenamiento privado del APK de pruebas.

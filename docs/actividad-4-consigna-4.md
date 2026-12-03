# Actividad 4 · Consigna 4

La versión candidata de **RecordatoriosApp** usa la variante `release`, el paquete `cl.actividad.recordatorios.a4`, el `versionName` **4.0.0** y el `versionCode` **2**. La variante `debug` tiene su propio paquete y conserva Firebase Emulator Suite. Los controles para simular estados de pantalla están disponibles en `debug`.

## Firebase de release

- Proyecto `recordatorios-a4-ddm`, en el plan Spark de la cuenta propietaria.
- Aplicación Android **RecordatoriosApp Release** registrada con el paquete de release y las huellas públicas SHA-1 y SHA-256 de su certificado.
- Firebase Auth con correo y contraseña y base estándar de Cloud Firestore en Santiago (`southamerica-west1`).
- Reglas de acceso por UID compiladas y publicadas desde `firestore.rules`, mediante `firebase.release.json`.

## Firma y reproducción

El certificado de firma identifica a **Daniel Donoso Mura** y a **RecordatoriosApp**. El almacén PKCS#12 se conserva en la carpeta privada `%LOCALAPPDATA%\RecordatoriosApp\Actividad4\FirmaRelease` del usuario propietario. Windows protege la contraseña mediante DPAPI bajo esa misma cuenta.

Para recompilar desde la revisión de código indicada en la evidencia, coloca el `google-services.json` de la app Android de release en `app/src/release/`. La compilación exige que el archivo corresponda al paquete de release y que estén disponibles `RECORDATORIOS_RELEASE_KEYSTORE` y `RECORDATORIOS_RELEASE_PASSWORD`. Proporciona ambos valores a nivel de proceso y ejecuta `gradlew.bat :app:assembleRelease :app:bundleRelease --no-configuration-cache --no-daemon`. Los datos de firma y la configuración local de Firebase quedan fuera del repositorio. Si necesitas trasladar la llave, su contraseña debe exportarse de forma segura desde la cuenta de Windows que la protege. [Firma de aplicaciones Android](https://developer.android.com/studio/publish/app-signing)

## Artefactos generados el 3 de diciembre de 2026

Ambos archivos se compilaron desde la revisión de código indicada abajo. `apksigner` verificó el APK y `jarsigner` verificó el AAB. El certificado extraído del bloque de firma del AAB coincide con el del APK. Se desactivó la optimización parcial heredada al comprobar que causaba un fallo de inicio en el primer candidato.

- Revisión de código: `76010c458f9261498a8a9c8909089cb7197be330`
- APK `RecordatoriosApp_4.0.0-release.apk`, SHA-256 `E61D655EAAB4CE4F398E782A536D047BDF79325F1DB65433208486BF93768EA2`.
- AAB `RecordatoriosApp_4.0.0-release.aab`, SHA-256 `34B8C7A67CDDE47F06850750D4BDC863926857099D1330BD065524CEAA19E93D`.
- Certificado de firma, SHA-256 `3164E9AA9C936D52F3E37C8FBE9401ED8B72F5E063216DE70534F88CD11E9EC7`.

## Pruebas del APK firmado

Se instaló el mismo APK en `RecordatoriosA4_A` y `RecordatoriosA4_B`. Ambos dispositivos confirmaron el paquete, la versión, la ausencia del indicador de depuración y la coincidencia SHA-256 del APK instalado con el archivo de entrega.

| Dispositivo | Resultado |
| --- | --- |
| A | Se registró una cuenta de prueba en Firebase Auth. El recordatorio guardado en Room se sincronizó con la base real de Cloud Firestore y la aplicación informó una creación confirmada. [Captura de envío](evidencias/consigna-4/01-apk-release-sincronizado.png) |
| B | Con la misma cuenta y una base Room vacía, la aplicación importó un recordatorio desde Cloud Firestore. Se comprobó la persistencia después de reiniciar el proceso y el retorno a la pantalla de acceso al cerrar sesión. [Captura de recuperación](evidencias/consigna-4/02-apk-release-recuperado.png) |

El [registro de la prueba](evidencias/consigna-4/registro.txt) corresponde al APK identificado por el hash de esta entrega.

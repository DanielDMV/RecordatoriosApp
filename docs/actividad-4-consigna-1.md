# Actividad 4 · Consigna 1

Room conserva los recordatorios y sus operaciones pendientes en una base separada por el UID de la sesión. La interfaz observa Room a través del repositorio y los ViewModels. Firebase Auth establece la identidad y Cloud Firestore permite intercambiar recordatorios entre dispositivos.

```mermaid
flowchart LR
    Compose["Pantallas Compose"] <-->|"Acciones y estado"| VM["ViewModels"]
    VM <--> Repo["Repositorio de recordatorios"]
    Repo <--> Room["Room y operaciones pendientes por UID"]
    Repo <--> Sync["Sincronización e importación"]
    Sync <--> Fuente["Adaptador de Firestore"]
    Fuente <--> Firestore["Cloud Firestore"]
    Auth["Firebase Auth"] -->|"UID"| Repo
```

Al guardar, Room escribe el recordatorio y su operación en una transacción y actualiza la lista local. Al seleccionar **Sincronizar**, el repositorio procesa la cola y consulta el servidor. El UUID de creación identifica el documento en Firestore y queda registrado en Room cuando se confirma el envío. Una transacción de Firestore registra la operación y el documento juntos. Si se repite el envío, el comprobante existente permite confirmar el resultado sin repetir la escritura.

El segundo dispositivo lee la colección de la misma cuenta, convierte los documentos a entidades de Room y actualiza su lista local. Una importación conserva las ediciones locales pendientes. La interfaz muestra el progreso, el resultado o un mensaje de error. Las pantallas no reciben objetos de Firebase.

## Prueba local

1. Desde la raíz del proyecto, inicia la suite con `npx --yes firebase-tools@15.1.0 emulators:start --only auth,firestore --project demo-recordatorios-a4`.
2. Instala `debug` en dos emuladores Android. Ambos usan `10.0.2.2` para llegar a Firebase en el equipo anfitrión.
3. Crea una cuenta de prueba en el primero. Guarda un recordatorio, comprueba que aparece en la lista y pulsa **Sincronizar**.
4. Inicia sesión con la misma cuenta en el segundo. Comprueba que su lista está vacía, pulsa **Sincronizar** y abre el recordatorio recuperado.

La prueba instrumentada `FlujoFirebaseRoomTest` reproduce esos pasos en dos dispositivos. Ejecuta `guardar` en el primero y luego `recuperar` en el segundo. Usa el mismo correo de prueba, contraseña y título en ambos. La prueba comprueba el estado de la cola y que el ID del documento en Firestore coincide con el guardado en Room.

## Validación realizada

| Dispositivo | Resultado observado |
| --- | --- |
| `RecordatoriosA4_A` | Compose guardó el recordatorio en Room. La operación quedó pendiente mientras Firestore seguía vacío. Al sincronizar, Firestore recibió un documento y Room confirmó el envío. |
| `RecordatoriosA4_B` | Room estaba vacío tras ingresar con la misma cuenta. Al sincronizar, la app importó un registro y lo mostró en Compose. |

La prueba confirmó que ambos dispositivos tenían el mismo ID remoto en Room y que este coincidía con el documento de Firestore. Ambas bases terminaron sin envíos pendientes.

La variante local usa el identificador Android `cl.actividad.recordatorios.a4.debug`. Auth y Firestore se conectan al proyecto de demostración de la máquina local con configuración propia de `debug`. Las reglas aíslan las rutas de cada UID, y la configuración de `release` aún requiere un proyecto Firebase real.

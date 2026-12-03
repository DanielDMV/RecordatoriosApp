package cl.actividad.recordatorios.data.remote

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

internal class FirestoreRecordatoriosDataSource(
    private val firestore: FirebaseFirestore,
    private val uid: String,
    private val uidActual: () -> String?
) : FuenteRemotaRecordatorios {
    override val incluyeDetalles = true

    private val usuario = firestore.collection("users").document(uid)
    private val recordatorios = usuario.collection("reminders")
    private val operaciones = usuario.collection("operations")

    override suspend fun consultar(): ResultadoRemoto<List<RecordatorioDto>> =
        ejecutar {
            ResultadoRemoto.Exito(
                recordatorios.get(Source.SERVER).await().documents.map { it.aDto(it.id) }
            )
        }

    override suspend fun crear(
        operationId: String,
        request: CrearRecordatorioRequest
    ): ResultadoRemoto<RecordatorioDto> = guardar(operationId, operationId, request)

    override suspend fun actualizar(
        remoteId: String,
        operationId: String,
        request: CrearRecordatorioRequest
    ): ResultadoRemoto<RecordatorioDto> = guardar(remoteId, operationId, request)

    override suspend fun consultarOperacion(operationId: String): ResultadoRemoto<RecordatorioDto> =
        ejecutar {
            val recibo = operaciones.document(operationId).get(Source.SERVER).await()
            if (recibo.exists()) {
                ResultadoRemoto.Exito(recibo.aDto(requireNotNull(recibo.getString("reminderId"))))
            } else {
                ResultadoRemoto.ErrorHttp(404)
            }
        }

    private suspend fun guardar(
        id: String,
        operationId: String,
        request: CrearRecordatorioRequest
    ): ResultadoRemoto<RecordatorioDto> = ejecutar {
        val documento = recordatorios.document(id)
        val reciboRef = operaciones.document(operationId)
        val datos = request.aCampos()
        val guardado = firestore.runTransaction { transaccion ->
            val recibo = transaccion.get(reciboRef)
            if (recibo.exists()) {
                recibo.aDto(requireNotNull(recibo.getString("reminderId")))
            } else {
                transaccion.set(documento, datos + ("actualizadoEn" to FieldValue.serverTimestamp()))
                transaccion.set(reciboRef, datos + ("reminderId" to id))
                request.aDto(id)
            }
        }.await()
        ResultadoRemoto.Exito(guardado)
    }

    private suspend fun <T> ejecutar(
        accion: suspend () -> ResultadoRemoto<T>
    ): ResultadoRemoto<T> {
        if (uidActual() != uid) return ResultadoRemoto.ErrorHttp(401)
        return try {
            val resultado = withTimeoutOrNull(12_000L) { accion() } ?: ResultadoRemoto.Timeout
            if (uidActual() == uid) resultado else ResultadoRemoto.ErrorHttp(401)
        } catch (e: FirebaseFirestoreException) {
            when (e.code) {
                FirebaseFirestoreException.Code.UNAUTHENTICATED -> ResultadoRemoto.ErrorHttp(401)
                FirebaseFirestoreException.Code.PERMISSION_DENIED -> ResultadoRemoto.ErrorHttp(403)
                FirebaseFirestoreException.Code.NOT_FOUND -> ResultadoRemoto.ErrorHttp(404)
                FirebaseFirestoreException.Code.DEADLINE_EXCEEDED -> ResultadoRemoto.Timeout
                FirebaseFirestoreException.Code.UNAVAILABLE -> ResultadoRemoto.SinConexion
                else -> ResultadoRemoto.ErrorHttp(503)
            }
        } catch (_: IllegalArgumentException) {
            ResultadoRemoto.ErrorHttp(502)
        }
    }
}

private fun CrearRecordatorioRequest.aCampos(): Map<String, Any?> = mapOf(
    "titulo" to titulo,
    "descripcion" to descripcion,
    "categoria" to categoria,
    "prioridad" to prioridad,
    "estado" to estado,
    "categoriaId" to categoriaId,
    "fechaAviso" to fechaAviso,
    "ubicacion" to ubicacion,
    "fechaCreacion" to fechaCreacion
)

private fun CrearRecordatorioRequest.aDto(id: String) = RecordatorioDto(
    id, titulo, descripcion, categoria, prioridad, estado,
    categoriaId, fechaAviso, ubicacion, fechaCreacion
)

private fun DocumentSnapshot.aDto(id: String) = RecordatorioDto(
    id = id,
    titulo = requireNotNull(getString("titulo")),
    descripcion = getString("descripcion"),
    categoria = requireNotNull(getString("categoria")),
    prioridad = requireNotNull(getString("prioridad")),
    estado = requireNotNull(getString("estado")),
    categoriaId = getLong("categoriaId")?.toInt(),
    fechaAviso = getString("fechaAviso"),
    ubicacion = getString("ubicacion"),
    fechaCreacion = getLong("fechaCreacion")
)

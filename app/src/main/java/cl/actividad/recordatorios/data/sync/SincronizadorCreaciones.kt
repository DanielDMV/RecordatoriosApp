package cl.actividad.recordatorios.data.sync

import androidx.room.withTransaction
import cl.actividad.recordatorios.data.local.OperacionPendienteEntity
import cl.actividad.recordatorios.data.local.RecordatorioEntity
import cl.actividad.recordatorios.data.local.RecordatoriosDatabase
import cl.actividad.recordatorios.data.remote.CrearRecordatorioRequest
import cl.actividad.recordatorios.data.remote.RecordatorioDto
import cl.actividad.recordatorios.data.remote.FuenteRemotaRecordatorios
import cl.actividad.recordatorios.data.remote.ResultadoRemoto
import cl.actividad.recordatorios.data.remote.mensajeServicio
import com.google.gson.GsonBuilder
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class ResultadoEnvios(
    val creaciones: Int,
    val ediciones: Int,
    val error: String?
)

class SincronizadorCreaciones(
    private val database: RecordatoriosDatabase,
    private val remoto: FuenteRemotaRecordatorios
) {

    private val operaciones = database.operacionPendienteDao()
    private val recordatorios = database.recordatorioDao()
    private val importador = ImportadorRecordatoriosRemotos(database, remoto)
    private val gson = GsonBuilder().serializeNulls().create()
    private val ejecucion = Mutex()

    suspend fun sincronizar(): Int = enviarPendientes().creaciones

    suspend fun tieneEnviosPendientes(): Boolean =
        operaciones.obtenerPendientes().any { it.esEnvio() }

    suspend fun enviarPendientes(): ResultadoEnvios = ejecucion.withLock {
        operaciones.recuperarOperacionesVencidas(System.currentTimeMillis())
        val idsPendientes = operaciones.obtenerPendientes()
            .filter { it.esEnvio() }
            .map { it.recordatorioId }
            .distinct()
        var creaciones = 0
        var ediciones = 0
        var error: String? = null

        for (id in idsPendientes) {
            while (true) {
                val pendientes = operaciones.obtenerPorRecordatorio(id).filter { it.esEnvio() }
                val operacion = pendientes.firstOrNull { it.tipo == "CREAR" }
                    ?: pendientes.firstOrNull()
                    ?: break
                val fallo = enviar(operacion)
                if (fallo != null) {
                    if (error == null || fallo == ERROR_TIMEOUT) error = fallo
                    break
                }
                if (operaciones.obtenerPorOperacion(operacion.operationId) != null) break
                if (operacion.tipo == "CREAR") creaciones++ else ediciones++
            }
        }
        ResultadoEnvios(creaciones, ediciones, error)
    }

    private suspend fun enviar(operacion: OperacionPendienteEntity): String? {
        val local = recordatorios.obtenerPorId(operacion.recordatorioId) ?: return null
        val esCreacion = operacion.tipo == "CREAR"
        val remoteId = local.remoteId
        if (!esCreacion && remoteId == null) return "La edición requiere un identificador remoto"

        val recibo = if (operacion.estadoEnvio == "RESULTADO_INCIERTO") {
            when (val resultado = remoto.consultarOperacion(operacion.operationId)) {
                is ResultadoRemoto.Exito -> resultado.datos
                is ResultadoRemoto.ErrorHttp ->
                    if (resultado.codigo == 404) null else return resultado.mensaje()
                else -> return resultado.mensaje()
            }.also {
                if (operaciones.volverAPendiente(operacion.operationId) != 1) return null
            }
        } else {
            null
        }

        val token = UUID.randomUUID().toString()
        val ahora = System.currentTimeMillis()
        val adquirida = operaciones.adquirirOperacion(
            operacion.operationId, ahora, ahora + 60_000L, token
        )
        if (adquirida != 1) return null

        var motivo = "Envío interrumpido; se comprobará el resultado antes de reintentar"
        var confirmada = false
        try {
            val payload = operacion.payloadJson?.let {
                gson.fromJson(it, CrearRecordatorioRequest::class.java)
            } ?: recibo?.solicitud() ?: local.solicitud()

            val respuesta = if (recibo != null) {
                recibo
            } else {
                val registrado = operaciones.guardarEnvio(
                    operacion.operationId, token, System.currentTimeMillis(), gson.toJson(payload)
                )
                if (registrado != 1) return motivo

                val resultado = if (esCreacion) {
                    remoto.crear(operacion.operationId, payload)
                } else {
                    remoto.actualizar(checkNotNull(remoteId), operacion.operationId, payload)
                }
                if (resultado !is ResultadoRemoto.Exito) {
                    motivo = resultado.mensaje()
                    return motivo
                }
                resultado.datos
            }

            if (respuesta.id.isBlank() || (!esCreacion && respuesta.id != remoteId) ||
                respuesta.solicitud() != payload
            ) {
                motivo = "La respuesta remota no coincide con la operación pendiente"
                return motivo
            }

            confirmada = confirmar(operacion, token, respuesta)
            if (!confirmada) {
                motivo = "La confirmación remota sigue pendiente en el dispositivo"
                return motivo
            }
            return null
        } finally {
            if (!confirmada) {
                withContext(NonCancellable) {
                    operaciones.marcarResultadoIncierto(
                        operacion.operationId, token, System.currentTimeMillis(), motivo
                    )
                }
            }
        }
    }

    private suspend fun confirmar(
        operacion: OperacionPendienteEntity,
        token: String,
        respuesta: RecordatorioDto
    ): Boolean = database.withTransaction {
        val local = recordatorios.obtenerPorId(operacion.recordatorioId)
            ?: return@withTransaction false
        if (local.remoteId != null && local.remoteId != respuesta.id) {
            return@withTransaction false
        }

        val ahora = System.currentTimeMillis()
        if (operaciones.eliminarConfirmada(operacion.operationId, token, ahora) != 1) {
            return@withTransaction false
        }

        val cambiosMasRecientes = local.solicitud() != respuesta.solicitud()
        val otrosEnvios = operaciones.obtenerPorRecordatorio(local.id).any { it.esEnvio() }
        if (cambiosMasRecientes && !otrosEnvios) {
            operaciones.insertar(
                OperacionPendienteEntity(
                    operationId = UUID.randomUUID().toString(),
                    recordatorioId = local.id,
                    tipo = "ACTUALIZAR",
                    remoteId = respuesta.id,
                    creadaEn = ahora
                )
            )
        }
        val estado = if (cambiosMasRecientes || otrosEnvios) {
            EstadoSincronizacion.PENDIENTE
        } else {
            EstadoSincronizacion.SINCRONIZADO
        }
        check(recordatorios.actualizar(
            local.copy(remoteId = respuesta.id, estadoSincronizacion = estado.name)
        ) == 1)
        true
    }

    suspend fun importarDesdeServidor(): ResultadoImportacion = ejecucion.withLock {
        importador.importar()
    }

    private fun OperacionPendienteEntity.esEnvio(): Boolean =
        tipo == "CREAR" || tipo == "ACTUALIZAR"

    private fun RecordatorioEntity.solicitud() =
        CrearRecordatorioRequest(
            titulo, descripcion, categoriaNombre, prioridad, estado,
            categoriaId.takeIf { remoto.incluyeDetalles },
            fechaAviso.takeIf { remoto.incluyeDetalles },
            ubicacion.takeIf { remoto.incluyeDetalles },
            fechaCreacion.takeIf { remoto.incluyeDetalles }
        )

    private fun RecordatorioDto.solicitud() =
        CrearRecordatorioRequest(
            titulo, descripcion, categoria, prioridad, estado,
            categoriaId, fechaAviso, ubicacion, fechaCreacion
        )

    private fun ResultadoRemoto<*>.mensaje(): String = when (this) {
        is ResultadoRemoto.ErrorHttp -> mensajeServicio()
        ResultadoRemoto.Timeout -> ERROR_TIMEOUT
        ResultadoRemoto.SinConexion -> "Sin conexión con el servidor"
        is ResultadoRemoto.Exito -> error("Se esperaba un error remoto")
    }

    private companion object {
        const val ERROR_TIMEOUT = "Tiempo de espera agotado"
    }
}

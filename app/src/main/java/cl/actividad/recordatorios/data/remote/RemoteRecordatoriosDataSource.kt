package cl.actividad.recordatorios.data.remote

import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.SocketTimeoutException
import retrofit2.Response

sealed interface ResultadoRemoto<out T> {
    data class Exito<T>(val datos: T) : ResultadoRemoto<T>

    data class ErrorHttp(val codigo: Int) :
        ResultadoRemoto<Nothing>

    data object Timeout : ResultadoRemoto<Nothing>

    data object SinConexion : ResultadoRemoto<Nothing>
}

internal fun ResultadoRemoto.ErrorHttp.mensajeServicio(): String = when (codigo) {
    401 -> "La sesión dejó de estar disponible"
    403 -> "La cuenta no tiene permiso para esta operación"
    502 -> "La respuesta remota no es válida"
    503 -> "El servicio remoto no está disponible"
    else -> "Error HTTP $codigo"
}

class RemoteRecordatoriosDataSource(
    private val api: RecordatoriosApi
) : FuenteRemotaRecordatorios {

    override suspend fun consultar():
            ResultadoRemoto<List<RecordatorioDto>> =
        procesar { api.obtenerRecordatorios() }

    override suspend fun crear(
        operationId: String,
        request: CrearRecordatorioRequest
    ): ResultadoRemoto<RecordatorioDto> {

        require(operationId.isNotBlank())

        return procesar {
            api.crearRecordatorio(operationId, request)
        }
    }

    override suspend fun actualizar(
        remoteId: String,
        operationId: String,
        request: CrearRecordatorioRequest
    ): ResultadoRemoto<RecordatorioDto> =
        procesar { api.actualizarRecordatorio(remoteId, operationId, request) }

    private suspend fun <T : Any> procesar(
        solicitud: suspend () -> Response<T>
    ): ResultadoRemoto<T> {
        return try {
            val respuesta = solicitud()

            if (!respuesta.isSuccessful) {
                ResultadoRemoto.ErrorHttp(respuesta.code())
            } else {
                val datos = respuesta.body()

                if (datos == null) {
                    ResultadoRemoto.ErrorHttp(502)
                } else {
                    ResultadoRemoto.Exito(datos)
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: SocketTimeoutException) {
            ResultadoRemoto.Timeout
        } catch (e: IOException) {
            ResultadoRemoto.SinConexion
        }
    }

    override suspend fun consultarOperacion(
        operationId: String
    ): ResultadoRemoto<RecordatorioDto> {

        require(operationId.isNotBlank())

        return procesar {
            api.consultarOperacion(operationId)
        }
    }

}

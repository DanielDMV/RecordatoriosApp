package cl.actividad.recordatorios.data.remote

interface FuenteRemotaRecordatorios {
    val incluyeDetalles: Boolean
        get() = false

    suspend fun consultar(): ResultadoRemoto<List<RecordatorioDto>>
    suspend fun crear(operationId: String, request: CrearRecordatorioRequest): ResultadoRemoto<RecordatorioDto>
    suspend fun actualizar(remoteId: String, operationId: String, request: CrearRecordatorioRequest): ResultadoRemoto<RecordatorioDto>
    suspend fun consultarOperacion(operationId: String): ResultadoRemoto<RecordatorioDto>
}

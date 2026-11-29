package cl.actividad.recordatorios.data.remote

import retrofit2.Response
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Path

interface RecordatoriosApi {

    @GET("recordatorios")
    suspend fun obtenerRecordatorios():
            Response<List<RecordatorioDto>>

    @POST("recordatorios")
    suspend fun crearRecordatorio(
        @Header("Idempotency-Key") operationId: String,
        @Body request: CrearRecordatorioRequest
    ): Response<RecordatorioDto>

    @PUT("recordatorios/{remoteId}")
    suspend fun actualizarRecordatorio(
        @Path("remoteId") remoteId: String,
        @Header("Idempotency-Key") operationId: String,
        @Body request: CrearRecordatorioRequest
    ): Response<RecordatorioDto>

    @GET("operaciones/{operationId}")
    suspend fun consultarOperacion(
        @Path("operationId") operationId: String
    ): Response<RecordatorioDto>

}
package cl.actividad.recordatorios.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import cl.actividad.recordatorios.data.local.RecordatoriosDatabase
import cl.actividad.recordatorios.data.local.RoomRecordatoriosRepository
import cl.actividad.recordatorios.data.remote.RemoteRecordatoriosDataSource
import cl.actividad.recordatorios.data.remote.RetrofitClient
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SincronizacionEdicionesTest {
    @Test
    fun confirmaEdicionTrasTimeoutYConservaElCambioMasReciente() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, RecordatoriosDatabase::class.java).build()
        try {
            MockWebServer().use { servidor ->
                servidor.start()
                val remoto = RemoteRecordatoriosDataSource(RetrofitClient.crear(servidor.url("/").toString()))
                val sincronizador = SincronizadorCreaciones(db, remoto)
                val repositorio = RoomRecordatoriosRepository(db)
                val operaciones = db.operacionPendienteDao()
                servidor.enqueue(respuesta("[${registro("Original")}]"))
                assertEquals(ResultadoImportacion.Correcto(1, 0, 0), sincronizador.importarDesdeServidor())
                val original = repositorio.obtenerTodos().single()

                assertTrue(repositorio.actualizar(original.copy(titulo = "Primera edición offline")))
                assertEquals(1, servidor.requestCount)
                val primera = operaciones.obtenerPendientes().single()
                servidor.enqueue(
                    respuesta(registro("Primera edición offline"))
                        .setHeadersDelay(17, TimeUnit.SECONDS)
                )

                val fallo = sincronizador.enviarPendientes()
                assertEquals(ResultadoEnvios(0, 0, "Tiempo de espera agotado"), fallo)
                assertEquals("Primera edición offline", repositorio.obtenerTodos().single().titulo)
                val incierta = operaciones.obtenerPendientes().single()
                assertEquals(primera.operationId, incierta.operationId)
                assertEquals("RESULTADO_INCIERTO", incierta.estadoEnvio)
                assertNotNull(incierta.payloadJson)

                assertTrue(repositorio.actualizar(original.copy(titulo = "Última edición offline")))
                servidor.enqueue(respuesta(registro("Primera edición offline")))
                servidor.enqueue(respuesta(registro("Última edición offline")))
                assertEquals(ResultadoEnvios(0, 2, null), sincronizador.enviarPendientes())

                servidor.enqueue(respuesta("[${registro("Última edición offline")}]"))
                assertEquals(ResultadoImportacion.Correcto(0, 1, 0), sincronizador.importarDesdeServidor())
                assertEquals(ResultadoEnvios(0, 0, null), sincronizador.enviarPendientes())
                val final = db.recordatorioDao().obtenerTodos().single()
                assertEquals(original.id, final.id)
                assertEquals("remoto-1", final.remoteId)
                assertEquals("Última edición offline", final.titulo)
                assertEquals("SINCRONIZADO", final.estadoSincronizacion)
                assertEquals(0, operaciones.contarPendientes())

                val solicitudes = List(5) { checkNotNull(servidor.takeRequest(2, TimeUnit.SECONDS)) }
                assertEquals(listOf("GET", "PUT", "GET", "PUT", "GET"), solicitudes.map { it.method })
                assertEquals("/recordatorios/remoto-1", solicitudes[1].path)
                assertEquals(primera.operationId, solicitudes[1].getHeader("Idempotency-Key"))
                assertEquals("/operaciones/${primera.operationId}", solicitudes[2].path)
                assertEquals("/recordatorios/remoto-1", solicitudes[3].path)
                assertTrue(solicitudes[3].getHeader("Idempotency-Key") != primera.operationId)
                assertEquals(5, servidor.requestCount)
            }
        } finally {
            db.close()
        }
    }

    private fun respuesta(json: String) = MockResponse()
        .addHeader("Content-Type", "application/json")
        .setBody(json)

    private fun registro(titulo: String) = """
        {
            "id": "remoto-1",
            "titulo": "$titulo",
            "descripcion": null,
            "categoria": "Trabajo",
            "prioridad": "Alta",
            "estado": "Pendiente"
        }
    """.trimIndent()
}

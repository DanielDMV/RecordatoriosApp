package cl.actividad.recordatorios

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.net.ConnectivityManager
import android.os.ParcelFileDescriptor
import android.util.Log
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cl.actividad.recordatorios.data.remote.CrearRecordatorioRequest
import cl.actividad.recordatorios.data.remote.FirebaseEmuladores
import cl.actividad.recordatorios.data.remote.ResultadoRemoto
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SincronizacionFirebaseConsigna2Test {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentacion = InstrumentationRegistry.getInstrumentation()
    private val contexto = instrumentacion.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val firebase by lazy { checkNotNull(FirebaseEmuladores.obtener(contexto)) }
    private val caso get() = requireNotNull(args.getString("caso")).also { require(it.matches(Regex("[a-z0-9]+"))) }
    private val correo get() = "consigna2-$caso@example.test"
    private val clave get() = requireNotNull(args.getString("clave"))
    private val original = "Revisar agenda semanal"
    private val editado = "Revisar agenda semanal sin conexión"

    @Test
    fun validarEscenario() {
        val fase = args.getString("faseConsigna2")
        assumeTrue("Ejecutar con los AVD y el proyecto Firebase de demostración", fase in listOf("editar", "observar", "recuperar"))
        when (fase) {
            "editar" -> editarSinRedYReconectar()
            "observar" -> observarFirestoreMientrasElOtroDispositivoEstaSinRed()
            "recuperar" -> recuperarEnElSegundoDispositivo()
        }
    }

    private fun editarSinRedYReconectar() = runBlocking {
        ingresar(correo)
        val uid = checkNotNull(firebase.uid)
        val repo = AppContainer.recordatorios(contexto, firebase, uid)
        val remoto = firebase.fuenteRecordatorios(uid)
        val base = (remoto.consultar() as ResultadoRemoto.Exito).datos.single()
        assertEquals(original, base.titulo)
        val conexion = checkNotNull(contexto.getSystemService(ConnectivityManager::class.java))

        ActivityScenario.launch(MainActivity::class.java).use {
            esperarTexto(original)
            capturar("01-original")
            val senal = File(contexto.filesDir, "observado-$caso")
            assertFalse(senal.exists())
            var localSinRedOperacion: String? = null
            try {
                shell("cmd connectivity airplane-mode enable")
                shell("svc wifi disable")
                shell("svc data disable")
                withTimeout(15_000L) { while (conexion.activeNetwork != null) delay(150) }

                compose.onNodeWithText(original).performScrollTo().performClick()
                esperarTexto("Editar recordatorio")
                compose.onNodeWithText("Editar recordatorio").performClick()
                esperarTexto("Guardar cambios")
                compose.onNodeWithText("Título").performTextReplacement(editado)
                compose.onNodeWithText("Guardar cambios").performScrollTo().performClick()
                esperarTexto("Volver al listado")
                compose.onNodeWithText("Volver al listado").performClick()
                esperarTexto(editado)

                compose.onNodeWithText("Sincronizar").performClick()
                esperarTexto("Envío pendiente:", parcial = true, tiempo = 45_000L)
                val localSinRed = leerLocal(uid)
                assertEquals(editado, localSinRed.titulo)
                assertEquals(base.id, localSinRed.remoteId)
                assertEquals("ACTUALIZAR", localSinRed.tipoOperacion)
                assertEquals("RESULTADO_INCIERTO", localSinRed.estadoOperacion)
                localSinRedOperacion = localSinRed.operacion
                assertNull(conexion.activeNetwork)
                capturar("02-edicion-sin-red")
                Log.i(TAG, "$caso SIN_RED id=${base.id} pendientes=1 estado=${localSinRed.estadoOperacion} titulo=${localSinRed.titulo}")

                if (args.getString("esperarObservador") == "si") {
                    withTimeout(70_000L) { while (!senal.exists()) delay(200) }
                }
            } finally {
                shell("cmd connectivity airplane-mode disable")
                shell("svc wifi enable")
                shell("svc data enable")
            }

            esperarTexto("Ediciones confirmadas: 1.", parcial = true, tiempo = 60_000L)
            val local = leerLocal(uid)
            val actualizado = (remoto.consultar() as ResultadoRemoto.Exito).datos.single()
            assertEquals(base.id, actualizado.id)
            assertEquals(editado, actualizado.titulo)
            assertEquals(base.id, local.remoteId)
            assertEquals(editado, local.titulo)
            assertEquals("SINCRONIZADO", local.estado)
            assertNull(local.operacion)
            assertFalse(repo.tieneEnviosPendientes())
            capturar("03-reconexion")

            val documento = objetoFirestore().collection("users").document(uid)
                .collection("reminders").document(base.id)
            val marca = documento.get(Source.SERVER).await().getTimestamp("actualizadoEn")
            val operacion = checkNotNull(localSinRedOperacion)
            val mismaSolicitud = CrearRecordatorioRequest(
                actualizado.titulo, actualizado.descripcion, actualizado.categoria,
                actualizado.prioridad, actualizado.estado, actualizado.categoriaId,
                actualizado.fechaAviso, actualizado.ubicacion, actualizado.fechaCreacion
            )
            assertEquals(
                ResultadoRemoto.Exito(actualizado),
                remoto.actualizar(base.id, operacion, mismaSolicitud)
            )
            assertEquals(marca, documento.get(Source.SERVER).await().getTimestamp("actualizadoEn"))
            assertEquals(1, (remoto.consultar() as ResultadoRemoto.Exito).datos.size)
            Log.i(TAG, "$caso RECONECTADO id=${base.id} documentos=1 pendientes=0 reenvioSinReescritura=si")

            compose.onNodeWithText("Cerrar sesión").performClick()
            esperarTexto("Entorno local de pruebas")
            assertNull(firebase.uid)
        }

        ingresar("otra-$caso@example.test", registrar = true)
        val otroUid = checkNotNull(firebase.uid)
        assertNotEquals(uid, otroUid)
        ActivityScenario.launch(MainActivity::class.java).use {
            esperarTexto("Crear recordatorio")
            compose.onNodeWithText(editado).assertDoesNotExist()
            assertTrue(AppContainer.recordatorios(contexto, firebase, otroUid).obtenerTodos().isEmpty())
            val ajeno = objetoFirestore().collection("users").document(uid)
                .collection("reminders").document(base.id)
            esperarDenegacion { ajeno.get(Source.SERVER).await() }
            esperarDenegacion { ajeno.update("titulo", "Cambio de prueba bloqueado").await() }
            assertTrue((firebase.fuenteRecordatorios(otroUid).consultar() as ResultadoRemoto.Exito).datos.isEmpty())
            capturar("04-cuenta-aislada")
            Log.i(TAG, "$caso AISLAMIENTO vistaLocalVacia=si lecturaAjena=PERMISSION_DENIED escrituraAjena=PERMISSION_DENIED")
        }
    }

    private fun observarFirestoreMientrasElOtroDispositivoEstaSinRed() = runBlocking {
        ingresar(correo)
        val uid = checkNotNull(firebase.uid)
        val remoto = firebase.fuenteRecordatorios(uid)
        val documento = (remoto.consultar() as ResultadoRemoto.Exito).datos.single()
        assertEquals(original, documento.titulo)
        assertTrue(AppContainer.recordatorios(contexto, firebase, uid).obtenerTodos().isEmpty())
        Log.i(TAG, "$caso OBSERVADOR id=${documento.id} documentos=1 titulo=${documento.titulo}")
        Unit
    }

    private fun recuperarEnElSegundoDispositivo() = runBlocking {
        ingresar(correo)
        val uid = checkNotNull(firebase.uid)
        val repo = AppContainer.recordatorios(contexto, firebase, uid)
        assertTrue(repo.obtenerTodos().isEmpty())

        ActivityScenario.launch(MainActivity::class.java).use {
            esperarTexto("Crear recordatorio")
            compose.onNodeWithText(editado).assertDoesNotExist()
            compose.onNodeWithText("Sincronizar").performClick()
            esperarTexto("Importados: 1.", parcial = true, tiempo = 30_000L)
            esperarTexto(editado)
            compose.onNodeWithText(editado).performScrollTo().assertIsDisplayed()
            val remoto = (firebase.fuenteRecordatorios(uid).consultar() as ResultadoRemoto.Exito).datos.single()
            val local = leerLocal(uid)
            assertEquals(editado, remoto.titulo)
            assertEquals(remoto.id, local.remoteId)
            assertEquals(editado, local.titulo)
            assertNull(local.operacion)
            capturar("05-segundo-dispositivo")
            Log.i(TAG, "$caso RECUPERADO id=${remoto.id} documentos=1 pendientes=0")
        }
    }

    private suspend fun ingresar(email: String, registrar: Boolean = false) {
        firebase.salir()
        withTimeout(20_000L) { firebase.ingresar(email, clave, registrar) }
    }

    private suspend fun esperarDenegacion(accion: suspend () -> Unit) {
        try {
            withTimeout(20_000L) { accion() }
            fail("La operación sobre el registro de otra cuenta fue aceptada")
        } catch (e: FirebaseFirestoreException) {
            assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
        }
    }

    private fun esperarTexto(texto: String, parcial: Boolean = false, tiempo: Long = 15_000L) {
        compose.waitUntil(tiempo) {
            try {
                compose.onAllNodes(hasText(texto, substring = parcial)).fetchSemanticsNodes().isNotEmpty()
            } catch (e: IllegalStateException) {
                if (e.message?.startsWith("No compose hierarchies found") == true) false else throw e
            }
        }
    }

    private fun leerLocal(uid: String): EstadoLocal {
        val archivo = contexto.getDatabasePath(AppContainer.nombreBasePorCuenta(uid))
        return SQLiteDatabase.openDatabase(archivo.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery(
                """
                SELECT r.titulo, r.remoteId, r.estadoSincronizacion,
                       o.operationId, o.tipo, o.estadoEnvio
                FROM recordatorios r
                LEFT JOIN operaciones_pendientes o ON o.recordatorioId = r.id
                """.trimIndent(), null
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                val estado = EstadoLocal(
                    cursor.getString(0), cursor.getString(1), cursor.getString(2),
                    cursor.getString(3), cursor.getString(4), cursor.getString(5)
                )
                assertFalse(cursor.moveToNext())
                estado
            }
        }
    }

    private fun objetoFirestore() =
        FirebaseFirestore.getInstance(FirebaseApp.getInstance("demo-recordatorios-a4"))

    private fun shell(comando: String) {
        ParcelFileDescriptor.AutoCloseInputStream(
            instrumentacion.uiAutomation.executeShellCommand(comando)
        ).use { it.readBytes() }
    }

    private fun capturar(nombre: String) {
        if (args.getString("capturas") != "si") return
        compose.waitForIdle()
        val bitmap = checkNotNull(instrumentacion.uiAutomation.takeScreenshot())
        try {
            File(contexto.filesDir, "$caso-$nombre.png").outputStream().use {
                check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            bitmap.recycle()
        }
    }

    private data class EstadoLocal(
        val titulo: String,
        val remoteId: String,
        val estado: String,
        val operacion: String?,
        val tipoOperacion: String?,
        val estadoOperacion: String?
    )

    private companion object {
        const val TAG = "Consigna2Firebase"
    }
}

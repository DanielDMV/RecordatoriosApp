package cl.actividad.recordatorios

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.util.Log
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import cl.actividad.recordatorios.data.remote.FirebaseEmuladores
import cl.actividad.recordatorios.data.remote.ResultadoRemoto
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FlujoFirebaseRoomTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun guardarORecuperarEnDispositivoIndependiente() {
        val args = InstrumentationRegistry.getArguments()
        val rol = args.getString("rol")
        assumeTrue("Ejecutar explícitamente en dos AVD con Firebase Emulator Suite", rol in listOf("guardar", "recuperar"))
        val correo = requireNotNull(args.getString("correo"))
        val clave = requireNotNull(args.getString("clave"))
        val titulo = requireNotNull(args.getString("titulo"))
        val descripcion = "Guardado en Room y recuperado desde Firestore"
        val contexto = InstrumentationRegistry.getInstrumentation().targetContext
        val firebase = checkNotNull(FirebaseEmuladores.obtener(contexto))
        firebase.salir()
        runBlocking {
            withTimeout(20_000L) {
                firebase.ingresar(correo, clave, crearCuenta = rol == "guardar")
            }
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            esperarTexto("Crear recordatorio", 30_000L)
            val uid = checkNotNull(firebase.uid)
            val repositorio = AppContainer.recordatorios(contexto, firebase, uid)
            val remoto = firebase.fuenteRecordatorios(uid)

            assertTrue(runBlocking { repositorio.obtenerTodos().isEmpty() })
            if (rol == "guardar") {
                compose.onNodeWithText("Crear recordatorio").performClick()
                compose.onNodeWithText("Título").performTextInput(titulo)
                compose.onNodeWithText("Descripción (opcional)").performTextInput(descripcion)
                compose.onNodeWithText("Estudios").performScrollTo().performClick()
                compose.onNodeWithText("Alta").performScrollTo().performClick()
                compose.onNodeWithText("Guardar").performScrollTo().performClick()
                esperarTexto("Mis recordatorios")
                esperarTexto(titulo)
                assertEquals(titulo, runBlocking { repositorio.obtenerTodos().single().titulo })
                assertTrue(runBlocking { repositorio.tieneEnviosPendientes() })
                assertTrue(runBlocking { (remoto.consultar() as ResultadoRemoto.Exito).datos.isEmpty() })
            } else {
                compose.onNodeWithText(titulo).assertDoesNotExist()
            }

            compose.onNodeWithText("Sincronizar").performClick()
            val resultado = if (rol == "guardar") "Creaciones confirmadas: 1." else "Importados: 1."
            compose.waitUntilAtLeastOneExists(hasText(resultado, substring = true), 30_000L)
            esperarTexto(titulo)
            compose.onNodeWithText(titulo).performScrollTo().assertIsDisplayed()
            val local = runBlocking { repositorio.obtenerTodos().single() }
            assertEquals(titulo, local.titulo)
            assertEquals(descripcion, local.descripcion)
            assertFalse(runBlocking { repositorio.tieneEnviosPendientes() })
            val cloud = runBlocking { (remoto.consultar() as ResultadoRemoto.Exito).datos.single() }
            assertEquals(titulo, cloud.titulo)
            assertEquals(descripcion, cloud.descripcion)
            assertEquals(cloud.id, idRemotoEnRoom(contexto, uid, titulo))
            Log.i("FlujoFirebaseRoom", "rol=$rol uid=$uid documentId=${cloud.id} localId=${local.id}")
        }
    }

    @OptIn(ExperimentalTestApi::class)
    private fun esperarTexto(texto: String, tiempo: Long = 10_000L) {
        compose.waitUntilAtLeastOneExists(hasText(texto), tiempo)
    }

    private fun idRemotoEnRoom(contexto: Context, uid: String, titulo: String): String {
        val base = AppContainer.nombreBasePorCuenta(uid)
        return SQLiteDatabase.openDatabase(
            contexto.getDatabasePath(base).path,
            null,
            SQLiteDatabase.OPEN_READONLY
        ).use { db ->
            db.rawQuery(
                "SELECT remoteId, estadoSincronizacion FROM recordatorios WHERE titulo = ?",
                arrayOf(titulo)
            ).use { cursor ->
                assertTrue(cursor.moveToFirst())
                assertEquals("SINCRONIZADO", cursor.getString(1))
                cursor.getString(0).also { assertFalse(cursor.moveToNext()) }
            }
        }
    }
}

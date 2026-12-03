package cl.actividad.recordatorios

import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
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
import cl.actividad.recordatorios.data.remote.FirebaseEmuladores
import cl.actividad.recordatorios.model.Categoria
import cl.actividad.recordatorios.model.EstadoRecordatorio
import cl.actividad.recordatorios.model.Prioridad
import cl.actividad.recordatorios.model.Recordatorio
import com.google.firebase.FirebaseApp
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Source
import java.io.File
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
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
import org.xmlpull.v1.XmlPullParser

@RunWith(AndroidJUnit4::class)
class AutenticacionFirebaseConsigna3Test {
    @get:Rule
    val compose = createEmptyComposeRule()

    private val instrumentacion = InstrumentationRegistry.getInstrumentation()
    private val contexto = instrumentacion.targetContext
    private val args = InstrumentationRegistry.getArguments()
    private val firebase by lazy { checkNotNull(FirebaseEmuladores.obtener(contexto)) }
    private val caso get() = requireNotNull(args.getString("caso")).also { require(it.matches(Regex("[a-z0-9]+"))) }
    private val clave get() = requireNotNull(args.getString("clave"))
    private val principal get() = "consigna3-$caso@example.test"
    private val alternativa get() = "otra-consigna3-$caso@example.test"
    private val titulo = "Recordatorio privado de la primera cuenta"
    private val avisoInvalida = "La sesión dejó de ser válida. Vuelve a iniciar sesión."
    private val avisoCredenciales = "No se pudo acceder. Revisa el correo y la contraseña."

    @Test
    fun validarCicloDeSesion() {
        val fase = args.getString("faseConsigna3")
        assumeTrue("Ejecutar en el emulador dedicado de la Actividad 4", fase in listOf("ciclo", "reabrir", "sinred", "invalidar"))
        when (fase) {
            "ciclo" -> validarRegistroAccesoCierreYAislamiento()
            "reabrir", "sinred" -> validarReapertura(checkNotNull(fase))
            "invalidar" -> validarCuentaDeshabilitada()
        }
    }

    private fun validarRegistroAccesoCierreYAislamiento() {
        firebase.salir()
        ActivityScenario.launch(AccesoActivity::class.java).use {
            completarFormulario(principal, clave, "Crear cuenta de prueba")
            esperar("Crear recordatorio")
            val uid = checkNotNull(firebase.uid)
            val repo = AppContainer.recordatorios(contexto, firebase, uid)
            runBlocking {
                repo.crear(
                    Recordatorio(
                        id = 0, titulo = titulo, categoria = Categoria(1, "Estudios"),
                        prioridad = Prioridad.Alta, estado = EstadoRecordatorio.Pendiente
                    )
                )
                assertEquals(1, repo.enviarPendientes().creaciones)
            }
            esperar(titulo)
            capturar("01-registro")
            Log.i(TAG, "$caso REGISTRO uid=$uid recordatorios=1")

            cerrarSesion()
            assertTrue(contexto.getDatabasePath(AppContainer.nombreBasePorCuenta(uid)).exists())
            capturar("02-cierre")
            Log.i(TAG, "$caso CIERRE sesion=nula datosPrivadosRetenidos=si")

            completarFormulario(alternativa, clave, "Crear cuenta de prueba")
            esperar("Todavía no existen recordatorios.")
            val otroUid = checkNotNull(firebase.uid)
            assertNotEquals(uid, otroUid)
            compose.onNodeWithText(titulo).assertDoesNotExist()
            runBlocking {
                assertTrue(AppContainer.recordatorios(contexto, firebase, otroUid).obtenerTodos().isEmpty())
                val ajena = FirebaseFirestore.getInstance(FirebaseApp.getInstance("demo-recordatorios-a4"))
                    .collection("users").document(uid).collection("reminders")
                try {
                    withTimeout(15_000L) { ajena.get(Source.SERVER).await() }
                    fail("Firestore autorizó una lectura de otra cuenta")
                } catch (e: FirebaseFirestoreException) {
                    assertEquals(FirebaseFirestoreException.Code.PERMISSION_DENIED, e.code)
                }
            }
            capturar("03-aislamiento")
            Log.i(TAG, "$caso AISLAMIENTO datosAjenosEnPantalla=0 lecturaAjena=PERMISSION_DENIED")
            cerrarSesion()

            completarFormulario(principal, "$clave-incorrecta", "Iniciar sesión")
            esperar(avisoCredenciales)
            assertNull(firebase.uid)
            capturar("04-credenciales-incorrectas")
            Log.i(TAG, "$caso ERROR claveIncorrecta=rechazada sesion=nula")

            completarFormulario(principal, clave, "Iniciar sesión")
            esperar(titulo)
            assertEquals(uid, firebase.uid)
            compose.onNodeWithText(titulo).performScrollTo().assertIsDisplayed()
            validarProteccionLocal()
            Log.i(TAG, "$caso INGRESO uid=$uid datosPropios=1 clavePersistida=no backupHabilitado=no transferenciaExcluida=si")
        }
    }

    private fun validarReapertura(fase: String) {
        val uid = requireNotNull(args.getString("uid"))
        assertEquals(uid, firebase.uid)
        ActivityScenario.launch(AccesoActivity::class.java).use {
            esperar(titulo)
            compose.onNodeWithText(titulo).performScrollTo().assertIsDisplayed()
            assertEquals(uid, firebase.uid)
            if (fase == "reabrir") capturar("05-reapertura")
            Log.i(TAG, "$caso REAPERTURA modo=$fase uid=$uid datosPropios=1")
        }
    }

    private fun validarCuentaDeshabilitada() {
        assertEquals(args.getString("uid"), firebase.uid)
        ActivityScenario.launch(AccesoActivity::class.java).use {
            esperar(avisoInvalida)
            assertNull(firebase.uid)
            compose.onNodeWithText(titulo).assertDoesNotExist()
            capturar("06-sesion-invalida")
            completarFormulario(principal, clave, "Iniciar sesión")
            esperar(avisoCredenciales)
            assertNull(firebase.uid)
            Log.i(TAG, "$caso INVALIDA cuentaDeshabilitada=si sesion=nula datosEnPantalla=0 reingreso=rechazado")
        }
    }

    private fun cerrarSesion() {
        compose.onNodeWithText("Cerrar sesión").performClick()
        esperar("Iniciar sesión")
        assertNull(firebase.uid)
        compose.onNodeWithText(titulo).assertDoesNotExist()
    }

    private fun completarFormulario(correo: String, password: String, accion: String) {
        esperar("Iniciar sesión")
        compose.onNodeWithText("Correo").performTextReplacement(correo)
        compose.onNodeWithText("Contraseña").performTextReplacement(password)
        compose.onNodeWithText(accion).performClick()
    }

    private fun validarProteccionLocal() {
        assertEquals(0, contexto.applicationInfo.flags and ApplicationInfo.FLAG_ALLOW_BACKUP)
        val carpetas = listOf(File(contexto.applicationInfo.dataDir, "shared_prefs"), File(contexto.filesDir, "datastore"))
        for (archivo in carpetas.flatMap { it.walk().filter(File::isFile).toList() }) {
            assertFalse("Una preferencia contiene la contraseña de prueba", archivo.readBytes().toString(Charsets.UTF_8).contains(clave))
        }
        val dominios = setOf("database", "sharedpref", "file", "device_database", "device_sharedpref", "device_file")
        val excluidos = mutableMapOf<String, MutableSet<String>>()
        contexto.resources.getXml(R.xml.data_extraction_rules).use { xml ->
            var seccion = ""
            while (xml.next() != XmlPullParser.END_DOCUMENT) {
                if (xml.eventType != XmlPullParser.START_TAG) continue
                when (xml.name) {
                    "cloud-backup", "device-transfer" -> seccion = xml.name
                    "exclude" -> if (xml.getAttributeValue(null, "path") == ".") {
                        excluidos.getOrPut(seccion, ::mutableSetOf).add(xml.getAttributeValue(null, "domain"))
                    }
                }
            }
        }
        for (seccion in listOf("cloud-backup", "device-transfer")) {
            assertTrue("Faltan exclusiones para $seccion", excluidos[seccion].orEmpty().containsAll(dominios))
        }
    }

    private fun esperar(texto: String) {
        compose.waitUntil(25_000L) {
            try {
                compose.onAllNodes(hasText(texto)).fetchSemanticsNodes().isNotEmpty()
            } catch (e: IllegalStateException) {
                if (e.message?.startsWith("No compose hierarchies found") == true) false else throw e
            }
        }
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

    private companion object {
        const val TAG = "Consigna3Firebase"
    }
}

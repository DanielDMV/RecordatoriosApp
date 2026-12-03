package cl.actividad.recordatorios.data.remote

import android.content.Context
import cl.actividad.recordatorios.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseException
import com.google.firebase.FirebaseNetworkException
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseAuthException
import com.google.firebase.auth.FirebaseAuthInvalidCredentialsException
import com.google.firebase.auth.FirebaseAuthInvalidUserException
import com.google.firebase.auth.FirebaseAuthUserCollisionException
import com.google.firebase.auth.FirebaseAuthWeakPasswordException
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeoutOrNull

enum class ResultadoAcceso {
    CORRECTO, SIN_CONEXION, DATOS_INVALIDOS, CUENTA_EXISTENTE, CLAVE_DEBIL, NO_DISPONIBLE
}

enum class ValidacionSesion { VALIDADA, NO_VERIFICADA, INVALIDA }

class ServiciosFirebase private constructor(
    private val auth: FirebaseAuth,
    private val firestore: FirebaseFirestore
) {
    val uid: String?
        get() = auth.currentUser?.uid

    val sesiones = callbackFlow {
        val listener = FirebaseAuth.AuthStateListener { trySend(it.currentUser?.uid) }
        auth.addAuthStateListener(listener)
        awaitClose { auth.removeAuthStateListener(listener) }
    }

    suspend fun ingresar(correo: String, clave: String, crearCuenta: Boolean) {
        if (crearCuenta) {
            auth.createUserWithEmailAndPassword(correo, clave).await()
        } else {
            auth.signInWithEmailAndPassword(correo, clave).await()
        }
    }

    suspend fun acceder(correo: String, clave: String, registrar: Boolean): ResultadoAcceso =
        try {
            ingresar(correo, clave, registrar)
            ResultadoAcceso.CORRECTO
        } catch (_: FirebaseNetworkException) {
            ResultadoAcceso.SIN_CONEXION
        } catch (_: FirebaseAuthWeakPasswordException) {
            ResultadoAcceso.CLAVE_DEBIL
        } catch (_: FirebaseAuthUserCollisionException) {
            ResultadoAcceso.CUENTA_EXISTENTE
        } catch (_: FirebaseAuthInvalidCredentialsException) {
            ResultadoAcceso.DATOS_INVALIDOS
        } catch (_: FirebaseAuthInvalidUserException) {
            ResultadoAcceso.DATOS_INVALIDOS
        } catch (_: FirebaseException) {
            ResultadoAcceso.NO_DISPONIBLE
        }

    suspend fun validarSesion(uid: String): ValidacionSesion {
        val usuario = auth.currentUser?.takeIf { it.uid == uid } ?: return ValidacionSesion.INVALIDA
        return try {
            // En el ingreso y la reconexión se verifica si el proveedor permite renovar la sesión.
            val renovada = withTimeoutOrNull(6_000L) {
                usuario.getIdToken(true).await()
                true
            }
            when {
                this.uid != uid -> ValidacionSesion.INVALIDA
                renovada == true -> ValidacionSesion.VALIDADA
                else -> ValidacionSesion.NO_VERIFICADA
            }
        } catch (e: FirebaseAuthException) {
            if (e is FirebaseAuthInvalidUserException || e.errorCode == "ERROR_INVALID_USER_TOKEN") {
                if (this.uid == uid) auth.signOut()
                ValidacionSesion.INVALIDA
            } else {
                ValidacionSesion.NO_VERIFICADA
            }
        } catch (_: FirebaseException) {
            ValidacionSesion.NO_VERIFICADA
        }
    }

    fun salir() = auth.signOut()

    fun fuenteRecordatorios(uid: String): FuenteRemotaRecordatorios =
        FirestoreRecordatoriosDataSource(firestore, uid) { this.uid }

    companion object {
        private const val PROYECTO = "demo-recordatorios-a4"

        @Volatile
        private var instancia: ServiciosFirebase? = null

        @Synchronized
        fun obtener(context: Context): ServiciosFirebase? {
            val host = BuildConfig.FIREBASE_EMULATOR_HOST
            instancia?.let { return it }

            val appContext = context.applicationContext
            val app = if (BuildConfig.DEBUG) {
                // El proyecto demo solo existe en los emuladores.
                val opciones = FirebaseOptions.Builder()
                    .setApplicationId("1:1234567890:android:0000000000000000000000")
                    .setProjectId(PROYECTO)
                    .setApiKey("demo-api-key")
                    .build()
                FirebaseApp.initializeApp(appContext, opciones, PROYECTO)
            } else {
                FirebaseApp.initializeApp(appContext) ?: return null
            }
            val auth = FirebaseAuth.getInstance(app).apply {
                if (BuildConfig.DEBUG) useEmulator(host, 9099)
            }
            val firestore = FirebaseFirestore.getInstance(app).apply {
                if (BuildConfig.DEBUG) useEmulator(host, 8080)
                firestoreSettings = FirebaseFirestoreSettings.Builder(firestoreSettings)
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    .build()
            }
            return ServiciosFirebase(auth, firestore).also { instancia = it }
        }
    }
}

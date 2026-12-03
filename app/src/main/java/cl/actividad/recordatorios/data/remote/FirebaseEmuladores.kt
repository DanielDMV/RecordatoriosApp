package cl.actividad.recordatorios.data.remote

import android.content.Context
import cl.actividad.recordatorios.BuildConfig
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreSettings
import com.google.firebase.firestore.MemoryCacheSettings
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await

class FirebaseEmuladores private constructor(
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

    fun salir() = auth.signOut()

    fun fuenteRecordatorios(uid: String): FuenteRemotaRecordatorios =
        FirestoreRecordatoriosDataSource(firestore, uid) { this.uid }

    companion object {
        private const val PROYECTO = "demo-recordatorios-a4"

        @Volatile
        private var instancia: FirebaseEmuladores? = null

        @Synchronized
        fun obtener(context: Context): FirebaseEmuladores? {
            val host = BuildConfig.FIREBASE_EMULATOR_HOST
            if (!BuildConfig.DEBUG || host.isBlank()) return null
            instancia?.let { return it }

            // El proyecto demo solo existe en los emuladores. Estos valores no son credenciales.
            val opciones = FirebaseOptions.Builder()
                .setApplicationId("1:1234567890:android:0000000000000000000000")
                .setProjectId(PROYECTO)
                .setApiKey("demo-api-key")
                .build()
            val app = FirebaseApp.initializeApp(context.applicationContext, opciones, PROYECTO)
            val auth = FirebaseAuth.getInstance(app).apply { useEmulator(host, 9099) }
            val firestore = FirebaseFirestore.getInstance(app).apply {
                useEmulator(host, 8080)
                firestoreSettings = FirebaseFirestoreSettings.Builder(firestoreSettings)
                    .setLocalCacheSettings(MemoryCacheSettings.newBuilder().build())
                    .build()
            }
            return FirebaseEmuladores(auth, firestore).also { instancia = it }
        }
    }
}
